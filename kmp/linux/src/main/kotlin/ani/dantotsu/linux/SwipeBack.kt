package ani.dantotsu.linux

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import ani.dantotsu.desktop.AppState

/**
 * Two fingers to the right take the page away, as in libadwaita's own navigation, and two that move apart make covers larger. A
 * row that can still move takes the fingers for itself, all the way until they let go.
 */
@Composable
fun Gestures(state: AppState, content: @Composable () -> Unit) {
    var width by remember { mutableIntStateOf(1) }
    var taken by remember { mutableStateOf(false) }
    val rows = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.x != 0f) taken = true
                return if (taken) available else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val row = taken
                taken = false
                return if (row) available else Velocity.Zero
            }
        }
    }
    val scroll = rememberScrollableState { by ->
        val far = state.swiped * width
        val now = (far + by).coerceIn(0f, width.toFloat())
        state.swipe(now / width, gone = false)
        now - far
    }
    val letGo = remember {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val far = state.swiped
                if (far == 0f) return initialVelocity
                if (initialVelocity > width / 2f || initialVelocity > -width / 4f && far > 0.5f) state.swipe(far, gone = true)
                else animate(far, 0f, initialVelocity / width, spring(1f, 400f)) { at, _ -> state.swipe(at.coerceIn(0f, 1f), gone = false) }
                return 0f
            }
        }
    }
    val pinch = rememberTransformableState { by, _, _ -> if (by != 1f) state.pinch(by) }
    val page = state.opened.isNotEmpty() && !state.alone
    // A page that opens under the fingers ends their way without letting them go, and would stay where they had pulled the last one.
    LaunchedEffect(state.opened.lastOrNull(), page) { state.swipe(0f, gone = false) }
    Box(
        Modifier.fillMaxSize().onSizeChanged { width = it.width.coerceAtLeast(1) }.transformable(pinch, canPan = { false }, enabled = !state.alone || state.reads)
            .scrollable(scroll, Orientation.Horizontal, enabled = page, flingBehavior = letGo).nestedScroll(rows),
    ) { content() }
}
