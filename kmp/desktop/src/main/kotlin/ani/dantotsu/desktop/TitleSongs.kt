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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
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
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect

internal fun currentThemePrefs() = ThemePlaybackPreferences(
    resolution = ResolutionPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredResolution)),
    source = SourcePref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSource)),
    credits = CreditsPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredCredits)),
    subtitles = SubtitlesPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSubtitles)),
)

/** Holds AnimeThemes lookup state for one title page, delegating playback to [player]. */
internal class SongsState(
    val media: Media,
    scope: CoroutineScope,
    val downloads: Downloads,
    val player: SongPlayer = SongPlayer(scope, downloads),
) {
    var load by mutableStateOf<Load<AnimeThemesData?>>(Load.Loading)
    private val revealed = mutableStateMapOf<Int, Boolean>()
    val expanded = mutableStateMapOf<Boolean, Boolean>()
    private val shield = PrefManager.getVal<Boolean>(PrefName.HideEpisodeSpoilers)

    var attempt by mutableIntStateOf(0)
    val selections = mutableStateMapOf<Int, Int>()
    val preferences = currentThemePrefs()

    var audioOnly: Boolean
        get() = player.audioOnly
        set(value) { player.audioOnly = value }
    val playing get() = player.playing
    val paused get() = player.paused
    val index get() = player.index
    val queue get() = player.queue
    val position get() = player.position

    fun start(tracks: List<ThemeTrack>, at: Int = 0) = player.start(tracks, at, title = media.userPreferredName)
    fun pause() = player.pause()
    fun stop() = player.stop()

    fun hidden(track: ThemeTrack) = revealed[track.entryId] != true && ThemeQueue.shielded(shield, track.episodes, media.userProgress)
    fun reveal(track: ThemeTrack) { revealed[track.entryId] = true }
    fun chosen(choice: ThemeChoice): ThemeTrack = choice.versions.getOrNull((selections[choice.auto.themeId] ?: 0) - 1)
        ?: ThemeQueue.preferredVersion(choice, ::hidden)
}

/**
 * Shared song player backed by mpv. Persists across pages when owned by [AppState];
 * a null [libraryProvider] plays only the files supplied directly (e.g. offline playback tests).
 */
