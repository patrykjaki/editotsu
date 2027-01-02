package ani.dantotsu.desktop.player

import kotlinx.coroutines.delay
import java.io.File
import ani.dantotsu.media.anime.player.SyncDelayOverride
import ani.dantotsu.media.anime.player.ScreenshotName
import ani.dantotsu.media.anime.player.PlayerSyncSession
import ani.dantotsu.media.anime.SleepTimer
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.connections.subtitles.SubtitleText
import ani.dantotsu.connections.subtitles.OnlineSubtitles
import ani.dantotsu.connections.subtitles.OnlineSubtitle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.R
import ani.dantotsu.desktop.dataFolder
import ani.dantotsu.desktop.text
import ani.dantotsu.media.Media
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.anime.EpisodeStreams
import ani.dantotsu.media.anime.RefusedBySource
import ani.dantotsu.media.anime.Skip
import ani.dantotsu.media.anime.Stream
import ani.dantotsu.media.anime.StreamList
import ani.dantotsu.media.anime.SubtitlePick
import ani.dantotsu.media.SourceSearch
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.anime.WatchedEpisode
import ani.dantotsu.media.anime.nextup.UpNext
import ani.dantotsu.media.anime.nextup.UpNextMoment
import ani.dantotsu.media.anime.nextup.UpNextState
import ani.dantotsu.media.anime.player.ActiveVideoPipeline
import ani.dantotsu.media.anime.player.ExternalSubtitle
import ani.dantotsu.media.anime.player.MpvNetworkOptions
import ani.dantotsu.media.anime.player.MpvSubtitleStyleMapper
import ani.dantotsu.media.anime.player.PlaybackRequest
import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.ResizeMode
import ani.dantotsu.media.anime.player.SubtitleStylingStore
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.media.anime.player.VideoPipelineConfig
import ani.dantotsu.media.anime.player.VideoPipelinePrefsMapper
import ani.dantotsu.media.anime.player.VideoPipelineTarget
import ani.dantotsu.media.anime.player.holdSpeed
import ani.dantotsu.media.anime.player.mpvProperties
import ani.dantotsu.media.anime.player.originFromSourceClass
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.addons.torrent.TorrentServerService
import ani.dantotsu.torrent.TorrentLinks
import ani.dantotsu.torrent.TorrentRelayLink
import ani.dantotsu.torrent.TorrentSeekSignal
import ani.dantotsu.torrent.TorrentSwitch
import ani.dantotsu.util.Logger
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image

/** The subtitles that others offer for the episode. They stay while the list is closed. */
class OnlineSearch(private val scope: CoroutineScope) {
    private var job: Job? = null
    var words by mutableStateOf("")
    var provider by mutableStateOf<String?>(null)
    var language by mutableStateOf<String?>(null)
    /** Null before anything was looked for. */
    var found by mutableStateOf<List<OnlineSubtitle>?>(null)
        internal set
    var searches by mutableStateOf(false)
        private set

    fun search(media: Media, episode: Episode) {
        job?.cancel()
        searches = true
        job = scope.launch {
            val all = withContext(Dispatchers.IO) { runCatching { OnlineSubtitles.find(media, episode, words) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList()) }
            found = all
            provider = provider?.takeIf { one -> all.any { it.provider == one } }
            language = language?.takeIf { one -> all.any { it.language == one } }
            searches = false
        }
    }

    fun forget() {
        job?.cancel()
        words = ""; provider = null; language = null; found = null; searches = false
    }
}

/** What is on instead of the video, or [PLAYING]. */
sealed interface Phase {
    /** Something chosen before is looked for. */
    data object Starting : Phase

    /** Somebody has to choose. [more] while others may still come. */
    class Choosing(val list: StreamList?, val more: Boolean) : Phase
    data object Playing : Phase
    class Failed(val message: String) : Phase
}

private const val VOLUME = "desktop_volume"
/** How many titles are being watched. */
@Volatile private var players = 0

private const val KEEP_EVERY_MS = 5_000L

/** More than any subtitle has: somebody took another file. */
private const val BIGGEST_SUBTITLE = 20_000_000L

/** Shorter steps of the time aren't worth drawing the controls again. */
private const val STEP_MS = 200L

/** No notch of the wheel for so long: that was the last one. */
private const val AIM_MS = 200L

/** What is spoken, unless somebody chose another one. */
private const val SPOKEN = "jpn,ja,eng,en,Japanese,English"

/** A jump in the player's own window that takes longer waits for a part of a torrent that isn't there yet. */
private const val STUCK_MS = 400L

/**
 * One title being watched, from episode to episode. It outlives no page: [close] ends it. [onSeen] hears that the lists may have
 * changed, [onLeft] that somebody closed the program it played in.
 */
class Watching(val media: Media, val titles: WatchTitle, private val scope: CoroutineScope, private val onLeft: () -> Unit = {}, private val onSeen: () -> Unit) : VideoPipelineTarget {
    private val streams = EpisodeStreams(titles)
    private val lock = Any()
    private var job: Job? = null
    private var seenJob: Job? = null
    private var mpv: VideoPlayer? = null
    private var size = 0 to 0
    private val nextUp = UpNext()
    private var closed = false
    private val sleep = SleepTimer()
    private var sleepJob: Job? = null

