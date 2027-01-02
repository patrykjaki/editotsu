package ani.dantotsu.desktop.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.R
import ani.dantotsu.desktop.text
import ani.dantotsu.media.anime.player.PlaybackRequest
import ani.dantotsu.torrent.DeadTorrentWatch
import ani.dantotsu.torrent.TorrentCacheManager
import ani.dantotsu.torrent.TorrentRelayLink
import ani.dantotsu.torrent.TorrentSeekSignal
import ani.dantotsu.torrent.TorrentServerManager
import ani.dantotsu.currContext
import ani.dantotsu.util.Logger
import ani.dantotsu.util.SizeFormatter
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** A wait this short needs no words. */
private const val SILENT_SECONDS = 2

/** The engine, for the whole app. */
object Torrents {
    val engine: TorrentServerManager by lazy { Injekt.get() }

    /** With the app: an engine that runs already knows others to ask, and what was left over from the last time goes. */
    fun start() {
        runCatching {
            if (engine.isAvailable()) engine.start()
            val kept = TorrentCacheManager.getInstance(checkNotNull(currContext()))
            runBlocking {
                kept.reconcileOnStartup(if (engine.isRunning()) engine.getActiveTorrentHashes() else emptySet())
                kept.cleanTransientFiles()
            }
        }.onFailure { Logger.log("torrents: ${it::class.simpleName}") }
        Runtime.getRuntime().addShutdownHook(Thread {
            // It writes down whom it knows and what it has. The app doesn't hang for that.
            thread(isDaemon = true) { runCatching { if (engine.isRunning()) engine.stop() } }.join(3_000)
        })
    }
}

/** What the engine does for one file that plays: the words while nothing comes, how far it is loaded, and the end when nobody shares it. */
class TorrentPlay(
    private val request: PlaybackRequest, private val link: TorrentRelayLink, scope: CoroutineScope,
    private val now: () -> Now, private val onNobody: () -> Unit,
) {
    class Now(val position: Long, val duration: Long, val waits: Boolean)

    var words by mutableStateOf<String?>(null)
        private set
    var loadedTo by mutableLongStateOf(0L)
        private set
    private val dead = DeadTorrentWatch()
    private val job = scope.launch {
        var waited = 0
        while (isActive) {
            val at = now()
            val started = at.duration > 0
            val life = if (started && !at.waits) null else withContext(Dispatchers.IO) { Torrents.engine.life(link.hash, link.index) }
            waited = if (at.waits && life != null) waited + 1 else 0
            words = life?.takeIf { waited > SILENT_SECONDS }?.let { if (it.bytesPerSecond < 1024) text(R.string.torrent_buffering_connecting) else SizeFormatter.formatSpeed(it.bytesPerSecond) }
            val time = System.nanoTime() / 1_000_000
            val peers = life?.peers ?: 0
            // Nothing known is not the same as nobody.
            if ((started || life != null) && dead.check(time, started || life!!.hasData, peers > 0)) {
                withContext(Dispatchers.IO) { Torrents.engine.endUtpTry(link.hash) }
                onNobody()
                break
            }
            if (!started && life != null && dead.halfway(time, peers > 0)) withContext(Dispatchers.IO) { Torrents.engine.tryUtp(link.hash) }
            if (started) {
                val to = withContext(Dispatchers.IO) { Torrents.engine.contiguousBufferedPositionMs(link.hash, link.index, at.position, at.duration) }
                if (to != null && abs(now().position - at.position) < 5_000) loadedTo = to
            }
            delay(1_000)
        }
    }

    /** mpv can't jump while it waits for a part that isn't there yet, so the engine is told to let go of it. */
    fun jumps(to: Long, player: VideoPlayer) {
        val ranges = runCatching {
            Json.parseToJsonElement(player["demuxer-cache-state"] ?: return).jsonObject["seekable-ranges"]!!.jsonArray
                .map { range -> range.jsonObject.let { it["start"]!!.jsonPrimitive.doubleOrNull!! to it["end"]!!.jsonPrimitive.doubleOrNull!! } }
        }.getOrNull() ?: return
        if (TorrentSeekSignal.needsNewRead(to / 1000.0, ranges)) TorrentSeekSignal.uncachedSeek(request.uri)
    }

    /** What nothing plays anymore leaves the engine after a while: opened again at once, it goes on where it was. */
    fun close(last: Boolean, othersPlay: () -> Boolean = { false }) {
        job.cancel()
        runCatching { request.sourceLease?.close() }
        if (last) LATER.launch { delay(25_000); if (!othersPlay()) Torrents.engine.removeIdleTorrents() }
    }

    private companion object { val LATER = CoroutineScope(Dispatchers.IO) }
}
