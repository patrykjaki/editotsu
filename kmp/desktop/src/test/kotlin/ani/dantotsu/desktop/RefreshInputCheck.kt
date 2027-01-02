package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density

@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal fun inputCheck(state: AppState) {
    for (gtk in listOf(true, false)) {
        state.rows[Kind.ANIME] = Load.Done(emptyMap())
        val initial = state.refreshNumber
        val scene = ImageComposeScene(960, 600, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(state.look, mac = false, fluent = !gtk) {
                CompositionLocalProvider(LocalHeaderAbove provides gtk) {
                    RefreshArea(state, Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize()) }
                }
            }
        }
        var time = 0L
        fun frame() {
            Turns.take()
            time += 16_666_667
            scene.render(time).close()
        }
        val point = Offset(560f, 230f)
        repeat(5) { frame() }
        if (gtk) {
            scene.sendPointerEvent(PointerEventType.PanStart, point)
            val pointers = listOf(ComposeScenePointer(PointerId(0L), point, false, PointerType.Mouse))
            repeat(8) {
                scene.sendPointerEvent(PointerEventType.PanMove, pointers, panGestureOffset = Offset(0f, -21f))
                frame()
            }
            scene.sendPointerEvent(PointerEventType.PanEnd, point)
        } else {
            repeat(10) { scene.sendPointerEvent(PointerEventType.Scroll, point, Offset(0f, -0.5f), time / 1_000_000); frame() }
        }
        repeat(30) { frame(); Thread.sleep(10) }
        scene.close()
        check(state.refreshNumber == initial + 1) { "refresh input gtk=$gtk count=${state.refreshNumber - initial}" }
    }
    println("ok: pan and precision wheel each refresh once")
}
