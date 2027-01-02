package ani.dantotsu.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.animethemes.*
import ani.dantotsu.desktop.player.Mpv
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect

/** Holds AnimeThemes lookup state and inline queue playback for one title page. */
internal class SongsState(val media: Media, scope: CoroutineScope, val downloads: Downloads) : SongPlayer(scope, downloads) {
    var load by mutableStateOf<Load<AnimeThemesData?>>(Load.Loading)
    private val revealed = mutableStateMapOf<Int, Boolean>()
    val expanded = mutableStateMapOf<Boolean, Boolean>()
    private val shield = PrefManager.getVal<Boolean>(PrefName.HideEpisodeSpoilers)

    var attempt by mutableIntStateOf(0)
    val selections = mutableStateMapOf<Int, Int>()
    val preferences = ThemePlaybackPreferences(
        resolution = ResolutionPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredResolution)),
        source = SourcePref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSource)),
        credits = CreditsPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredCredits)),
        subtitles = SubtitlesPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSubtitles)),
    )

    fun hidden(track: ThemeTrack) = revealed[track.entryId] != true && ThemeQueue.shielded(shield, track.episodes, media.userProgress)
    fun reveal(track: ThemeTrack) { revealed[track.entryId] = true }
    fun chosen(choice: ThemeChoice): ThemeTrack = choice.versions.getOrNull((selections[choice.auto.themeId] ?: 0) - 1)
        ?: ThemeQueue.preferredVersion(choice, ::hidden)
}

/** A null library plays only the files supplied by the offline library. */
internal open class SongPlayer(private val scope: CoroutineScope, private val library: Downloads? = null) {
    var audioOnly by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly))
    var paused by mutableStateOf(false)
    var queue by mutableStateOf<List<ThemeTrack>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    val playing get() = queue.getOrNull(index)
    private var mpv: Mpv? = null
    val position get() = mpv?.get("time-pos")?.toDoubleOrNull() ?: 0.0
    var session by mutableIntStateOf(0)
        private set
    private val lock = Any()
    private var frame: Image? = null
    private var drawn by mutableIntStateOf(0)
    fun start(tracks: List<ThemeTrack>, at: Int = 0) {
        val track = tracks.getOrNull(at) ?: return stop()
        if (library == null) {
            play(tracks, at, listOf(track.url))
            return
        }
        val saved = library.library.value
        val audio = saved.song(track, ThemeFileKind.AUDIO)?.part(0)?.path
        val video = saved.song(track, ThemeFileKind.VIDEO)?.part(0)?.path
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        val sources = ThemeQueue.sources(track, audioOnly, audio, video, offline)
            .filter { !offline || it == audio || it == video }
        if (sources.isEmpty()) {
            stop()
            snackString(text(R.string.theme_error_named, track.songTitle))
            return
        }
        play(tracks, at, sources)
    }

    private fun play(tracks: List<ThemeTrack>, at: Int, sources: List<String>) {
        val track = tracks[at]
        stop()
        queue = tracks
        index = at
        val owner = session
        val url = sources.first()
        runCatching {
            val player = Mpv(
                options = mapOf("vid" to if (audioOnly) "no" else "auto", "keep-open" to "no"),
                onPicture = { picture ->
                    synchronized(lock) {
                        if (owner != session) picture.close() else {
                            frame?.close()
                            frame = picture
                            drawn++
                        }
                    }
                },
                onChange = { name, value -> if (name == "pause" && value is Boolean) scope.launch { if (owner == session) paused = value } },
                onLoaded = {},
                onEnd = { error ->
                    scope.launch {
                        if (owner != session) return@launch
                        if (error == null) start(tracks, at + 1)
                        else if (sources.size > 1) play(tracks, at, sources.drop(1))
                        else {
                            stop()
                            snackString(text(R.string.theme_error_named, track.songTitle))
                        }
                    }
                },
            )
            mpv = player
            player.watchSwitch("pause")
            check(player.command("loadfile", url, "replace"))
        }.onFailure {
            stop()
            snackString(text(R.string.theme_error_named, track.songTitle))
        }
    }

    fun pause() {
        paused = !paused
        mpv?.set("pause", if (paused) "yes" else "no")
    }

    fun stop() {
        synchronized(lock) { session++; frame?.close(); frame = null }
        queue = emptyList()
        paused = false
        mpv?.close()
        mpv = null
    }

    @Composable
    fun Picture() {
        Canvas(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(cardShape(14.dp)).background(androidx.compose.ui.graphics.Color.Black)
            .onSizeChanged { mpv?.resize(it.width, it.height) }.clickable { pause() }) {
            drawn
            synchronized(lock) {
                frame?.let { image ->
                    val scale = minOf(size.width / image.width, size.height / image.height)
                    val w = image.width * scale
                    val h = image.height * scale
                    drawIntoCanvas { it.skiaCanvas.drawImageRect(image, Rect.makeXYWH((size.width - w) / 2, (size.height - h) / 2, w, h)) }
                }
            }
        }
    }
}

