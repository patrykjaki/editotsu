package ani.dantotsu.desktop

import androidx.compose.ui.input.key.*
import ani.dantotsu.desktop.player.key as playerKey
import ani.dantotsu.desktop.reader.key as readerKey

/** The same shortcuts in the Compose window and the GTK host. */
fun AppState.pageKey(event: KeyEvent): Boolean {
    if (viewingStories?.handleKey(event, this) == true) return true
    if (event.type == KeyEventType.KeyDown && !event.isAltPressed && !event.isShiftPressed) {
        val command = event.isCtrlPressed || event.isMetaPressed
        val page = opened.lastOrNull()
        val refreshable = page is Opened.Title || page is Opened.Watch ||
            (page == null && tab != Tab.SEARCH && tab != Tab.ALERTS)
        if (refreshable && !alone && openSheets == 0 && (event.key == Key.F5 || command && event.key == Key.R)) {
            refresh()
            return true
        }
        if (command && event.key == Key.Z && bulk.undo()) return true
    }
    return watching?.playerKey(event, this) == true || reading?.readerKey(event, this) == true || novel?.readerKey(event, this) == true || songPlayer.key(event)
}