    init { PlayerSyncSession.reset(); players++ }

    var key by mutableStateOf("")
        private set
    var phase by mutableStateOf<Phase>(Phase.Starting)
        private set
    /** The list of streams over a video that goes on. */
    var changing by mutableStateOf<Phase.Choosing?>(null)
        private set
    private var now: WatchedEpisode? = null

    /** From the first picture on, also between two episodes; not while somebody has to choose what to play. */
    var onVideo by mutableStateOf(false)
        private set
    private var wantsOutside = InstalledMpv.isWanted
    /** The name of the program it plays in, when that isn't this one. */
    var outside by mutableStateOf<String?>(null)
        private set
    /** It plays in a window of its own, so no page has to stay open for it. */
    val goesOnOutside get() = outside != null && (phase == Phase.Playing || phase == Phase.Starting)
    private var stuck: Job? = null
    private var stream: Stream? = null
    internal val downloadableStream get() = stream?.takeIf { downloadableVideo != null }
    internal val downloadableVideo get() = stream?.video?.takeIf { phase == Phase.Playing && !isOwnFile && torrent == null }
    private var request: PlaybackRequest? = null

    /** Each change is a new picture to draw. */
    var drawn by mutableLongStateOf(0L)
        private set
    private var picture: Image? = null

    var position by mutableLongStateOf(0L)
        private set
    /** Where the wheel leads, until the video follows. */
    private var aim by mutableStateOf<Long?>(null)
    private var following: Job? = null
    /** What the controls show: the [position], or where the wheel leads. */
    val placeShown: Long get() = aim ?: position
    var duration by mutableLongStateOf(0L)
        private set
    var buffered by mutableLongStateOf(0L)
        private set
    var paused by mutableStateOf(false)
        private set
    var waits by mutableStateOf(true)
        private set
    private var began = false
    var speed by mutableFloatStateOf(1f)
        private set
    var volume by mutableFloatStateOf(PrefManager.getCustomVal(VOLUME, 100f))
        private set
    /** How much wider than high the video is; 0 before the first one. */
    var shape by mutableDoubleStateOf(0.0)
        private set
    var muted by mutableStateOf(false)
        private set
    var tracks by mutableStateOf<List<PlayerTrack>>(emptyList())
        private set
    var files by mutableStateOf<List<ExternalSubtitle>>(emptyList())
        private set
    var subtitle by mutableStateOf<SubtitlePick>(SubtitlePick.Off)
        private set
    /** What was added to this episode, also while another one is on. */
    var added by mutableStateOf<SubtitlePick.Added?>(null)
        private set
    val online = OnlineSearch(scope)
    var subtitleDelay by mutableLongStateOf(PlayerSyncSession.subtitle.effective(PrefManager.getVal<Int>(PrefName.SubtitleDelayMs).toLong()))
        private set
    var audioDelay by mutableLongStateOf(PlayerSyncSession.audio.effective(PrefManager.getVal<Int>(PrefName.AudioDelayMs).toLong()))
        private set
    var sleeps by mutableStateOf<SleepTimer.Mode>(SleepTimer.Mode.Off)
        private set
    /** The height of the picture as it comes from the source. */
    var quality by mutableIntStateOf(0)
        private set
    var skips by mutableStateOf<List<Skip>>(emptyList())
        private set
    var asksToTrack by mutableStateOf(false)
        private set

    /** The next episode is offered near the end of this one; [UpNextState.Shown.ring] says how near. */
    var upNext by mutableStateOf<UpNextState>(UpNextState.Hidden)
        private set

    /** Faster for as long as the mouse is held. */
    var hurries by mutableStateOf(false)
        private set
    var fills by mutableStateOf(savedFill())
        private set
    private var skipped = emptySet<Skip>()
    private var seen = false
    private var begunSent = false
    /** While a torrent plays. */
    private var torrent by mutableStateOf<TorrentPlay?>(null)
    /** Torrents are off, and this one was picked: the others who share it can see this computer's address, so somebody has to agree. */
    var asksForTorrents by mutableStateOf<Stream?>(null)
        private set
    /** What the wait is for, when it takes longer. */
    val waitWords: String? get() = torrent?.words
    val loadedTo: Long get() = maxOf(buffered, torrent?.loadedTo ?: 0)
    private var keptAt = 0L

    val episode: WatchTitle.Shown? get() = titles.state.value.episodes.find { it.key == key }
    /** The episode as its source has it. */
    val playing: Episode? get() = now?.episode
    val source: String get() = titles.state.value.let { it.from.run { sources.getOrNull(source) }.orEmpty() }
    val speeds: List<Float> get() = now?.speeds.orEmpty()

    /** The part one is in, when it can be skipped. */
    val part: Skip? get() = skips.find { position in it.from until it.to - 1000 }

