package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput

/** Whether one goes about with the keys. A click gives a cover the focus too, but only the keys need to see where it is. */
var goesByKeys by mutableStateOf(false)

private val ways = setOf(Key.Tab, Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)

/** For the whole window: the last thing used, keys or mouse, decides. */
fun Modifier.noticesKeys(): Modifier = onPreviewKeyEvent {
    if (it.type == KeyEventType.KeyDown && it.key in ways) goesByKeys = true
    false
}.pointerInput(Unit) {
    awaitPointerEventScope {
        var last: Offset? = null
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val at = event.changes.firstOrNull()?.position
            // A page that moves under a resting mouse sends moves as well.
            if (event.type == PointerEventType.Press || event.type == PointerEventType.Move && last != null && at != last) goesByKeys = false
            last = at
        }
    }
}
