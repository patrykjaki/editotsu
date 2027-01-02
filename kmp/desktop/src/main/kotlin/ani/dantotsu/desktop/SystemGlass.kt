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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    if (LocalSolid.current) return then(otherwise)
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

/** Tells the glass where a banner is, so that it shows through there as it would through glass above the page. */
class PictureBelow(private val chrome: MacChrome, private val window: Float) {
    private var box = emptyList<Float>()
    private var drawn = emptyList<Float>()
    private var told = emptyList<Float>()
    private var down = 0f

    /** The banner's place in the window; the picture in it has moved [down] against it. */
    fun place(at: LayoutCoordinates, down: Float) {
        val from = at.positionInWindow()
        box = listOf(from.x, from.y, at.size.width.toFloat(), at.size.height.toFloat())
        this.down = down
        tell()
    }

    /** What part of the banner the whole picture takes, which is more than all of it. */
    fun draw(from: Offset, size: Size) {
        drawn = listOf(from.x, from.y, size.width, size.height)
        tell()
    }

    private fun tell() {
        if (box.isEmpty() || drawn.isEmpty()) return
        val now = (box + drawn.mapIndexed { at, it -> if (at == 1) it + down else it }).map { it / window }
        if (now == told) return
        told = now
        chrome.pictureBelow(this, now)
    }
}

/** Null where the system has no such glass. */
@Composable
fun pictureBelow(address: String?): PictureBelow? {
    val chrome = LocalChrome.current ?: return null
    val window = (LocalWindowDensity.current ?: LocalDensity.current).density
    val context = LocalPlatformContext.current
    val small = address?.let { picture(it, 480, 480) }
    val below = remember(chrome, window) { PictureBelow(chrome, window) }
    LaunchedEffect(below, address) { small?.let { smallPicture(it, context) }?.let { chrome.pictureBelow(below, it) } }
    DisposableEffect(below) { onDispose { chrome.noPictureBelow(below) } }
    return below
}
