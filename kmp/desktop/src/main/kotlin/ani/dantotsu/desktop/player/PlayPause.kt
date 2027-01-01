package ani.dantotsu.desktop.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import ani.dantotsu.desktop.LocalCalm
import kotlin.math.sin

// Both ends of the phone's anim_play_to_pause.xml. They have the same commands, so each number moves to its counterpart.
private const val PLAY = "M 8 6.82 C 8 6.82 8 6.82 8 6.82 L 8 6.82 C 8 8.518 8 10.216 8 11.915 L 10.285 11.928 L 18.145 11.975 C 18.137 11.659 17.982 11.345 17.68 11.15 C 14.967 9.427 12.253 7.703 9.54 5.98 C 8.87 5.55 8 6.03 8 6.82 M 8 11.915 C 8 13.67 8 15.425 8 17.18 C 8 17.97 8.87 18.45 9.54 18.02 L 17.68 12.84 C 17.998 12.64 18.152 12.307 18.145 11.975 C 17.057 11.969 15.969 11.962 14.881 11.956 L 13.283 11.946 L 11.618 11.936 L 8 11.915"
private const val PAUSE = "M 7 6 C 5.9 6 5 6.9 5 8 L 5 8 C 5 9.1 5.9 10 7 10 L 12 10 L 17 10 C 18.1 10 19 9.1 19 8 C 19 6.9 18.1 6 17 6 C 13.667 6 10.333 6 7 6 M 7 14 C 5.9 14 5 14.9 5 16 C 5 17.1 5.9 18 7 18 L 17 18 C 18.1 18 19 17.1 19 16 C 19 14.9 18.1 14 17 14 L 17 14 L 12 14 L 7 14"
private val ends by lazy { PLAY.split(" ") zip PAUSE.split(" ") }

/** From 0, a triangle, to 1, two bars that lie until they are turned. */
internal fun playToPause(at: Float) = PathParser().parsePathString(ends.joinToString(" ") { (from, to) ->
    from.toFloatOrNull()?.let { "${it + (to.toFloat() - it) * at}" } ?: from
}).toPath()

/** The triangle melts into two bars while it turns and swells, as on the phone. */
@Composable
internal fun PlayPause(plays: Boolean, name: String, modifier: Modifier, color: Color = Color.White) {
    val at by animateFloatAsState(if (plays) 1f else 0f, if (LocalCalm.current) snap() else tween(300, easing = FastOutSlowInEasing))
    Canvas(modifier.semantics { contentDescription = name }) {
        withTransform({
            scale(size.width / 24f, size.height / 24f, Offset.Zero)
            rotate(90f * at, Offset(12f, 12f))
            val swell = 1f + 0.2f * sin(Math.PI * at).toFloat()
            scale(swell, swell, Offset(12f, 12f))
        }) { drawPath(playToPause(at), color) }
    }
}