    /** The one before or after, without fillers when those are left out. */
    fun neighbour(step: Int): WatchTitle.Shown? {
        val order = titles.state.value.let { if (it.from.newestFirst) it.episodes.reversed() else it.episodes }
        val at = order.indexOfFirst { it.key == key }
        if (at < 0) return null
        return if (step < 0) order.getOrNull(at - 1) else order.drop(at + 1).firstOrNull { !it.filler || !WatchedEpisode.skipsFiller }
    }

    /** A file somebody brought: no source has a list for it. */
    val isOwnFile get() = media.isUnlinkedPlayback()

    /** Plays [key], or shows what there is to choose from. [given] plays without asking anyone. */
    fun open(key: String, choose: Boolean = false, given: Stream? = null) {
        if (closed) return
        maybeTellBegun()
        keep()
        job?.cancel()
        mpv?.command("stop")
        this.key = key
        phase = Phase.Starting
        changing = null
        forgetVideo()
        val episode = WatchedEpisode(titles, key)
        now = episode
        online.forget()
        asksToTrack = episode.asksToTrack
        speed = episode.speed()
        job = scope.launch {
            tries {
                val known = given ?: if (isOwnFile) Stream(episode.episode.extractors.orEmpty().first(), 0) else if (choose) null else withContext(Dispatchers.IO) { streams.remembered(episode.episode) }
                if (known != null) return@tries start(known)
                if (!choose && streams.remembers()) snackString(text(R.string.auto_select_server_error))
                list(episode) { phase = it; onVideo = false }
                sayOutside(text(R.string.desktop_choose_in_app))
            }
        }
    }

    /** Asks another source for the same episode, and shows what it has to play. */
    fun chooseSource(index: Int) {
        if (closed) return
        val wanted = episode?.count
        maybeTellBegun()
        keep()
        job?.cancel()
        mpv?.command("stop")
        changing = null
        phase = Phase.Starting
        onVideo = false
        forgetVideo()
        titles.chooseSource(index)
        job = scope.launch {
            val found = titles.state.first { it.from.source == index && it.from.search != SourceSearch.RUNNING && (it.from.search != SourceSearch.FOUND || it.episodes.any(WatchTitle.Shown::playable)) }
            // Sources number their episodes in their own ways: "1", "01", "Episode 1".
            val same = found.episodes.filter { it.playable }.let { all -> all.find { it.key == key } ?: all.find { it.count == wanted } }
            when {
                same != null -> open(same.key, choose = true)
                found.from.search == SourceSearch.FAILED -> fail(text(R.string.source_search_failed))
                else -> fail(text(R.string.source_not_found))
            }
        }
    }

    /** Everything about this episode anew, also the source's own list where it has none yet. */
    fun reload() {
        val episode = titles.episode(key) ?: return chooseSource(titles.state.value.from.source)
        // Otherwise the list from before would do. It stays until there is a new one.
        episode.allStreams = false
        open(key, choose = true)
    }

    private suspend fun list(episode: WatchedEpisode, show: (Phase.Choosing) -> Unit) {
        fun made(more: Boolean) = Phase.Choosing(streams.list(episode.episode), more)
        show(withContext(Dispatchers.IO) { made(more = true) })
        val asking = currentCoroutineContext().job
        withContext(Dispatchers.IO) {
            streams.load(episode.episode) {
                val some = made(more = true)
                // One that comes too late has nothing to say anymore.
                scope.launch { if (asking.isActive) show(some) }
            }
        }
        show(withContext(Dispatchers.IO) { made(more = false) })
    }

    private suspend fun tries(what: suspend () -> Unit) = try {
        what()
    } catch (e: CancellationException) {
        throw e
    } catch (e: RefusedBySource) {
        fail(e.message.orEmpty())
    } catch (e: Exception) {
        // The message can hold an address with a login in it.
        Logger.log("player: ${e::class.simpleName}")
        fail(text(R.string.source_search_failed))
    }

    private fun fail(why: String) {
        phase = Phase.Failed(why)
        onVideo = false
        sayOutside(why)
    }

    /** Where it plays in another window, nobody may be looking at this one. */
    private fun sayOutside(words: String) { if (outside != null) mpv?.command("show-text", words, "8000") }

    fun answerTorrents(yes: Boolean) {
        val chosen = asksForTorrents ?: return
        asksForTorrents = null
        if (!yes) return open(key, choose = true)
        job = scope.launch {
            withContext(Dispatchers.IO) { TorrentSwitch.set(true) }
            tries { start(chosen) }
        }
    }

    /** [elsewhere] plays this and what follows in the person's own player, or no longer there. */
    fun choose(chosen: Stream, elsewhere: Boolean = wantsOutside) {
        val episode = now ?: return
        wantsOutside = elsewhere
        keep()
        job?.cancel()
        changing = null
        streams.choose(episode.episode, chosen)
        job = scope.launch { tries { start(chosen) } }
    }

    /** The list, over the video if there is one. */
    fun changeStream() {
        val episode = now ?: return
        if (changing != null) return leaveList()
        if (phase != Phase.Playing) return open(key, choose = true)
        changing = Phase.Choosing(null, more = true)
        job = scope.launch { tries { list(episode) { changing = it } } }
    }

