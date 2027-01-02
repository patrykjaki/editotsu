package ani.dantotsu.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.LocalPlatformContext

private class GlassPlace { var at: LayoutCoordinates? = null }

/**
 * Apple's own Liquid Glass below what is drawn here: the page gets a hole, and the system draws its glass behind it (GlassBelow in
 * MacChrome.swift). Only for what stays in its place, as the system is a picture late for what scrolls. [otherwise] is what it looks like
 * where there is none, and while the page comes or goes.
 */
@Composable
fun Modifier.systemGlass(corner: Dp, otherwise: Modifier): Modifier {
    val chrome = LocalChrome.current ?: return then(otherwise)
    val page = LocalPage.current?.transition
    val rests = page == null || page.currentState == page.targetState
    val seen by animateFloatAsState(if (rests) 1f else 0f, tween(if (rests) 180 else 90))
    val spot = remember { GlassPlace() }
    val window = (LocalWindowDensity.current ?: LocalDensity.current).density
    val round = with(LocalDensity.current) { corner.toPx() }
    fun tell() {
        val at = spot.at?.takeIf { it.isAttached } ?: return
        val from = at.positionInWindow()
        chrome.glass(spot, listOf(from.x, from.y, at.size.width.toFloat(), at.size.height.toFloat(), round).map { it / window })
    }
    // A page that arrives is still scaled when its parts are placed.
    LaunchedEffect(rests, window, round) { tell() }
    DisposableEffect(chrome) { onDispose { chrome.glass(spot, null) } }
    return onGloballyPositioned { spot.at = it; tell() }.then(otherwise)
        .drawBehind { drawRoundRect(Color.Black.copy(alpha = seen), cornerRadius = CornerRadius(round), blendMode = BlendMode.DstOut) }
}

/** What the glass shows: the colours of the page's picture, a little stronger than on the page. */
@Composable
fun GlassGround(address: String?) {
    val chrome = LocalChrome.current ?: return
    val context = LocalPlatformContext.current
    val page = MaterialTheme.colorScheme.surface
    val picture = address?.let { picture(it, 64, 64) }
    LaunchedEffect(chrome, address, page) { chrome.glassGround(glassGround(picture, context, page)) }
}
