package ani.dantotsu.desktop

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

@Composable
internal fun Modifier.holdForPages(enabled: Boolean): Modifier {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val chrome = LocalChrome.current
    if (enabled && hovered && chrome != null) DisposableEffect(chrome) {
        chrome.holdSwipe(true)
        onDispose { chrome.holdSwipe(false) }
    }
    return hoverable(mouse)
}

/** A horizontal gesture on a section selector moves once, even if the trackpad keeps coasting. */
@Composable
internal fun Modifier.pageSelector(index: Int, count: Int, choose: (Int) -> Unit): Modifier {
    val change by rememberUpdatedState { forward: Boolean ->
        val next = index + if (forward) 1 else -1
        if (next in 0 until count) choose(next)
    }
    return holdForPages(index > 0).pointerInput(Unit) {
        var drag = 0f
        detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
            if (abs(drag) >= 32.dp.toPx()) change(drag < 0)
        }) { _, delta -> drag += delta }
    }.pointerInput(Unit) {
        awaitPointerEventScope {
            var last = 0L
            var moved = false
            var distance = 0f
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val point = event.changes.first()
                val by = point.scrollDelta
                if (point.isConsumed || abs(by.x) <= abs(by.y)) continue
                if (point.uptimeMillis - last > 180) { distance = 0f; moved = false }
                last = point.uptimeMillis
                distance += by.x
                if (!moved && abs(distance) >= 1f) {
                    moved = true
                    change(distance > 0)
                }
                point.consume()
            }
        }
    }
}