    /** Another look at what there is, without stopping what plays in another window. */
    fun relist() {
        if (!goesOnOutside) return reload()
        leaveList()
        changeStream()
    }

    fun leaveList() {
        job?.cancel()
        changing = null
    }

    private suspend fun start(chosen: Stream) {
        val episode = now ?: return
        phase = Phase.Starting
        withContext(Dispatchers.IO) { streams.withDirectLink(chosen) }
        val video = chosen.video
        if (video.drm != null) { fail(text(R.string.player_not_available_drm)); return }
        var address = video.file.url
        val shared = TorrentLinks.isTorrentSource(address) || TorrentRelayLink.parse(address) != null
        if (shared) {
            if (!withContext(Dispatchers.IO) { TorrentServerService.isSupported }) { fail(text(R.string.torrent_addon_not_available)); return }
            if (!PrefManager.getVal<Boolean>(PrefName.TorrentEnabled)) { asksForTorrents = chosen; return }
            address = withContext(Dispatchers.IO) { runCatching { Torrents.engine.playbackUrl(address, video.quality.toString(), mayFetch = true) }.onFailure { if (it is CancellationException) throw it }.getOrNull() }
                ?: run { fail(text(R.string.torrent_buffering_failed)); return }
        }
        val before = mpv
        val outer = if (wantsOutside) withContext(Dispatchers.IO) { outsidePlayer() } else null
        if (wantsOutside && outer == null) { wantsOutside = false; snackString(text(R.string.desktop_player_failed, "mpv")) }
        val asked = withContext(Dispatchers.IO) { episode.request(chosen, address, episode.startAt()) }
        stream = chosen
        request = asked
        forgetVideo()
        files = asked.externalSubtitles
        // From here on, as the length of the file is told only once.
        phase = Phase.Playing
        outside = outer?.let { "mpv" }
        onVideo = outer == null
        if (shared) TorrentRelayLink.parse(address)?.let { link ->
            torrent = TorrentPlay(asked, link, scope, { TorrentPlay.Now(position, duration, waits) }) {
                // There is nothing else to choose from.
                if (isOwnFile) return@TorrentPlay scope.launch { mpv?.command("stop"); if (now === episode) fail(text(R.string.torrent_nobody_sharing)) }.let {}
                snackString(text(R.string.torrent_nobody_sharing))
                scope.launch {
                    withContext(Dispatchers.IO) { streams.forgetRelease(episode.episode) }
                    if (now === episode) open(key, choose = true)
                }
            }
        }
        withContext(Dispatchers.IO) {
            episode.begin()
            streams.remember(episode.episode, chosen)
            val player = outer ?: player()
            // A speed chosen in the other window stays for the next episode.
            if (outer == null || outer !== before) player["speed"] = "$speed"
            if (outer != null) player["force-media-title"] = "${media.userPreferredName} • ${systemEpisodeTitle(episode.episode.number, titles.state.value.episodes.find { it.key == episode.key }?.title.orEmpty())}"
            wearSettings()
            player["pause"] = "no"
            player["sid"] = "no"
            if (!player.load(asked.uri, episode.options(asked))) throw IOException("loadfile was refused")
            chosen.extractor.onVideoPlayed(video)
        }
    }

    private fun player(): Mpv = synchronized(lock) {
        mpv as? Mpv ?: Mpv(
            mapOf("volume" to "$volume", "volume-max" to "$loudest", "sub-auto" to "no", "embeddedfonts" to "yes", "sub-fonts-dir" to subtitleFonts(dataFolder()).path, "alang" to SPOKEN),
            onPicture = ::show, onChange = { name, value -> scope.launch { changed(name, value) } },
            onLoaded = { scope.launch(Dispatchers.IO) { loaded() } },
            onEnd = { problem -> if (problem != null) scope.launch { if (phase == Phase.Playing) fail(problem) } },
        ).also {
            mpv?.let(LeavingPlayers::close)
            mpv = it
            listOf("time-pos", "duration", "demuxer-cache-time", "volume", "video-params/aspect", "video-params/h").forEach(it::watchNumber)
            listOf("pause", "paused-for-cache", "eof-reached", "mute").forEach(it::watchSwitch)
            it.resize(size.first, size.second)
            ActiveVideoPipeline.attach(this)
        }
    }

    /** The person's own mpv: the one that is open already, or a new one. Null when there is none, or when it doesn't answer. */
    private fun outsidePlayer(): OutsideMpv? {
        (mpv as? OutsideMpv)?.let { return it }
        val program = InstalledMpv.look() ?: return null
        val new = try {
            OutsideMpv(
                program, onChange = { name, value -> scope.launch { changed(name, value) } }, onLoaded = { scope.launch(Dispatchers.IO) { loaded() } },
                onEnd = { problem -> if (problem != null) scope.launch { if (phase == Phase.Playing) fail(problem) } }, onLeft = { scope.launch { left(it) } },
            )
        } catch (e: IOException) {
            Logger.log("mpv outside: ${e::class.simpleName}")
            return null
        }
        // The person's own settings may say something else.
        if (new["alang"].let { it.isNullOrEmpty() || it == "[]" }) new["alang"] = SPOKEN
        synchronized(lock) {
            if (closed) return null.also { LeavingPlayers.close(new) }
            ActiveVideoPipeline.detach(this)
            mpv?.let(LeavingPlayers::close)
            mpv = new
        }
        return new
    }

