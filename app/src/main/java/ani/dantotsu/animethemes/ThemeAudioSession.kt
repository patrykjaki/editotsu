package ani.dantotsu.animethemes

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.session.MediaSession
import ani.dantotsu.R
import ani.dantotsu.isOnline
import ani.dantotsu.media.anime.AnimePlayerService
import ani.dantotsu.media.anime.PlayerActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Snapshot of background audio-only AnimeThemes playback for mini bars and row indicators. */
data class ThemeAudioState(
    val active: Boolean = false,
    val track: ThemeTrack? = null,
    val showTitle: String = "",
    val playing: Boolean = false,
    val buffering: Boolean = false,
    /** False when paused, also while the track is still loading. */
    val playWhenReady: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasNext: Boolean = false,
    val hasPrev: Boolean = false,
    val radio: Boolean = false,
    val error: String? = null,
    val artworkUrl: String? = null,
) {
    /** What play/pause shows: a track that is loading and will start counts as playing. */
    val showsPause: Boolean get() = playing || (buffering && playWhenReady)

    fun matches(other: ThemeTrack): Boolean =
        active && track != null && track.themeId == other.themeId && track.entryId == other.entryId
}

/**
 * Service-owned background audio-only AnimeThemes session backed by Media3 [ExoPlayer]
 * and [AnimePlayerService]. Keeps [is.xyz.mpv.MPV] untouched for video playback.
 */
@OptIn(UnstableApi::class)
object ThemeAudioSession {
    internal const val MAX_CONSECUTIVE_FAILURES = 3

    /** Longer than any lookup takes, waits between retries included. */
    private const val SILENCE_US = 10 * 60 * 1_000_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(ThemeAudioState())
    val state: StateFlow<ThemeAudioState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var queue: MutableList<ThemeTrack> = mutableListOf()
    private var index: Int = 0
    private var showTitle: String = ""
    private var radio: Boolean = false
    private var consecutiveFailures: Int = 0

    /** The next song's address is still being looked up and [holdWithSilence] fills the wait. */
    private var resolving: Boolean = false
    private var loadJob: Job? = null
    private var artworkJob: Job? = null
    private var progressJob: Job? = null
    private var currentArtworkUrl: String? = null

