package ani.dantotsu.addons.torrent

import ani.dantotsu.torrent.TorrentLibrary
import ani.dantotsu.torrent.TorrentServerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** On a phone a service keeps the engine alive behind other apps. A computer does that by itself, so this is only its switch. */
object TorrentServerService {
    val isSupported get() = TorrentLibrary.isThere
    private val manager get() = Injekt.get<TorrentServerManager>()
    private val scope = CoroutineScope(Dispatchers.IO)

    /** Nothing is saved on a computer yet. */
    fun queuedDownloadHashes(): Set<String> = emptySet()
    fun isRunning() = manager.isRunning()
    fun start() { if (isSupported) scope.launch { manager.start() } }
    fun stop() { scope.launch { manager.stop() } }
}
