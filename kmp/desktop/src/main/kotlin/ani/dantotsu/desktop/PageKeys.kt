package ani.dantotsu.desktop

import androidx.compose.ui.input.key.KeyEvent
import ani.dantotsu.desktop.player.key as playerKey
import ani.dantotsu.desktop.reader.key as readerKey

/** True when the player or a reader took the key for itself. */
fun AppState.pageKey(event: KeyEvent) = watching?.playerKey(event, this) == true || reading?.readerKey(event, this) == true || novel?.readerKey(event, this) == true