private val themesRepository by lazy {
    AnimeThemesRepository(atomicFileWriterFactory = ::StandaloneAtomicFileWriter)
}

@Composable
internal fun rememberSongs(media: Media, downloads: Downloads): SongsState {
    val scope = rememberCoroutineScope()
    val songs = remember(media.id) { SongsState(media, scope, downloads) }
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
    val choices = data?.let { ThemeQueue.choices(it, songs.preferences) }.orEmpty()
    if (choices.isEmpty()) {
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

    item("songs-controls") {
        Row(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(text(R.string.nav_themes), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            fun format(audio: Boolean) {
                if (songs.audioOnly == audio) return
                songs.stop()
                songs.audioOnly = audio
                PrefManager.setVal(PrefName.AnimeThemesAudioOnly, audio)
            }
            Round(Icons.Episodes, text(R.string.video), !songs.audioOnly) { format(false) }
            Round(Icons.Sound, text(R.string.theme_audio_only), songs.audioOnly) { format(true) }
            val app = LocalApp.current
            if (app != null) Round(Icons.Filter, text(R.string.theme_video_settings)) { app.openSettings(Part.PLAYER) }
        }
    }
    if (songs.playing != null) item("now-playing") {
        SongControls(songs, Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp))
    }
    for (ending in listOf(false, true)) {
        val section = choices.filter { it.isEnding == ending }
        if (section.isEmpty()) continue
        val expanded = songs.expanded[ending] == true
        val visible = if (expanded) section else section.take(4)
        item("section-$ending") {
            Row(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(text(if (ending) R.string.theme_section_endings else R.string.theme_section_openings), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val available = section.map(songs::chosen).filterNot(songs::hidden)
                if (available.size > 1) {
                    Round(Icons.AnimeList, text(if (ending) R.string.theme_play_all_endings else R.string.theme_play_all_openings)) { songs.start(available) }
                    Round(Icons.Shuffle, text(R.string.random_selection)) { songs.start(available.shuffled()) }
                }
            }
        }
        itemsIndexed(visible, { _, choice -> "theme-${choice.auto.themeId}" }) { position, choice ->
            SongCard(choice, songs, position == 0, position == visible.lastIndex) { tapped ->
                val queue = ThemeQueue.playQueue(choices.map(songs::chosen), tapped, songs::hidden)
                songs.start(queue, queue.indexOf(tapped))
            }
        }
        if (section.size > 4) item("more-$ending") {
            Box(Modifier.padding(start = pageStart, top = 8.dp)) {
                Capsule(if (expanded) text(R.string.theme_show_less) else text(if (ending) R.string.theme_show_all_endings else R.string.theme_show_all_openings, section.size), true) {
                    songs.expanded[ending] = !expanded
                }
            }
        }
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
private fun SongCard(choice: ThemeChoice, songs: SongsState, first: Boolean, last: Boolean, play: (ThemeTrack) -> Unit) {
    val track = songs.chosen(choice)
    val hidden = songs.hidden(track)
    SongDownload(songs, track, hidden) { button ->
        OnFilled(songs.playing == track) { SongRow(choice, songs, track, hidden, first, last, play, button) }
    }
}

@Composable
private fun SongRow(choice: ThemeChoice, songs: SongsState, track: ThemeTrack, hidden: Boolean,
                    first: Boolean, last: Boolean, play: (ThemeTrack) -> Unit, button: @Composable () -> Unit) {
    val active = songs.playing == track
    val colors = MaterialTheme.colorScheme
    val top = if (first) 16.dp else 3.dp
    val bottom = if (last) 16.dp else 3.dp
    val favourites by ThemeFavourites.flow.collectAsState()
    val liked = ThemeFavouriteList.contains(favourites.orEmpty(), track.themeId)
    val selected = songs.selections[track.themeId] ?: 0
    Row(Modifier.padding(start = pageStart, end = pageEnd, bottom = 2.dp).fillMaxWidth().liftRow()
        .clip(RoundedCornerShape(top, top, bottom, bottom)).background(if (active) colors.secondaryContainer else colors.surfaceContainerHigh)
        .clickable {
            when {
                hidden -> songs.reveal(track)
                active -> songs.pause()
                else -> play(track)
            }
        }.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(colors.surface, CircleShape), Alignment.Center) {
            Icon(if (hidden) Icons.Unseen else if (active && !songs.paused) Icons.Pause else Icons.PlayArrow,
                text(if (hidden) R.string.show_spoilers else if (active && !songs.paused) R.string.theme_pause else R.string.theme_play),
                Modifier.size(20.dp), tint = colors.primary)
        }
        Column(Modifier.weight(1f)) {
            val warning = when (track.warning) {
                ThemeWarningType.NONE -> null
                ThemeWarningType.NSFW -> text(R.string.theme_flag_nsfw)
                ThemeWarningType.SPOILER -> text(R.string.theme_flag_spoiler)
                ThemeWarningType.SPOILER_AND_NSFW -> text(R.string.theme_flag_spoiler) + " • " + text(R.string.theme_flag_nsfw)
            }
            Text(listOfNotNull(track.shownTag, warning).joinToString("  "), color = if (warning == null) colors.primary else colors.error, style = MaterialTheme.typography.labelMedium)
            Text(if (hidden) text(R.string.theme_hidden_until, ThemeQueue.firstEpisode(track.episodes) ?: 0) else track.songTitle.ifBlank { track.tag },
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(track.artist.takeUnless { hidden || it.isBlank() }, ThemeQueue.episodesLabel(track.episodes)).joinToString(" • ")
            if (meta.isNotEmpty()) Text(meta, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (choice.versions.size > 1) {
            Picker(listOf(text(R.string.theme_opt_auto)) + choice.versions.map { "v${it.version}" }, selected,
                modifier = Modifier.semantics { contentDescription = text(R.string.theme_versions_action, track.tag, if (hidden) "" else track.songTitle) }) { index ->
                if (active && index != selected) songs.stop()
                songs.selections[track.themeId] = index
            }
        }
        if (!hidden) Round(if (liked) Icons.Heart else Icons.HeartOutline, text(if (liked) R.string.theme_favourite_remove else R.string.theme_favourite_add), liked) {
            ThemeFavourites.toggle(songs.media.id, songs.media.userPreferredName, track)
        }
        button()
    }
}

@Composable
internal fun SongControls(songs: SongPlayer, modifier: Modifier = Modifier) {
    val current = songs.playing ?: return
    Column(modifier.card()) {
        if (!songs.audioOnly) androidx.compose.runtime.key(songs.session) { songs.Picture() }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(ThemeQueue.label(current), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (songs.index > 0) Round(Icons.Previous, text(R.string.previous)) { songs.start(songs.queue, songs.index - 1) }
            Round(if (songs.paused) Icons.PlayArrow else Icons.Pause, text(if (songs.paused) R.string.theme_play else R.string.theme_pause)) { songs.pause() }
            if (songs.index < songs.queue.lastIndex) Round(Icons.Next, text(R.string.next)) { songs.start(songs.queue, songs.index + 1) }
            Round(Icons.Close, text(R.string.close)) { songs.stop() }
        }
    }
}
