package ani.dantotsu.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import kotlin.system.exitProcess

/** A row that changes its size keeps what is under the mouse there, and the ring of the keys goes when the mouse is used: a folder to use */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
fun main(vararg args: String) {
    startApp(File(args[0]).apply { mkdirs() })
    var size by mutableStateOf(1f)
    val places = mutableMapOf<Int, Pair<Float, Float>>()
    val scene = ImageComposeScene(1180, 780, Density(1f)) {
        val here = remember { FocusRequester() }
        LaunchedEffect(Unit) { here.requestFocus() }
        Zooms(size) { Box(Modifier.fillMaxSize().noticesKeys().focusRequester(here).focusable()) {
            val width = COVER_WIDTH
            ArrowRow(width / COVER_RATIO) {
                items(40) { index ->
                    Box(Modifier.width(width).height(width / COVER_RATIO).onGloballyPositioned { places[index] = it.positionInRoot().x to it.size.width.toFloat() })
                }
            }
        } }
    }
    var time = 0L
    fun frames(count: Int) = repeat(count) { time += 16_000_000; scene.render(time).close() }
    frames(5)
    val mouse = Offset(760f, 90f)
    scene.sendPointerEvent(PointerEventType.Enter, mouse)
    scene.sendPointerEvent(PointerEventType.Move, mouse)
    frames(5)
    fun under() = places.entries.filter { (_, at) -> mouse.x >= at.first && mouse.x < at.first + at.second }.associate { it.key to (mouse.x - it.value.first) / it.value.second }
    val (index, part) = under().entries.single()
    var worst = 0f
    (List(40) { 1.015f } + List(70) { 1 / 1.015f }).forEach { by ->
        places.clear()
        size *= by
        frames(1)
        val (left, wide) = checkNotNull(places[index]) { "cover $index is gone at size $size" }
        // At the very start of the row there is nothing more to show on the left.
        if ((places[0]?.first ?: -1f) < 0f) worst = maxOf(worst, abs(left + part * wide - mouse.x))
    }
    check(worst <= 2f) { "cover $index moved away from the mouse by $worst" }
    frames(60)

    check(!goesByKeys) { "shows the ring without a key" }
    scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown))
    check(goesByKeys) { "no ring with the keys" }
    scene.sendPointerEvent(PointerEventType.Move, mouse)
    check(goesByKeys) { "a resting mouse takes the ring away" }
    scene.sendPointerEvent(PointerEventType.Move, mouse + Offset(9f, 0f))
    check(!goesByKeys) { "the ring stays while the mouse is used" }
    println("pinch: all right, cover $index stayed within $worst px; the ring is only for the keys")
    exitProcess(0)
}
