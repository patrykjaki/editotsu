package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.animethemes.*
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import androidx.compose.runtime.mutableStateMapOf
import ani.dantotsu.desktop.player.Mpv
import ani.dantotsu.media.Media
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException

/** Holds AnimeThemes lookup state and inline audio preview playback for one title page. */
internal class SongsState(val media: Media) {
    var load by mutableStateOf<Load<AnimeThemesData?>>(Load.Loading)
    var filter by mutableIntStateOf(0) // 0=All, 1=Openings, 2=Endings
    var playingId by mutableStateOf<Int?>(null)
    var paused by mutableStateOf(false)
    private var mpv: Mpv? = null

    var attempt by mutableIntStateOf(0)
    val selections = mutableStateMapOf<Int, Int>()
    val preferences = ThemePlaybackPreferences(
        resolution = ResolutionPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredResolution)),
        source = SourcePref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSource)),
        credits = CreditsPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredCredits)),
        subtitles = SubtitlesPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSubtitles)),
    )

    fun play(theme: ThemeUiModel, track: ThemeTrack?) {
        if (track == null) return snackString(text(R.string.theme_error_named, theme.songTitle))
        val url = track.audioUrl?.takeIf(String::isNotBlank) ?: track.url
        if (playingId == theme.themeId && mpv != null) {
            paused = !paused
            mpv?.set("pause", if (paused) "yes" else "no")
            return
        }
        stop()
        playingId = theme.themeId
        paused = false
        runCatching {
            val player = Mpv(
                options = mapOf("vid" to "no", "keep-open" to "no"),
                onPicture = {},
                onChange = { name, value ->
                    if (name == "pause" && value is Boolean) paused = value
                },
                onLoaded = {},
                onEnd = { err ->
                    if (playingId == theme.themeId) {
                        playingId = null
                        paused = false
                        if (err != null) snackString(text(R.string.theme_error_named, theme.songTitle))
                    }
                },
            )
            player.watchSwitch("pause")
            player.command("loadfile", url, "replace")
            mpv = player
        }.onFailure {
            playingId = null
            paused = false
            openLinkInBrowser(url)
        }
    }

    fun stop() {
        playingId = null
        paused = false
        runCatching { mpv?.close() }
        mpv = null
    }


}

private val themesRepository by lazy {
    AnimeThemesRepository(atomicFileWriterFactory = ::StandaloneAtomicFileWriter)
}

