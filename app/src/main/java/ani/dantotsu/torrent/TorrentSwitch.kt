package ani.dantotsu.torrent

import android.content.Context
import android.os.Build
import ani.dantotsu.R
import ani.dantotsu.addons.torrent.TorrentServerService
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Turning torrents on, from settings or at the moment a torrent release is picked. */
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

    /**
     * Torrents are off until the user agrees, since peers can see their IP address. Asks here, where
     * a torrent was picked, and runs [onReady] once they are on.
     */
    fun ask(context: Context, onDeclined: () -> Unit = {}, onReady: () -> Unit) {
        if (Build.VERSION.SDK_INT < TorrentWatchEntry.MIN_SDK) {
            toast(R.string.torrent_needs_newer_android)
            onDeclined()
            return
        }
        var accepted = false
        context.customAlertDialog().apply {
            setTitle(R.string.torrent_turn_on_title)
            setMessage(R.string.torrent_turn_on_message)
            setPosButton(R.string.torrent_turn_on) {
                accepted = true
                set(true)
                onReady()
            }
            setNegButton(R.string.cancel)
            onDismiss { if (!accepted) onDeclined() }
            show()
        }
    }
}