    /**
     * Single entry point for Themes screens: plays via background audio when Audio-Only is enabled,
     * otherwise stops any active audio session and opens fullscreen video [PlayerActivity].
     */
    fun openQueue(
        context: Context,
        tracks: List<ThemeTrack>,
        startIndex: Int,
        title: String,
        radioMode: Boolean = false,
        sessionActivityIntent: Intent? = null,
    ) {
        if (PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)) {
            play(context, tracks, startIndex, title, radioMode, sessionActivityIntent)
        } else {
            stop(context)
            PlayerActivity.openThemes(context, tracks, startIndex, title, radio = radioMode)
        }
    }

    /**
     * Starts (or toggles if the exact same track is already active) background audio playback.
     * Must be called from the foreground so [AnimePlayerService] starts cleanly on Android 14+.
     */
    fun play(
        context: Context,
        tracks: List<ThemeTrack>,
        startIndex: Int,
        title: String,
        radioMode: Boolean = false,
        sessionActivityIntent: Intent? = null,
    ) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val target = tracks[safeIndex]

        // Tapping the already-active track toggles play/pause instead of restarting at 0:00,
        // unless it previously errored or went idle (in which case retry loading it).
        val current = _state.value
        val activePlayer = player
        // Its address is still being checked: another tap must not start that over.
        if (current.active && !radioMode && current.matches(target) && current.error == null && loadJob?.isActive == true) {
            togglePlayPause()
            return
        }
        if (current.active && !radioMode && current.matches(target) &&
            current.error == null && activePlayer != null &&
            activePlayer.playbackState != Player.STATE_IDLE
        ) {
            togglePlayPause()
            return
        }

        val app = context.applicationContext
        appContext = app
        queue = tracks.toMutableList()
        index = safeIndex
        showTitle = title
        radio = radioMode
        consecutiveFailures = 0

        runOnMain {
            ensurePlayerAndSession(app, sessionActivityIntent)
            loadTrackAt(index)
        }
    }

    fun togglePlayPause() {
        runOnMain {
            val p = player ?: return@runOnMain
            if (p.playbackState == Player.STATE_IDLE && loadJob?.isActive != true) {
                // It failed and has nothing loaded: play means try again.
                consecutiveFailures = 0
                loadTrackAt(index)
                return@runOnMain
            }
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
                p.play()
            } else if (p.playWhenReady) {
                p.pause()
            } else {
                p.play()
            }
            syncState()
        }
    }

    fun next() {
        runOnMain {
            if (!canGoNext(index, queue.size, radio)) return@runOnMain
            if (index + 1 < queue.size) {
                index++
                loadTrackAt(index)
            } else if (radio) {
                loadNextRadioTrack()
            }
        }
    }

    fun previous() {
        runOnMain {
            val p = player
            if (p != null && !resolving && p.currentPosition > 3_000L) {
                p.seekTo(0L)
                syncState()
                return@runOnMain
            }
            if (index > 0) {
                index--
                loadTrackAt(index)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        runOnMain {
            if (resolving) return@runOnMain
            val p = player ?: return@runOnMain
            val dur = p.duration.takeIf { it > 0L && it != C.TIME_UNSET }
            val clamped = if (dur != null) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
            p.seekTo(clamped)
            _state.value = _state.value.copy(positionMs = clamped)
        }
    }

    /** Stops background audio and hands the current queue/track to fullscreen video [PlayerActivity]. */
    fun openInVideoPlayer(context: Context) {
        val currentQueue = queue.toList()
        val currentIndex = index.coerceIn(0, (currentQueue.size - 1).coerceAtLeast(0))
        val currentTitle = showTitle
        val currentRadio = radio
        val st = _state.value
        val resumeMs = if (st.positionMs > 1_000L && (st.durationMs <= 0L || st.positionMs < st.durationMs - 2_000L)) {
            st.positionMs
        } else {
            0L
        }
        stop(context)
        if (currentQueue.isNotEmpty()) {
            PlayerActivity.openThemes(
                context,
                currentQueue,
                currentIndex,
                currentTitle,
                radio = currentRadio,
                forceVideo = true,
                startPositionMs = resumeMs,
            )
        }
    }

    fun stop(context: Context? = appContext) {
        runOnMain {
            releaseInternal()
            context?.let { AnimePlayerService.stop(it.applicationContext) }
        }
    }

    /** Called by [AnimePlayerService.onDestroy] when the service is torn down externally. */
    fun onServiceDestroyed() {
        runOnMain { releaseInternal() }
    }

    val isPlayingNow: Boolean
        get() = _state.value.active && (_state.value.playing || _state.value.buffering)

    internal fun canGoNext(currentIndex: Int, queueSize: Int, radioMode: Boolean): Boolean =
        queueSize > 0 && (currentIndex + 1 < queueSize || radioMode)

    internal fun shouldStopAfterFailure(failures: Int): Boolean =
        failures >= MAX_CONSECUTIVE_FAILURES

    private fun ensurePlayerAndSession(app: Context, launchIntent: Intent?) {
        if (player == null) {
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            val exo = ExoPlayer.Builder(app)
                .setAudioAttributes(audioAttrs, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
            exo.trackSelectionParameters = exo.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
            exo.addListener(playerListener)
            player = exo

            val forwarding = object : ForwardingPlayer(exo) {
                override fun getAvailableCommands(): Player.Commands {
                    val b = super.getAvailableCommands().buildUpon()
                    if (canGoNext(index, queue.size, radio)) b.add(COMMAND_SEEK_TO_NEXT)
                    if (index > 0) b.add(COMMAND_SEEK_TO_PREVIOUS)
                    return b.build()
                }

                override fun isCommandAvailable(command: Int): Boolean = when (command) {
                    COMMAND_SEEK_TO_NEXT -> canGoNext(index, queue.size, radio)
                    COMMAND_SEEK_TO_PREVIOUS -> index > 0 || currentPosition > 3_000L
                    else -> super.isCommandAvailable(command)
                }

                // Not the length of the silence while a song loads.
                override fun getDuration(): Long = if (resolving) C.TIME_UNSET else super.getDuration()
                override fun getCurrentPosition(): Long = if (resolving) 0L else super.getCurrentPosition()
                override fun hasNextMediaItem(): Boolean = canGoNext(index, queue.size, radio)
                override fun hasPreviousMediaItem(): Boolean = index > 0
                override fun seekToNext() = next()
                override fun seekToNextMediaItem() = next()
                override fun seekToPrevious() = previous()
                override fun seekToPreviousMediaItem() = previous()
            }

            val builder = MediaSession.Builder(app, forwarding)
                .setId("editotsu_theme_audio")
            val pi = buildSessionPendingIntent(app, launchIntent)
            if (pi != null) builder.setSessionActivity(pi)
            val session = builder.build()
            mediaSession = session
            AnimePlayerService.start(app, session)
            startProgressTicker()
        } else {
            val session = mediaSession
            val pi = buildSessionPendingIntent(app, launchIntent)
            if (session != null && pi != null) {
                session.setSessionActivity(pi)
            }
            if (session != null && AnimePlayerService.activeSession !== session) {
                AnimePlayerService.start(app, session)
            }
        }
    }

    private fun buildSessionPendingIntent(app: Context, launchIntent: Intent?): PendingIntent? {
        val intent = (launchIntent ?: Intent(app, ThemesActivity::class.java)).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            app,
            4042,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun loadTrackAt(targetIndex: Int, play: Boolean = true) {
        val track = queue.getOrNull(targetIndex) ?: return
        loadJob?.cancel()
        artworkJob?.cancel()
        val titleForTrack = track.showTitle.ifBlank { showTitle }
        currentArtworkUrl = track.coverUrl?.takeIf { it.isNotBlank() }
        // The old track stops at once, so it cannot play on or end while the address is checked.
        holdWithSilence(mediaItem(track, titleForTrack, uri = null))
        // Said now and not once the address is found: a pause pressed meanwhile stays one.
        if (play) player?.playWhenReady = true
        _state.value = ThemeAudioState(
            active = true,
            track = track,
            showTitle = titleForTrack,
            playing = false,
            buffering = true,
            positionMs = 0L,
            durationMs = 0L,
            hasNext = canGoNext(targetIndex, queue.size, radio),
            hasPrev = targetIndex > 0,
            radio = radio,
            artworkUrl = currentArtworkUrl,
        )

        artworkJob = scope.launch {
            val app = appContext ?: return@launch
            val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !isOnline(app)
            val resolved = ThemeArtworkResolver.resolve(track, offline = offline)
            if (resolved != null && _state.value.matches(track) && resolved != currentArtworkUrl) {
                currentArtworkUrl = resolved
                _state.value = _state.value.copy(artworkUrl = resolved)
                val exo = player
                val currentItem = exo?.currentMediaItem
                if (exo != null && currentItem != null && currentItem.mediaId == "${track.themeId}:${track.entryId}") {
                    val updatedMeta = currentItem.mediaMetadata.buildUpon()
                        .setArtworkUri(Uri.parse(resolved))
                        .build()
                    exo.replaceMediaItem(
                        exo.currentMediaItemIndex,
                        currentItem.buildUpon().setMediaMetadata(updatedMeta).build(),
                    )
                }
            }
        }

        loadJob = scope.launch {
            val app = appContext ?: return@launch
            val downloads = ThemeDownloads(app)
            val savedAudio = downloads.savedUri(track, ThemeFileKind.AUDIO)?.toString()
            val savedVideo = downloads.savedUri(track, ThemeFileKind.VIDEO)?.toString()
            val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !isOnline(app)
            val sources = ThemeQueue.sources(
                track = track,
                audioOnly = true,
                savedAudio = savedAudio,
                savedVideo = savedVideo,
                offline = offline,
            )
            val attempts = ThemeQueue.attempts(sources)
            var lastReach: ThemeReachResult? = null
            var chosenUrl: String? = null

            for (attempt in attempts) {
                val waitMs = ThemeQueue.delayFor(attempt, lastReach)
                if (waitMs > 0L) delay(waitMs)
                if (!ThemeReach.needsCheck(attempt.url)) {
                    chosenUrl = attempt.url
                    break
                }
                val reach = ThemeReach.check(attempt.url)
                lastReach = reach
                if (reach is ThemeReachResult.Ok) {
                    chosenUrl = attempt.url
                    break
                }
            }

            val exo = player ?: return@launch
            if (chosenUrl == null) {
                handleTrackFailure(app.getString(R.string.anime_themes_failed))
                return@launch
            }

            resolving = false
            exo.setMediaItem(mediaItem(track, titleForTrack, Uri.parse(chosenUrl)))
            exo.prepare()
            syncState()
        }
    }

    private fun mediaItem(track: ThemeTrack, title: String, uri: Uri?): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.songTitle.ifBlank { track.tag })
            .setArtist(track.artist.ifBlank { title })
            .setAlbumTitle(title)
            .setDisplayTitle(ThemeQueue.label(track))
        currentArtworkUrl?.let { metadata.setArtworkUri(Uri.parse(it)) }
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId("${track.themeId}:${track.entryId}")
            .setMediaMetadata(metadata.build())
            .build()
    }

    /**
     * Plays silence under the name of [item] until the next song is found. A player that is stopped or
     * empty between two songs takes the service out of the foreground; with the screen off it can't go
     * back, and Android ends the music a minute later.
     */
    private fun holdWithSilence(item: MediaItem?) {
        val exo = player ?: return
        resolving = true
        val silence = SilenceMediaSource(SILENCE_US)
        if (item != null) silence.updateMediaItem(item)
        exo.setMediaSource(silence)
        exo.prepare()
    }

    private fun loadNextRadioTrack() {
        loadJob?.cancel()
        holdWithSilence(player?.currentMediaItem)
        player?.playWhenReady = true
        _state.value = _state.value.copy(playing = false, buffering = true, error = null)
        loadJob = scope.launch {
            val nextTrack = ThemeRadioSession.next()
            if (nextTrack == null) {
                val app = appContext
                handleTrackFailure(app?.getString(R.string.themes_none_found) ?: "No more themes")
                return@launch
            }
            queue.add(nextTrack)
            index = queue.lastIndex
            loadTrackAt(index, play = false)
        }
    }

    private fun handleTrackFailure(reason: String) {
        consecutiveFailures++
        if (shouldStopAfterFailure(consecutiveFailures) || !canGoNext(index, queue.size, radio)) {
            resolving = false
            player?.pause()
            player?.stop()
            _state.value = _state.value.copy(
                playing = false,
                buffering = false,
                error = reason,
            )
            return
        }
        next()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && !resolving) {
                consecutiveFailures = 0
            }
            if (playbackState == Player.STATE_ENDED && !resolving) {
                if (canGoNext(index, queue.size, radio)) {
                    next()
                    return
                }
            }
            syncState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying && !resolving) consecutiveFailures = 0
            syncState()
        }

        override fun onPlayerError(error: PlaybackException) {
            handleTrackFailure(error.localizedMessage ?: "Playback error")
        }
    }

    private fun syncState() {
        val exo = player ?: return
        val track = queue.getOrNull(index) ?: return
        val titleForTrack = track.showTitle.ifBlank { showTitle }
        val duration = exo.duration.takeIf { !resolving && it > 0L && it != C.TIME_UNSET } ?: 0L
        val pos = if (resolving) 0L else exo.currentPosition.coerceAtLeast(0L)
        // Only after a song failed: while one is looked up, silence plays.
        val idle = exo.playbackState == Player.STATE_IDLE
        _state.value = ThemeAudioState(
            active = true,
            track = track,
            showTitle = titleForTrack,
            playing = exo.isPlaying && !resolving,
            buffering = resolving || exo.playbackState == Player.STATE_BUFFERING,
            playWhenReady = exo.playWhenReady,
            positionMs = pos,
            durationMs = duration,
            hasNext = canGoNext(index, queue.size, radio),
            hasPrev = index > 0,
            radio = radio,
            error = _state.value.error.takeIf { idle },
            artworkUrl = currentArtworkUrl,
        )
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (player != null) {
                val exo = player
                if (exo != null && exo.isPlaying && !resolving) {
                    val duration = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    _state.value = _state.value.copy(
                        positionMs = exo.currentPosition.coerceAtLeast(0L),
                        durationMs = duration,
                    )
                }
                delay(500L)
            }
        }
    }

    private fun releaseInternal() {
        loadJob?.cancel()
        loadJob = null
        artworkJob?.cancel()
        artworkJob = null
        currentArtworkUrl = null
        progressJob?.cancel()
        progressJob = null
        mediaSession?.let { session ->
            if (AnimePlayerService.activeSession === session) {
                AnimePlayerService.activeSession = null
            }
            runCatching { session.release() }
        }
        mediaSession = null
        player?.let { exo ->
            exo.removeListener(playerListener)
            runCatching { exo.release() }
        }
        player = null
        queue.clear()
        index = 0
        consecutiveFailures = 0
        resolving = false
        _state.value = ThemeAudioState()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
