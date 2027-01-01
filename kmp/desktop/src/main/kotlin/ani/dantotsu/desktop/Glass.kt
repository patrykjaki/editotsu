package ani.dantotsu.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.jetbrains.skia.Rect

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
    shape: RoundedCornerShape = controlShape,
    tint: Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.35f),
): Modifier {
    // Only Apple's systems have glass. Elsewhere the same things are solid, with a thin edge.
    if (!LocalMac.current) {
        val colors = MaterialTheme.colorScheme
        return clip(shape).background(tint.compositeOver(colors.surfaceContainerHigh)).border(1.dp, colors.outlineVariant, shape)
    }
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
    if (LocalFluent.current) return FluentButton(onClick, modifier, main, content)
    if (!LocalMac.current) return AdwButton(onClick, modifier, main, content)
    val mouse = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val press = pressed(mouse)
    // Glass takes too much from the picture behind it for the one button that matters most.
    val ground = if (main) Modifier.background(colors.primary, controlShape) else Modifier.glass(LocalPictures.current, tint = colors.surfaceContainerHigh.copy(alpha = 0.35f))
    CompositionLocalProvider(LocalContentColor provides if (main) colors.onPrimary else colors.onSurface) {
        Row(
            modifier.lifts(mouse, press, SWELLS).then(ground).lightsUp(press).clickable(mouse, indication = null, role = Role.Button, onClick = onClick)
                .height(40.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The window's own top bar on a Mac. Null where the app draws everything itself. */
val LocalChrome = staticCompositionLocalOf<MacChrome?> { null }

/**
 * A choice between a few views of a page. On a Mac it is the system's own control in the window's top bar, where Apple's
 * guidelines want it; elsewhere it is ours, on the page.
 */
@Composable
fun Choice(options: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (LocalFluent.current) return FluentChoice(options, chosen, choose, modifier)
    if (!LocalMac.current) return AdwChoice(options, chosen, choose, modifier)
    val chrome = LocalChrome.current ?: return GlassPicker(options, chosen, choose, modifier)
    val owner = remember { Any() }
    val latest by rememberUpdatedState(choose)
    // Goes with the first step of the page's way out, not when it is gone, and is back when the page turns around.
    val leaves = LocalPage.current?.transition?.targetState == EnterExitState.PostExit
    LaunchedEffect(options, chosen, leaves) { if (leaves) chrome.endChoice(owner) else chrome.choice(owner, options, chosen) { latest(it) } }
    DisposableEffect(Unit) { onDispose { chrome.endChoice(owner) } }
}

private val ADW_CONTROL = RoundedCornerShape(9.dp)
private val ADW_SEGMENT = RoundedCornerShape(6.dp)

/** Libadwaita-style button: solid accent for [main] (`suggested-action`), tonal surface otherwise, no glass. */
@Composable
private fun AdwButton(onClick: () -> Unit, modifier: Modifier, main: Boolean, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val bg = if (main) colors.primary else colors.surfaceContainerHigh
    val fg = if (main) colors.onPrimary else colors.onSurface
    CompositionLocalProvider(LocalContentColor provides fg) {
        Row(
            modifier.height(38.dp).clip(ADW_CONTROL).background(bg)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Libadwaita-style toggle group (`AdwToggleGroup`): flat rounded trough with a solid active segment, no glass. */
@Composable
private fun AdwChoice(options: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.clip(ADW_CONTROL).background(colors.onSurface.copy(alpha = 0.07f)).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            val active = index == chosen
            Box(
                Modifier.height(32.dp).clip(ADW_SEGMENT)
                    .background(if (active) colors.surfaceContainerHighest else Color.Transparent)
                    .selectable(active, role = Role.Tab) { choose(index) }
                    .padding(horizontal = 14.dp),
                Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) colors.onSurface else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

/** All choices on one piece of glass. The chosen one's drop slides over, and can be held and dragged there. */
@Composable
private fun GlassPicker(options: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val calm = LocalCalm.current
    val density = LocalDensity.current
    val latest by rememberUpdatedState(choose)
    // How far along the drop is, counted in choices.
    val place = remember { Animatable(chosen.toFloat()) }
    var held by remember { mutableStateOf(false) }
    val swell by animateFloatAsState(if (held && !calm) 1.12f else 1f, wobbling())
    LaunchedEffect(chosen, held) {
        if (!held) place.animateTo(chosen.toFloat(), if (calm) snap() else moving())
    }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.glass(LocalPictures.current).padding(4.dp)) {
        // Every choice is as wide as the others.
        val wide = (maxWidth / options.size).coerceAtMost(112.dp)
        val step = with(density) { wide.toPx() }
        val grab = rememberDraggableState { by ->
            scope.launch { place.snapTo((place.value + by / step).coerceIn(0f, options.lastIndex.toFloat())) }
        }
        Box(Modifier.draggable(grab, Orientation.Horizontal, onDragStarted = { held = true }, onDragStopped = {
            latest(place.value.roundToInt())
            held = false
        })) {
            Box(Modifier.offset { IntOffset((place.value * step).roundToInt(), 0) }.size(wide, 32.dp).graphicsLayer {
                // Fast, it is stretched along its way.
                val stretch = (abs(place.velocity) * 0.02f).coerceAtMost(0.25f)
                scaleX = swell * (1f + stretch)
                scaleY = swell * (1f - stretch / 2)
            }.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), colors.primary.copy(alpha = 0.24f))), CAPSULE)
                .border(0.5.dp, Color.White.copy(alpha = 0.25f), CAPSULE))
            Row(Modifier.selectableGroup()) {
                options.forEachIndexed { index, option ->
                    Box(
                        Modifier.size(wide, 32.dp).clip(CAPSULE)
                            .selectable(index == chosen, remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { choose(index) },
                        Alignment.Center,
                    ) { Text(option, color = colors.onSurface, maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}

/** Lets go of a picture from top to bottom; [strength] pairs a height with how much of it is left there. */
fun Modifier.fadesDown(vararg strength: Pair<Float, Float>): Modifier {
    return graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithCache {
        val mask = fadePaint(size.height, strength.toList())
        onDrawWithContent {
            drawContent()
            drawContext.canvas.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), mask)
        }
    }
}

/**
 * The colours of a picture, spread softly behind the page and strongest at its top. Glass has something to show then. A pale picture would
 * only make the page grey and hard to read, so the colours are strengthened and, in the dark theme, kept dark.
 */
@Composable
fun Glow(address: String?, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    Crossfade(address, modifier.fillMaxSize(), tween(900)) {
        SoftColors(it, Modifier.fillMaxSize(), if (dark) 0.34f else 0.2f, left = 0.35f, saturation = 1.5f, light = if (dark) 0.5f else 1f)
    }
}
