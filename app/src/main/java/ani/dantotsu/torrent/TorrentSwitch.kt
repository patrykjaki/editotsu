package ani.dantotsu.torrent

import ani.dantotsu.addons.torrent.TorrentServerService
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Turning torrents on, from settings or at the moment a torrent release is picked ([ask] on a phone). */
object TorrentSwitch {

    fun set(on: Boolean) {
        PrefManager.setVal(PrefName.TorrentEnabled, on)
        if (on != TorrentServerService.isRunning()) {
            if (on) TorrentServerService.start() else TorrentServerService.stop()
        }
    }

    /** One of the torrent settings changed; the engine that is running takes it over. */
    fun settingsChanged() {
        CoroutineScope(Dispatchers.IO).launch { Injekt.get<TorrentServerManager>().settingsChanged() }
    }
}
