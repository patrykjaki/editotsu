package ani.dantotsu.desktop

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** How many [Sheet]s lie over the page, and the one a part of them is in. */
var openSheets by mutableIntStateOf(0)
class OpenSheet(val level: Int, val motion: SheetMotion)
val LocalSheet = compositionLocalOf<OpenSheet?> { null }

private const val STILL_MS = 80L

/**
 * On a Mac the system's own switch, on Windows one like its own, elsewhere Material's. The system's part can't fade, slide or scroll with a page, so while
 * something moves a drawn one of the same size takes its place.
 */
@Composable
fun Toggle(on: Boolean, set: (Boolean) -> Unit) {
    if (LocalFluent.current) return FluentToggle(on, set)
    // As wide and high as it is drawn, so that it ends where the other controls end.
    if (!LocalMac.current) return Box(Modifier.size(42.dp, 26.dp), Alignment.Center) { Switch(on, set, Modifier.requiredSize(52.dp, 32.dp).scale(0.8f)) }
    val chrome = LocalChrome.current ?: return DrawnToggle(on, set)
    // The system's has one size, also in a small window.
    CompositionLocalProvider(LocalDensity provides (LocalWindowDensity.current ?: LocalDensity.current)) { SystemToggle(chrome, on, set) }
}

@Composable
private fun SystemToggle(chrome: MacChrome, on: Boolean, set: (Boolean) -> Unit) {
    val owner = remember { Any() }
    val latest by rememberUpdatedState(set)
    val density = LocalDensity.current.density
    val around = listOfNotNull(LocalPage.current?.transition, LocalPart.current?.transition)
    val sheet = LocalSheet.current
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var moved by remember { mutableIntStateOf(0) }
    var real by remember { mutableStateOf(false) }
    val rests = around.all { it.currentState == EnterExitState.Visible && it.targetState == EnterExitState.Visible } &&
        openSheets == (sheet?.level ?: 0) && (sheet == null || !sheet.motion.shown.isRunning && sheet.motion.shown.value == 1f)
    LaunchedEffect(rests, moved) {
        if (real) {
            real = false
            // The drawn one first, so that there is no moment without any: on screen only once the next frame is through.
            repeat(2) { withFrameNanos {} }
        }
        // Also what an earlier turn, stopped halfway, left there.
        chrome.takeToggle(owner)
        if (!rests) return@LaunchedEffect
        delay(STILL_MS)
        val at = place?.takeIf { it.isAttached } ?: return@LaunchedEffect
        // One that is cut off by the edge of a list stays drawn.
        if (at.boundsInWindow().height < at.size.height || at.positionInWindow().y < 60 * density) return@LaunchedEffect
        val from = at.positionInWindow() / density
        chrome.toggle(owner, from.x + at.size.width / density / 2, from.y + at.size.height / density / 2, on) { latest(it) }
        real = true
    }
    LaunchedEffect(on) { if (real) chrome.turnToggle(owner, on) }
    DisposableEffect(Unit) { onDispose { chrome.takeToggle(owner) } }
    Box(Modifier.onGloballyPositioned { place = it; moved++ }.graphicsLayer { alpha = if (real) 0f else 1f }) { DrawnToggle(on, set) }
}

/** The size and shape of macOS's switch, on in the theme's colour. */
@Composable
private fun DrawnToggle(on: Boolean, set: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val held by mouse.collectIsPressedAsState()
    val place by animateFloatAsState(if (on) 1f else 0f, if (LocalCalm.current) fading() else moving())
    val back by animateColorAsState(if (on) colors.primary else colors.onSurface.copy(alpha = 0.18f), fading())
    // Wider while held, towards the side it will go to.
    val width by animateDpAsState(if (held) 36.dp else 32.dp, fading())
    Box(
        Modifier.size(54.dp, 24.dp).clip(CAPSULE).background(back).toggleable(on, mouse, indication = null, role = Role.Switch, onValueChange = set).padding(2.dp),
    ) {
        Box(Modifier.offset { IntOffset(((50.dp - width).toPx() * place).roundToInt(), 0) }.size(width, 20.dp).shadow(1.5.dp, CAPSULE).background(Color.White, CAPSULE))
    }
}