    /** Its window was closed, or plays something else now. */
    private fun left(player: OutsideMpv) {
        if (closed || mpv !== player) return
        mpv = null
        val chosen = phase is Phase.Choosing || phase is Phase.Failed
        // Keeps the place, as it still counts as playing.
        if (!chosen) open(key, choose = true)
        outside = null
        onLeft()
    }

    /** Closes the other window. What comes then is the same as when the person closes it there. */
    fun leaveOutside() { mpv?.command("quit") }

    override fun applyVideoPipeline(config: VideoPipelineConfig) {
        (mpv as? Mpv)?.wear(config)
    }

    /** Everything from the settings that can change while something plays. A player outside has settings of its own. */
    fun wearSettings() {
        val player = mpv as? Mpv ?: return
        readDelays()
        player.wear(VideoPipelinePrefsMapper.fromPrefs())
        player.set(fills.mpvProperties())
        request?.let { player.set(MpvSubtitleStyleMapper.properties(SubtitleStylingStore.style(originFromSourceClass(it.sourceClass, isDownload = false)))) }
    }

    private val fillKey get() = "${media.id}_fullscreenInt"
    private fun savedFill() = ResizeMode.entries.getOrElse(PrefManager.getCustomVal(fillKey, PrefManager.getVal<Int>(PrefName.Resize))) { ResizeMode.FIT }

    /** Remembered for this title, as on the phone. */
    fun fill(mode: ResizeMode) {
        fills = mode
        PrefManager.setCustomVal(fillKey, mode.ordinal)
        (mpv as? Mpv)?.set(mode.mpvProperties())
    }

    private fun show(new: Image) {
        synchronized(lock) {
            if (closed) return new.close()
            picture?.close()
            picture = new
        }
        drawn++
    }

    /** Nothing takes the picture away while [draw] uses it. */
    fun withPicture(draw: (Image) -> Unit) = synchronized(lock) { picture?.let(draw) }

    fun resize(width: Int, height: Int) {
        size = width to height
        (mpv as? Mpv)?.resize(width, height)
    }

    /** The file is open: what belongs to it can be added and chosen. */
    private fun loaded() {
        val player = mpv ?: return
        val episode = now ?: return
        val asked = request ?: return
        asked.externalAudioTracks.forEach { player.command("audio-add", it.url, "auto", it.title.orEmpty(), it.language.orEmpty()) }
        val found = tracksOf(player)
        episode.audio(found)?.let { player["aid"] = "${it.id}" }
        val pick = episode.subtitle(asked, found)
        show(pick)
        scope.launch {
            if (now !== episode) return@launch
            tracks = tracksOf(player)
            subtitle = pick
            added = pick as? SubtitlePick.Added
            if (stream?.extractor?.server?.offline != true && skips.isEmpty()) findSkips(episode)
        }
    }

    private fun findSkips(episode: WatchedEpisode) {
        val from = stream ?: return
        scope.launch(Dispatchers.IO) {
            val length = mpv?.get("duration")?.toDoubleOrNull() ?: 0.0
            val found = try {
                episode.skips(from, (length * 1000).toLong())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("skip times: ${e::class.simpleName}")
                emptyList()
            }
            scope.launch { if (now === episode) skips = found }
        }
    }

