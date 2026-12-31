package ani.dantotsu.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/** The pictures that glass on a page lies over. */
val LocalPictures = compositionLocalOf { HazeState() }

/** How much glass grows when pressed, for [lifts]. */
const val SWELLS = -0.05f

val CAPSULE = RoundedCornerShape(50)

/**
 * Apple's rules for Liquid Glass: only for what navigates or is pressed, floating over the page. Covers and text never
 * get it.
 */
@Composable
fun Modifier.glass(
    behind: HazeState,
    shape: RoundedCornerShape = CAPSULE,
    tint: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.35f),
): Modifier {
    return clip(shape).hazeGlass(HazeInput.Backdrop(behind), GlassStyle.regular.then { shape(shape); tint(tint) })
}

/** Glass glows from inside while it is pressed. */
private fun Modifier.lightsUp(press: () -> Float) = drawWithContent {
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f * press().coerceIn(0f, 1f)), Color.Transparent), radius = size.width * 0.7f))
    drawContent()
}

/** [main] is the one thing to press on a page: its glass has the theme's colour. */
@Composable
fun GlassButton(onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val press = pressed(mouse)
    val tint = if (main) colors.primary.copy(alpha = 0.28f) else colors.surfaceContainerHigh.copy(alpha = 0.35f)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Row(
            modifier.lifts(mouse, press, SWELLS).glass(LocalPictures.current, tint = tint).lightsUp(press).clickable(mouse, indication = null, role = Role.Button, onClick = onClick)
                .height(40.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** A choice between few things: all of them on one piece of glass, and the chosen one's pill slides over. */
@Composable
fun GlassPicker(options: List<AnnotatedString>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val places = remember(options) { mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    val density = LocalDensity.current
    Box(modifier.glass(LocalPictures.current).padding(4.dp)) {
        places[chosen]?.let { (left, right) ->
            // The edge in front runs ahead and the other one follows, so the drop stretches on its way.
            val before = remember { intArrayOf(chosen) }
            val toRight = chosen >= before[0]
            SideEffect { before[0] = chosen }
            val calm = LocalCalm.current
            fun edge(front: Boolean): AnimationSpec<Dp> = when {
                calm -> snap()
                front -> spring(dampingRatio = 0.75f, stiffness = 700f)
                else -> spring(dampingRatio = 0.7f, stiffness = 230f)
            }
            val from by animateDpAsState(left, edge(front = !toRight))
            val to by animateDpAsState(right, edge(front = toRight))
            Box(Modifier.offset(x = from).width((to - from).coerceAtLeast(24.dp)).height(32.dp).background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), colors.primary.copy(alpha = 0.24f))), CAPSULE,
            ).border(0.5.dp, Color.White.copy(alpha = 0.25f), CAPSULE))
        }
        Row(Modifier.selectableGroup()) {
            options.forEachIndexed { index, option ->
                Box(
                    Modifier.onPlaced { with(density) { val x = it.positionInParent().x; places[index] = x.toDp() to (x + it.size.width).toDp() } }
                        .height(32.dp).clip(CAPSULE).selectable(index == chosen, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { choose(index) }.padding(horizontal = 16.dp),
                    Alignment.Center,
                ) { Text(option, color = colors.onSurface, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

/** Lets go of a picture from top to bottom; [strength] pairs a height with how much of it is left there. */
fun Modifier.fadesDown(vararg strength: Pair<Float, Float>): Modifier {
    val mask = Brush.verticalGradient(*strength.map { (at, left) -> at to Color.Black.copy(alpha = left) }.toTypedArray())
    return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(mask, blendMode = BlendMode.DstIn)
    }
}

/**
 * The colours of a picture, spread softly behind the page and strongest at its top. Glass has something to show then. A pale picture would
 * only make the page grey and hard to read, so the colours are strengthened and, in the dark theme, kept dark.
 */
@Composable
fun Glow(address: String?, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val colors = remember(dark) {
        ColorMatrix().apply {
            setToSaturation(1.5f)
            if (dark) timesAssign(ColorMatrix().apply { setToScale(0.5f, 0.5f, 0.5f, 1f) })
        }
    }
    Crossfade(address, modifier.fillMaxSize().fadesDown(0f to 1f, 1f to 0.35f), tween(900)) {
        // Asked for very small: the colours are all that is left of it anyway.
        AsyncImage(
            picture(it, 64, 64), null, Modifier.fillMaxSize().blur(96.dp).alpha(if (dark) 0.34f else 0.2f),
            contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(colors),
        )
    }
}
