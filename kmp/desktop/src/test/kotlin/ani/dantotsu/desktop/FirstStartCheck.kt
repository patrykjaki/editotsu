package ani.dantotsu.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers

@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
/** The setup stays when somebody presses beside it, and every other sheet still goes. */
internal fun firstStartCheck(state: AppState) {
    var closed = 0
    var other = 0
    fun scene(content: @androidx.compose.runtime.Composable () -> Unit) = ImageComposeScene(1200, 800, Density(1f), coroutineContext = Dispatchers.Unconfined) {
        CompositionLocalProvider(LocalApp provides state) { EditotsuTheme(state.look, mac = true) { content() } }
    }
    var at = 0L
    fun ImageComposeScene.frames(count: Int = 60) = repeat(count) { render(at).close(); at += 16_000_000L; Thread.sleep(2) }
    fun ImageComposeScene.press(x: Float, y: Float) {
        listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release).forEach {
            sendPointerEvent(it, Offset(x, y), timeMillis = at / 1_000_000, button = PointerButton.Primary.takeIf { _ -> it != PointerEventType.Move })
            frames(2)
        }
        frames()
    }

    val step = androidx.compose.runtime.mutableStateOf(SetupStep.STYLE)
    var start = 0f
    scene { start = pageStart.value; FirstStartSheet(state, { closed++ }, step) }.apply {
        frames()
        press(1190f, 790f)
        press(5f, 5f)
        check(closed == 0 && step.value == SetupStep.STYLE) { "a press beside the setup does something" }
        // Down along the right edge of the sheet, until its close button is there.
        val edge = ((start - 16f).coerceAtLeast(16f) + 1184f) / 2 + 330f
        var y = 60f
        while (closed == 0 && y < 790f) { press(edge - 38f, y); y += 12f }
        check(closed == 1) { "its close button doesn't close it" }
        close()
    }
    at = 0
    scene { Sheet(rememberSheet { other++ }, {}) { androidx.compose.material3.Text("Something") } }.apply {
        frames()
        press(1190f, 790f)
        check(other == 1) { "another sheet stays after a press beside it" }
        close()
    }
    println("ok: only its own buttons close the setup")
}