@Composable
internal fun rememberSongs(media: Media): SongsState {
    val songs = remember(media.id) { SongsState(media) }
    LaunchedEffect(media.id, songs.attempt) {
        if (songs.load is Load.Done) return@LaunchedEffect
        songs.load = Load.Loading
        songs.load = try {
            when (val result = themesRepository.lookupShared(media.id, media.idMAL, forceRefresh = songs.attempt > 0).await()) {
                is ThemesLookup.Found -> Load.Done(result.data)
                ThemesLookup.NoMatch -> Load.Done(null)
                ThemesLookup.Failed -> Load.Failed(text(R.string.failed_to_load))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Load.Failed(text(R.string.failed_to_load))
        }
    }
    DisposableEffect(media.id) { onDispose { songs.stop() } }
    return songs
}

internal fun LazyListScope.songs(songs: SongsState) {
    val data = (songs.load as? Load.Done)?.value
    if (songs.load is Load.Loading) {
        item("songs-loading") {
            Row(Modifier.padding(start = pageStart, end = pageEnd, top = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Working(28.dp)
                Text(text(R.string.anime_themes_loading), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    if (songs.load is Load.Failed) {
        item("songs-retry") {
            Row(Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(text(R.string.failed_to_load), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Round(Icons.Refresh, text(R.string.retry)) { songs.attempt++ }
            }
        }
        return
    }
    val openings = data?.openings.orEmpty()
    val endings = data?.endings.orEmpty()
    if (openings.isEmpty() && endings.isEmpty()) {
        // Fall back to AniList's plain opening/ending strings if AnimeThemes has no entry.
        val fallbackOps = songs.media.anime?.op.orEmpty().filter(String::isNotBlank)
        val fallbackEds = songs.media.anime?.ed.orEmpty().filter(String::isNotBlank)
        if (fallbackOps.isEmpty() && fallbackEds.isEmpty()) {
            item("songs-empty") { Nothing() }
            return
        }
        if (fallbackOps.isNotEmpty()) {
            item("songs-fb-op") { Box(Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 6.dp)) { RowsHeading(text(R.string.theme_section_openings)) } }
            itemsIndexed(fallbackOps) { index, line -> PlainSongRow("OP ${index + 1}", line) }
        }
        if (fallbackEds.isNotEmpty()) {
            item("songs-fb-ed") { Box(Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp, bottom = 6.dp)) { RowsHeading(text(R.string.theme_section_endings)) } }
            itemsIndexed(fallbackEds) { index, line -> PlainSongRow("ED ${index + 1}", line) }
        }
        return
    }

    item("songs-filter") {
        Pills(
            listOf(
                "${text(R.string.all)} (${openings.size + endings.size})" to null,
                "${text(R.string.theme_section_openings)} (${openings.size})" to null,
                "${text(R.string.theme_section_endings)} (${endings.size})" to null,
            ),
            songs.filter,
            Modifier.padding(start = pageStart, end = pageEnd, top = 4.dp, bottom = 10.dp),
        ) { songs.filter = it }
    }

    val shown = when (songs.filter) {
        1 -> openings
        2 -> endings
        else -> openings + endings
    }
    itemsIndexed(shown, { _, it -> it.themeId }) { _, theme ->
        SongCard(theme, songs)
    }
}

@Composable
private fun PlainSongRow(tag: String, line: String) {
    Row(
        Modifier.padding(start = pageStart, end = pageEnd, bottom = 8.dp).fillMaxWidth().card(),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier.clip(controlShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(tag, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SongCard(theme: ThemeUiModel, songs: SongsState) {
    val active = songs.playingId == theme.themeId
    val isPlaying = active && !songs.paused
    val choice = remember(theme, songs) { ThemeQueue.choice(theme, songs.preferences) }
    val selected = songs.selections[theme.themeId] ?: 0
    val track = choice?.versions?.getOrNull(selected - 1) ?: choice?.auto
    val entry = theme.alternateVersions.find { it.entryId == track?.entryId }
    val video = entry?.videos?.find { it.videoUrl == track?.url }
    Row(
        Modifier.padding(start = pageStart, end = pageEnd, bottom = 8.dp).fillMaxWidth().card { songs.play(theme, track) },
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer),
            Alignment.Center,
        ) {
            Icon(
                if (isPlaying) Icons.Pause else Icons.PlayArrow,
                contentDescription = theme.songTitle,
                tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(controlShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(theme.displayTag, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Text(theme.songTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val meta = listOfNotNull(
                theme.artistDisplay.takeIf(String::isNotBlank),
                entry?.episodes?.takeIf(String::isNotBlank)?.let { text(R.string.episode_n, it) },
                video?.badgeLabel?.takeIf(String::isNotBlank),
                text(R.string.theme_flag_spoiler).takeIf { entry?.isSpoiler == true },
            ).joinToString(" • ")
            if (meta.isNotEmpty()) {
                Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (choice != null && choice.versions.size > 1) {
            Picker(listOf(text(R.string.theme_opt_auto)) + choice.versions.map { "v${it.version}" }, selected,
                modifier = Modifier.semantics { contentDescription = text(R.string.theme_versions_action, theme.displayTag, theme.songTitle) }) { index ->
                if (active && index != selected) songs.stop()
                songs.selections[theme.themeId] = index
            }
        }
        if (track != null) Round(Icons.Browser, text(R.string.video)) { openLinkInBrowser(track.url) }
    }
}
