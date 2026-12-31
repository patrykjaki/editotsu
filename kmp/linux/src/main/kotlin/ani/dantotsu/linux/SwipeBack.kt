package ani.dantotsu.linux

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity

/**
 * [page] follows two fingers to the right and shows [below], and is gone when it was let go of far enough or fast enough. A row
 * that can still move takes the fingers for itself, all the way until they let go.
 */
@Composable
fun SwipeBack(back: () -> Unit, below: @Composable () -> Unit, page: @Composable () -> Unit) {
    var width by remember { mutableIntStateOf(1) }
    var far by remember { mutableFloatStateOf(0f) }
    var taken by remember { mutableStateOf(false) }
    val gone by rememberUpdatedState(back)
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
        val now = (far + by).coerceIn(0f, width.toFloat())
        (now - far).also { far = now }
    }
    val letGo = remember {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                if (far == 0f) return initialVelocity
                val leaves = initialVelocity > width / 2f || initialVelocity > -width / 4f && far > width / 2f
                animate(far, if (leaves) width.toFloat() else 0f, initialVelocity, spring(1f, 400f)) { at, _ -> far = at.coerceIn(0f, width.toFloat()) }
                if (leaves) gone()
                return 0f
            }
        }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { width = it.width }.scrollable(scroll, Orientation.Horizontal, flingBehavior = letGo).nestedScroll(rows)) {
        Box(Modifier.graphicsLayer { translationX = (far - width) * 0.25f; alpha = if (far > 0f) 1f else 0f }) { below() }
        Box(Modifier.graphicsLayer { translationX = far }) { page() }
    }
}
