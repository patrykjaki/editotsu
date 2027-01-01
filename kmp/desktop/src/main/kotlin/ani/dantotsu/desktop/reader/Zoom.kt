package ani.dantotsu.desktop.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer

private const val MOST = 5f

/** How much larger the pages are drawn, and which part of them is in the window. */
class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    private var moved by mutableStateOf(Offset.Zero)
    var room = Size.Zero
    var mouse = Offset.Unspecified

    val isOn get() = scale > 1.01f

    /** What is under [at] stays there. */
    fun by(factor: Float, at: Offset = if (mouse.isValid()) mouse else Offset(room.width / 2, room.height / 2)) {
        val new = (scale * factor).coerceIn(1f, MOST)
        moved = bounded(at - (at - moved) * (new / scale), new)
        scale = new
    }

    /** Moves the larger picture, and returns what it couldn't move, as its edge was there. */
    fun move(by: Offset): Offset {
        val before = moved
        moved = bounded(moved + by, scale)
        return by - (moved - before)
    }

    fun reset() {
        scale = 1f
        moved = Offset.Zero
    }

    private fun bounded(at: Offset, scale: Float) = Offset(at.x.coerceIn(room.width * (1 - scale), 0f), at.y.coerceIn(room.height * (1 - scale), 0f))

    private fun Offset.isValid() = this != Offset.Unspecified

    fun Modifier.zoomed() = graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationX = moved.x
        translationY = moved.y
        transformOrigin = TransformOrigin(0f, 0f)
    }
}
