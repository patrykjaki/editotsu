package ani.dantotsu.torrent

import android.content.Context
import android.os.Build
import ani.dantotsu.R
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog

/**
 * Torrents are off until the user agrees, since peers can see their IP address. Asks here, where
 * a torrent was picked, and runs [onReady] once they are on.
 */
fun TorrentSwitch.ask(context: Context, onDeclined: () -> Unit = {}, onReady: () -> Unit) {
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
