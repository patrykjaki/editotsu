package ani.dantotsu.desktop

import androidx.compose.ui.input.key.*
import ani.dantotsu.desktop.player.key as playerKey
import ani.dantotsu.desktop.reader.key as readerKey

/** True when the player or a reader took the key for itself. */
fun AppState.pageKey(event: KeyEvent) = (event.type == KeyEventType.KeyDown && event.key == Key.Z &&
    (event.isCtrlPressed || event.isMetaPressed) && !event.isShiftPressed && bulk.undo()) || watching?.playerKey(event, this) == true || reading?.readerKey(event, this) == true || novel?.readerKey(event, this) == true