internal open class SongPlayer private constructor(
    private val scope: CoroutineScope,
    private val libraryProvider: (() -> Downloads)?,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) {
    constructor(scope: CoroutineScope, library: Downloads? = null) : this(scope, library?.let { { it } }, Unit)
    constructor(scope: CoroutineScope, libraryProvider: () -> Downloads) : this(scope, libraryProvider, Unit)

    var audioOnly by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly))
    var paused by mutableStateOf(false)
    var buffering by mutableStateOf(false)
        private set
    var queue by mutableStateOf<List<ThemeTrack>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var radio by mutableStateOf(false)
        private set
    var showTitle by mutableStateOf("")
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var artworkUrl by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var expanded by mutableStateOf(false)

    val playing get() = queue.getOrNull(index)
    val active get() = playing != null
    val currentShowTitle get() = playing?.showTitle?.takeIf { it.isNotBlank() } ?: showTitle
    val hasNext get() = queue.isNotEmpty() && (index + 1 < queue.size || radio)
    val hasPrev get() = index > 0
    val showsPause get() = active && !paused && error == null

    private var mpv: Mpv? = null
    val position get() = mpv?.get("time-pos")?.toDoubleOrNull() ?: (positionMs / 1000.0)
    var session by mutableIntStateOf(0)
        private set
    private val lock = Any()
    private var frame: Image? = null
    private var drawn by mutableIntStateOf(0)
    private var artworkJob: Job? = null
    private var radioJob: Job? = null
    private var radioNext: suspend () -> ThemeTrack? = { ThemeRadioSession.next() }
    private var consecutiveFailures = 0

    fun matches(other: ThemeTrack): Boolean =
        playing?.let { it.themeId == other.themeId && it.entryId == other.entryId } == true

    fun start(tracks: List<ThemeTrack>, at: Int = 0) = start(tracks, at, title = "", radioMode = false)

    fun start(
        tracks: List<ThemeTrack>,
        at: Int = 0,
        title: String = "",
        radioMode: Boolean = false,
        startPositionMs: Long = 0L,
    ) {
        val safeAt = at.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        val track = tracks.getOrNull(safeAt) ?: return stop()
        if (!radioMode) ThemeRadioSession.stop()
        radio = radioMode
        showTitle = title.ifBlank { track.showTitle }
        consecutiveFailures = 0
        loadTrack(tracks, safeAt, startPositionMs)
    }

    fun playOrToggle(tracks: List<ThemeTrack>, at: Int = 0, title: String = "") {
        val target = tracks.getOrNull(at) ?: return
        if (!radio && matches(target) && error == null) {
            togglePause()
            return
        }
        start(tracks, at, title, radioMode = false)
    }

    fun startRadio(first: ThemeTrack, nextProvider: suspend () -> ThemeTrack? = { ThemeRadioSession.next() }) {
        radioNext = nextProvider
        start(listOf(first), 0, title = first.showTitle, radioMode = true)
    }

    /** Switches between video and audio-only mode, preserving playback position if a song is active. */
    @JvmName("changeAudioOnly")
    fun setAudioOnly(audio: Boolean) {
        if (audioOnly == audio) return
        audioOnly = audio
        PrefManager.setVal(PrefName.AnimeThemesAudioOnly, audio)
        val currentQueue = queue
        if (currentQueue.isEmpty()) return
        val resumeMs = positionMs.takeIf { it > 1_000L && (durationMs <= 0L || it < durationMs - 2_000L) } ?: 0L
        loadTrack(currentQueue, index, startPositionMs = resumeMs)
    }

    private fun loadTrack(tracks: List<ThemeTrack>, at: Int, startPositionMs: Long = 0L) {
        val track = tracks.getOrNull(at) ?: return stop()
        val library = libraryProvider?.invoke()
        val sources = if (library == null) {
            listOf(track.url) + track.fallbackUrls
        } else {
            val saved = library.library.value
            val audio = saved.song(track, ThemeFileKind.AUDIO)?.part(0)?.path
            val video = saved.song(track, ThemeFileKind.VIDEO)?.part(0)?.path
            val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
            ThemeQueue.sources(track, audioOnly, audio, video, offline)
                .filter { !offline || it == audio || it == video }
        }
        if (sources.isEmpty()) {
            stop()
            snackString(text(R.string.theme_error_named, track.songTitle.ifBlank { track.tag }))
            return
        }
        play(tracks, at, sources, startPositionMs)
    }

    private fun closePlayer() {
        synchronized(lock) { session++; frame?.close(); frame = null }
        mpv?.close()
        mpv = null
    }

    private fun play(tracks: List<ThemeTrack>, at: Int, sources: List<String>, startPositionMs: Long = 0L) {
        val track = tracks[at]
        radioJob?.cancel()
        artworkJob?.cancel()
        closePlayer()
        queue = tracks
        index = at
        paused = false
        buffering = true
        error = null
        positionMs = startPositionMs
        durationMs = 0L
        val owner = session
        resolveArtwork(track, owner)
        if (!Mpv.isThere) {
            buffering = false
            error = "mpv isn't installed"
            snackString("mpv isn't installed")
            return
        }
        val url = sources.first()
        var pendingSeek = startPositionMs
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
                onChange = { name, value ->
                    scope.launch {
                        if (owner != session) return@launch
                        when (name) {
                            "pause" -> if (value is Boolean) paused = value
                            "paused-for-cache" -> if (value is Boolean) buffering = value
                            "duration" -> if (value is Double && value > 0.0) durationMs = (value * 1000.0).toLong()
                            "time-pos" -> if (value is Double && value >= 0.0) {
                                val ms = (value * 1000.0).toLong()
                                if (positionMs == 0L || abs(ms - positionMs) >= 200L) positionMs = ms
                            }
                        }
                    }
                },
                onLoaded = {
                    scope.launch {
                        if (owner != session) return@launch
                        buffering = false
                        consecutiveFailures = 0
                        if (pendingSeek > 0L) {
                            val target = pendingSeek
                            pendingSeek = 0L
                            mpv?.command("seek", (target / 1000.0).toString(), "absolute")
                        }
                    }
                },
                onEnd = { err ->
                    scope.launch {
                        if (owner != session) return@launch
                        if (err == null) {
                            if (at + 1 < tracks.size) loadTrack(tracks, at + 1)
                            else if (radio) loadNextRadioTrack()
                            else stop()
                        } else if (sources.size > 1) {
                            play(tracks, at, sources.drop(1), startPositionMs)
                        } else {
                            handleFailure(track)
                        }
                    }
                },
            )
            mpv = player
            player.watchSwitch("pause")
            player.watchSwitch("paused-for-cache")
            player.watchNumber("time-pos")
            player.watchNumber("duration")
            check(player.command("loadfile", url, "replace"))
        }.onFailure {
            handleFailure(track)
        }
    }

    private fun resolveArtwork(track: ThemeTrack, owner: Int) {
        val localCover = libraryProvider?.invoke()?.library?.value?.saved
            ?.firstOrNull { it.info.kind == Medium.Song && it.info.mediaId == track.mediaId && it.cover != null }
            ?.cover?.toURI()?.toString()
        artworkUrl = track.coverUrl?.takeIf { it.isNotBlank() } ?: localCover
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !ThemeReach.needsCheck(track.url)
        if (offline || track.songTitle.isBlank()) return
        artworkJob = scope.launch {
            val resolved = runCatching { ThemeArtworkResolver.resolve(track, offline = false) }.getOrNull()
            if (owner == session && !resolved.isNullOrBlank()) artworkUrl = resolved
        }
    }

    private fun handleFailure(track: ThemeTrack) {
        consecutiveFailures++
        if (consecutiveFailures < MAX_FAILURES && hasNext) {
            next()
            return
        }
        if (radio) {
            closePlayer()
            buffering = false
            paused = true
            error = text(R.string.theme_error_named, track.songTitle.ifBlank { track.tag })
            snackString(error)
        } else {
            stop()
            snackString(text(R.string.theme_error_named, track.songTitle.ifBlank { track.tag }))
        }
    }

    private fun loadNextRadioTrack() {
        radioJob?.cancel()
        closePlayer()
        val owner = session
        buffering = true
        error = null
        radioJob = scope.launch {
            val nextTrack = runCatching { withContext(Dispatchers.IO) { radioNext() } }.getOrNull()
            if (owner != session) return@launch
            if (nextTrack == null) {
                radio = false
                buffering = false
                paused = true
                error = text(R.string.themes_none_found)
                snackString(R.string.themes_none_found)
                return@launch
            }
            val updated = queue + nextTrack
            loadTrack(updated, updated.lastIndex)
        }
    }

    fun pause() = togglePause()

    fun togglePause() {
        if (!active) return
        if (mpv == null && error != null) {
            consecutiveFailures = 0
            loadTrack(queue, index)
            return
        }
        setPaused(!paused)
    }

    @JvmName("changePaused")
    fun setPaused(pause: Boolean) {
        if (!active) return
        paused = pause
        mpv?.set("pause", if (pause) "yes" else "no")
    }

    fun next() {
        if (!hasNext) return
        if (index + 1 < queue.size) loadTrack(queue, index + 1)
        else if (radio) loadNextRadioTrack()
    }

    fun previous() {
        if (!active) return
        if (!buffering && positionMs > 3_000L) {
            seekTo(0L)
            return
        }
        if (index > 0) loadTrack(queue, index - 1)
    }

    fun seekTo(ms: Long) {
        if (!active || buffering) return
        val target = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        positionMs = target
        mpv?.command("seek", (target / 1000.0).toString(), "absolute")
        windowSystem.mediaSeeked(target)
    }

    fun stop() {
        radioJob?.cancel()
        radioJob = null
        artworkJob?.cancel()
        artworkJob = null
        closePlayer()
        if (radio) ThemeRadioSession.stop()
        radio = false
        queue = emptyList()
        index = 0
        showTitle = ""
        paused = false
        buffering = false
        positionMs = 0L
        durationMs = 0L
        artworkUrl = null
        error = null
        expanded = false
        consecutiveFailures = 0
    }

    /** Handles hardware media keys when a song is playing and no episode video owns playback. */
    fun key(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || !active) return false
        return when (event.key) {
            Key.MediaPlayPause -> { togglePause(); true }
            Key.MediaPlay -> { setPaused(false); true }
            Key.MediaPause -> { setPaused(true); true }
            Key.MediaStop -> { stop(); true }
            Key.MediaNext -> { if (hasNext) next(); true }
            Key.MediaPrevious -> { if (hasPrev || positionMs > 3_000L) previous(); true }
            else -> false
        }
    }

    /** Preview-only helper for UI checks that draw player chrome without starting mpv. */
    internal fun showFixture(
        tracks: List<ThemeTrack>,
        at: Int = 0,
        title: String = "",
        radioMode: Boolean = false,
        position: Long = 0L,
        duration: Long = 0L,
        isPaused: Boolean = false,
        artwork: String? = null,
    ) {
        queue = tracks
        index = at.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        showTitle = title.ifBlank { playing?.showTitle.orEmpty() }
        radio = radioMode
        positionMs = position
        durationMs = duration
        paused = isPaused
        buffering = false
        error = null
        artworkUrl = artwork ?: playing?.coverUrl
    }

    @Composable
    fun Picture(modifier: Modifier = Modifier) {
        Canvas(modifier.fillMaxWidth().aspectRatio(16f / 9).clip(cardShape(14.dp)).background(androidx.compose.ui.graphics.Color.Black)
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

    private companion object {
        const val MAX_FAILURES = 3
    }
}

@Composable
internal fun rememberSongs(media: Media, downloads: Downloads, player: SongPlayer? = null): SongsState {
    val scope = rememberCoroutineScope()
    val songs = remember(media.id, player) {
        if (player != null) SongsState(media, scope, downloads, player) else SongsState(media, scope, downloads)
    }
    LaunchedEffect(media.id, songs.attempt) {
        if (songs.load is Load.Done) return@LaunchedEffect
        songs.load = Load.Loading
        songs.load = try {
            when (val result = AnimeThemes.repository.lookupShared(media.id, media.idMAL, forceRefresh = songs.attempt > 0).await()) {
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
    // Only a page-local player stops on leave; the app's persistent player continues across pages.
    if (player == null) DisposableEffect(media.id) { onDispose { songs.stop() } }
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
    val choices = data?.let {
        ThemeQueue.choices(it, songs.preferences).map { choice ->
            ThemeQueue.withShow(choice, songs.media.id, songs.media.userPreferredName, songs.media.cover)
        }
    }.orEmpty()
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
            Round(Icons.Episodes, text(R.string.video), !songs.audioOnly) { songs.player.setAudioOnly(false) }
            Round(Icons.Sound, text(R.string.theme_audio_only), songs.audioOnly) { songs.player.setAudioOnly(true) }
            val app = LocalApp.current
            if (app != null) Round(Icons.Filter, text(R.string.theme_video_settings)) { app.openSettings(Part.PLAYER) }
        }
    }
    if (songs.playing != null && !songs.player.expanded) item("now-playing") {
        val shared = LocalApp.current?.songPlayer === songs.player
        if (!songs.audioOnly || !shared) {
            SongControls(songs.player, Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp))
        }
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
    val active = songs.player.matches(track)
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
            if (songs.hasPrev || songs.positionMs > 3_000L) Round(Icons.Previous, text(R.string.previous)) { songs.previous() }
            Round(if (songs.paused) Icons.PlayArrow else Icons.Pause, text(if (songs.paused) R.string.theme_play else R.string.theme_pause)) { songs.pause() }
            if (songs.hasNext) Round(Icons.Next, text(R.string.next)) { songs.next() }
            Round(Icons.Close, text(R.string.close)) { songs.stop() }
        }
    }
}