    private fun tracksOf(player: VideoPlayer): List<PlayerTrack> = Json.parseToJsonElement(player["track-list"] ?: "[]").jsonArray.mapNotNull { one ->
        val it = one as JsonObject
        fun word(name: String) = it[name]?.jsonPrimitive?.contentOrNull
        fun on(name: String) = it[name]?.jsonPrimitive?.booleanOrNull == true
        PlayerTrack(
            id = it["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
            type = when (word("type")) { "audio" -> TrackType.AUDIO; "sub" -> TrackType.SUBTITLE; else -> TrackType.VIDEO },
            name = word("title"), language = word("lang"), codec = word("codec"), selected = on("selected"), external = on("external"),
            externalFilename = word("external-filename"), default = on("default"), forced = on("forced"),
        )
    }

    /** A file of the source's is only fetched once it is wanted, with what the source wants to hear. */
    private fun show(pick: SubtitlePick) {
        val player = mpv ?: return
        when (pick) {
            SubtitlePick.Off -> player["sid"] = "no"
            is SubtitlePick.InVideo -> player["sid"] = "${pick.id}"
            is SubtitlePick.Added -> {
                val there = tracksOf(player).find { it.type == TrackType.SUBTITLE && it.externalFilename == pick.path }
                if (there != null) player["sid"] = "${there.id}" else player.command("sub-add", pick.path, "select", pick.title, pick.language)
            }
            is SubtitlePick.OfSource -> {
                val file = request?.externalSubtitles?.getOrNull(pick.index) ?: return
                val there = tracksOf(player).find { it.type == TrackType.SUBTITLE && it.externalFilename == file.url }
                if (there != null) { player["sid"] = "${there.id}"; return }
                MpvNetworkOptions.extractUserAgent(file.headers)?.let { player["user-agent"] = it }
                MpvNetworkOptions.extractReferrer(file.headers)?.let { player["referrer"] = it }
                MpvNetworkOptions.formatHeaderFields(file.headers).takeIf { it.isNotBlank() }?.let { player["http-header-fields"] = it }
                player.command("sub-add", file.url, "select", file.title.orEmpty(), file.language.orEmpty())
            }
        }
    }

    /** Gets [found] and shows it. What is chosen meanwhile counts more. */
    suspend fun add(found: OnlineSubtitle) = add(found.id, found.title, found.provider, found.language) { found.fetch() }

    suspend fun add(file: File) = add(file.path, file.name, text(R.string.tab_local), "") { file.takeIf { it.length() < BIGGEST_SUBTITLE }?.let { SubtitleText.of(it.readText(), it.name) } }

    private suspend fun add(id: String, title: String, provider: String, language: String, load: suspend () -> SubtitleText?) {
        val episode = now ?: return
        val mine = ++wanted
        val pick = withContext(Dispatchers.IO) {
            try {
                load()?.let { text -> episode.addSubtitle(id, title, provider, language, text) { wanted == mine } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("subtitle: ${e::class.simpleName}")
                null
            }
        }
        if (wanted != mine || now !== episode) return
        if (pick == null) return snackString(text(R.string.subtitle_failed))
        // The same place can hold another file now.
        withContext(Dispatchers.IO) { mpv?.let { player -> tracksOf(player).filter { it.externalFilename == pick.path }.forEach { player.command("sub-remove", "${it.id}") } } }
        added = pick
        chooseSubtitle(pick)
    }

    @Volatile private var wanted = 0

    fun delaySubtitles(by: Long?) = delay(PlayerSyncSession.subtitle, PrefName.SubtitleDelayMs, if (by == null) 0 else subtitleDelay + by)
    fun delayAudio(by: Long?) = delay(PlayerSyncSession.audio, PrefName.AudioDelayMs, if (by == null) 0 else audioDelay + by)

    private fun readDelays() {
        subtitleDelay = PlayerSyncSession.subtitle.effective(PrefManager.getVal<Int>(PrefName.SubtitleDelayMs).toLong())
        audioDelay = PlayerSyncSession.audio.effective(PrefManager.getVal<Int>(PrefName.AudioDelayMs).toLong())
    }

    private fun delay(what: SyncDelayOverride, setting: PrefName, to: Long) {
        what.set(to, PrefManager.getVal<Int>(setting).toLong())
        readDelays()
        scope.launch(Dispatchers.IO) { wearSettings() }
    }

    fun chooseSubtitle(pick: SubtitlePick) {
        wanted++
        subtitle = pick
        val asked = request ?: return
        now?.keepSubtitle(pick, asked, tracks)
        scope.launch(Dispatchers.IO) { show(pick) }
    }

    fun chooseAudio(track: PlayerTrack) {
        now?.keepAudio(track)
        mpv?.set("aid", "${track.id}")
        tracks = tracks.map { if (it.type == TrackType.AUDIO) it.copy(selected = it.id == track.id) else it }
    }

    private fun changed(name: String, value: Any?) {
        if (phase != Phase.Playing) return
        when (name) {
            "time-pos" -> ((value as? Double ?: return) * 1000).toLong().let { time ->
                began = true
                waits = false
                if (kotlin.math.abs(time - position) < STEP_MS) return
                position = time
                moved()
            }
            "duration" -> duration = ((value as? Double ?: return) * 1000).toLong()
            "demuxer-cache-time" -> buffered = ((value as? Double ?: 0.0) * 1000).toLong()
            "volume" -> (value as? Double)?.let { volume = it.toFloat() }
            "video-params/h" -> quality = (value as? Double)?.toInt() ?: 0
            "pause" -> { paused = value == true; if (paused) { keep(); maybeTellBegun() } }
            "mute" -> muted = value == true
            "video-params/aspect" -> (value as? Double)?.takeIf { it > 0 }?.let { shape = it }
            // mpv says "no" as soon as it is asked, long before the first picture of a slow source.
            "paused-for-cache" -> waits = value == true || !began
            "eof-reached" -> if (value == true) ended()
            "seeking" -> {
                stuck?.cancel()
                val asked = request
                if (value == true && torrent != null && asked != null) stuck = scope.launch { delay(STUCK_MS); withContext(Dispatchers.IO) { TorrentSeekSignal.uncachedSeek(asked.uri) } }
            }
        }
    }

    private fun moved() {
        if (kotlin.math.abs(position - keptAt) >= KEEP_EVERY_MS) keep()
        val inside = part
        if (inside != null && inside !in skipped && WatchedEpisode.skips(inside)) skip(inside)
        upNext = nextUp.stateAt(
            key,
            UpNextMoment(
                position, duration, skips.filter { it.type == "ed" }.map { it.from },
                hasNext = PrefManager.getVal(PrefName.UpNextButton) && neighbour(1) != null, autoplays = WatchedEpisode.goesOn,
                overlaysBlocked = small, sleepsBeforeNext = sleep.stopsWithin(duration - position, System.currentTimeMillis()),
            ),
        )
        if (duration > 0 && !seen && position.toFloat() / duration > WatchedEpisode.enough) saw()
    }

    /** This episode ends without the next one. */
    fun stayHere() {
        nextUp.stop(key)
        upNext = UpNextState.Hidden
    }

    fun hurry(on: Boolean) {
        if (on == hurries || on && phase != Phase.Playing) return
        hurries = on
        mpv?.set("speed", "${if (on) maxOf(holdSpeed(), speed) else speed}")
    }

    fun skip(part: Skip) {
        skipped = skipped + part
        seekTo(part.to)
    }

    /** Enough of it was watched: the lists hear of it once, and the next one gets ready. */
    private fun saw() {
        seen = true
        val episode = now ?: return
        if (stream?.extractor?.server?.offline == true) return
        if (!asksToTrack) tellLists(episode)
        neighbour(1)?.let { titles.episode(it.key) }?.let { next ->
            scope.launch(Dispatchers.IO) { runCatching { streams.loadAhead(next) }.onFailure { if (it is CancellationException) throw it } }
        }
    }

    private fun tellLists(episode: WatchedEpisode) {
        if (!episode.syncs(ended = true)) return
        seenJob = scope.launch {
            try {
                withContext(Dispatchers.IO) { episode.seen(tell = ::snackString) }
                onSeen()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("progress: ${e::class.simpleName}")
            }
        }
    }

    /** Adds episode 1 at progress 0 when the user pauses or leaves before finishing, if ChapterZeroPlayer allows it. */
    private fun maybeTellBegun() {
        val episode = now ?: return
        if (!began || seen || begunSent || asksToTrack || stream?.extractor?.server?.offline == true) return
        if (!episode.countsFromZero() || !episode.syncs(ended = false)) return
        begunSent = true
        seenJob = scope.launch {
            try {
                withContext(Dispatchers.IO) { episode.seen(begun = true, tell = ::snackString) }
                onSeen()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("progress: ${e::class.simpleName}")
            }
        }
    }

    fun answerTracking(yes: Boolean) {
        val episode = now ?: return
        episode.answerTracking(yes)
        asksToTrack = false
        if (yes && seen) tellLists(episode)
    }

    private fun ended() {
        // The very start of a file also says so for a moment.
        if (duration <= 0 || position < duration - 5_000) return
        if (!seen) saw()
        keep()
        paused = true
        if (sleep.onEpisodeEnded()) { sleeps = sleep.mode; return snackString(text(R.string.sleep_timer_stopped)) }
        if (WatchedEpisode.goesOn && !nextUp.isStopped(key)) next()
    }

    fun next() = neighbour(1)?.let { open(it.key) } ?: snackString(text(R.string.no_next_episode))
    fun previous() { neighbour(-1)?.let { open(it.key) } }

    /** Remembers the place. */
    private fun keep() {
        if (phase != Phase.Playing || position <= 0) return
        keptAt = position
        now?.keepPlace(position, duration)
    }

    private fun letGoOfTorrent(last: Boolean) {
        val old = torrent ?: return
        torrent = null
        old.close(last) { players > 0 }
    }

    private fun forgetVideo() {
        letGoOfTorrent(last = false)
        letGoOfAim()
        stuck?.cancel()
        position = 0; duration = 0; buffered = 0; keptAt = 0
        waits = true; began = false; paused = false; seen = false; begunSent = false; hurries = false; upNext = UpNextState.Hidden
        tracks = emptyList(); files = emptyList(); added = null; quality = 0; skips = emptyList(); skipped = emptySet(); subtitle = SubtitlePick.Off
        synchronized(lock) { picture?.close(); picture = null }
        drawn++
    }

    /** One of [SleepTimer.CHOICES_MINUTES]. */
    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        when {
            minutes == 0 -> { sleep.cancel(); snackString(text(R.string.sleep_timer_cancelled)) }
            minutes < 0 -> { sleep.setEndOfEpisode(); snackString(text(R.string.sleep_timer_set_episode)) }
            else -> {
                sleep.setMinutes(minutes, System.currentTimeMillis())
                snackString(text(R.string.sleep_timer_set_minutes, minutes))
                sleepJob = scope.launch {
                    // By the clock, as a computer that slept meanwhile doesn't count on.
                    while (!sleep.onDeadline(System.currentTimeMillis())) delay(1_000)
                    sleeps = sleep.mode
                    pause(true)
                    snackString(text(R.string.sleep_timer_paused))
                }
            }
        }
        sleeps = sleep.mode
    }

    val sleepChoice get() = sleep.checkedChoice()
    val sleepMinutes get() = sleep.remainingMinutes(System.currentTimeMillis())

    /** The picture as it is now, in its own size, among the person's pictures. */
    fun screenshot(folder: File = File(System.getProperty("user.home"), "Pictures/Editotsu")) {
        val player = mpv ?: return
        if (phase != Phase.Playing) return snackString(text(R.string.screenshot_not_ready))
        val file = File(folder, ScreenshotName.episode(media.userPreferredName, episode?.number, position))
        scope.launch(Dispatchers.IO) {
            folder.mkdirs()
            val done = player.command("screenshot-to-file", file.path, "subtitles") && file.length() > 0
            snackString(text(if (done) R.string.screenshot_saved else R.string.screenshot_failed))
        }
    }

    /** Only a small window in the corner, over all others. */
    var small by mutableStateOf(false)

    fun togglePause() {
        if (phase != Phase.Playing) return
        // Pressed at the end, it starts over.
        if (paused && duration > 0 && position >= duration - 500) seekTo(0)
        pause(!paused)
    }

    fun pausePlayback(on: Boolean) {
        if (phase != Phase.Playing) return
        if (!on && duration > 0 && position >= duration - 500) seekTo(0)
        pause(on)
    }

    private fun pause(on: Boolean) { mpv?.set("pause", if (on) "yes" else "no") }

    /** In milliseconds. [exact] is off while the handle is dragged, as it then keeps up. */
    fun seekTo(to: Long, exact: Boolean = true) {
        if (phase != Phase.Playing) return
        val place = to.coerceIn(0, maxOf(0, duration - 100))
        position = place
        letGoOfAim()
        if (exact) ani.dantotsu.desktop.windowSystem.mediaSeeked(place)
        val shared = torrent
        if (shared != null && exact) return jump(shared, place)
        mpv?.command("seek", "${place / 1000.0}", if (exact) "absolute+exact" else "absolute+keyframes")
    }

    private fun jump(shared: TorrentPlay, place: Long) {
        scope.launch(Dispatchers.IO) { mpv?.let { shared.jumps(place, it); it.command("seek", "${place / 1000.0}", "absolute+exact") } }
    }

    fun seekBy(seconds: Int) = seekTo(position + seconds * 1000L)

    /** For a wheel, whose notches come one by one: only the controls show them at once, the video goes there when no more come. */
    fun aimBy(ms: Long) {
        if (phase != Phase.Playing) return
        aim = (placeShown + ms).coerceIn(0, maxOf(0, duration - 100))
        following?.cancel()
        following = scope.launch { delay(AIM_MS); aim?.let { seekTo(it) } }
    }

    private fun letGoOfAim() {
        following?.cancel()
        following = null
        aim = null
    }

    /** How loud it may get, in percent: more than all where the settings allow that. */
    val loudest: Float get() = 100f + PrefManager.getVal<Int>(PrefName.VolumeBoostCap)

    fun setLoudness(to: Float) {
        volume = to.coerceIn(0f, loudest)
        if (muted) mpv?.set("mute", "no")
        mpv?.set("volume", "$volume")
        PrefManager.setCustomVal(VOLUME, volume)
    }

    /** Lines at the lower edge move up by [part] of the picture's height. What a subtitle file places itself stays where it is. */
    fun liftSubtitles(part: Float) { mpv?.set("sub-pos", "${(100 - part * 100).toInt().coerceIn(50, 100)}") }

    fun toggleMute() { mpv?.set("mute", if (muted) "no" else "yes") }

    fun changeSpeed(to: Float) {
        speed = to
        now?.keepSpeed(to)
        mpv?.set("speed", "$to")
    }

    /** The next slower or faster one. */
    fun changeSpeed(step: Int) { speeds.getOrNull(speeds.indexOf(speed) + step)?.let(::changeSpeed) }

    /** Keeps the place and lets go of everything. */
    fun close() {
        if (closed) return
        maybeTellBegun()
        keep()
        closed = true
        outside = null
        players--
        letGoOfTorrent(last = true)
        job?.cancel()
        sleepJob?.cancel()
        online.forget()
        PlayerSyncSession.reset()
        ActiveVideoPipeline.detach(this)
        val old = synchronized(lock) { picture?.close(); picture = null; mpv.also { mpv = null } } ?: return
        old["pause"] = "yes"
        LeavingPlayers.close(old)
    }
}

/**
 * Players that are on their way out. The app's end waits for them, after its window is gone: on Windows a process that ends while mpv is
 * being taken down stays there for good.
 */
private object LeavingPlayers {
    private const val LONGEST_MS = 3_000L
    private val threads = ConcurrentHashMap.newKeySet<Thread>()

    init {
        Runtime.getRuntime().addShutdownHook(Thread {
            val until = System.nanoTime() + LONGEST_MS * 1_000_000
            // At least one: join(0) would wait without an end.
            threads.forEach { it.join(((until - System.nanoTime()) / 1_000_000).coerceAtLeast(1)) }
        })
    }

    /** mpv waits for its threads, and the one that calls this has a page to draw. */
    fun close(player: VideoPlayer) {
        val leaving = thread(name = "mpv closes", isDaemon = true, start = false) {
            try { player.close() } finally { threads -= Thread.currentThread() }
        }
        threads += leaving
        leaving.start()
    }
}
