package ani.dantotsu.desktop

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Longer than the gap between two moves of the fingers or of their momentum. */
private const val STILL_MS = 90L

/** Slower than this, in dp a second, it was let go and not pushed. */
private const val PUSHED = 250f

/**
 * A trackpad only pushes a row and leaves it where it stops, unlike a finger on a phone. This calls [settle] when the fingers let
 * go, with how fast the row was going in pixels a second. Where nobody tells about fingers, as for a mouse, when the row has stopped.
 */
@Composable
fun Settles(scroll: ScrollableState, hovered: Boolean, settle: suspend (speed: Float) -> Unit) {
    val chrome = LocalChrome.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(settle)
    if (hovered && chrome != null) DisposableEffect(scroll) {
        var last: Job? = null
        val letGo = { speed: Float ->
            last?.cancel()
            // The fingers go one way, what is shown further along the row comes from the other.
            last = scope.launch { now(-speed * density) }
        }
        chrome.snaps(letGo)
        onDispose { chrome.endSnaps(letGo) }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress }.drop(1).filter { !it }.collect {
            delay(STILL_MS)
            // On its own, as the next push ends it halfway.
            if (!scroll.isScrollInProgress && chrome?.fingers != true) launch { now(0f) }.join()
        }
    }
}

/** Moves by [way], going on as fast as the fingers left it. They can take hold of it again at any time. */
private suspend fun ScrollableState.glide(way: Float, speed: Float, spring: SpringSpec<Float>, begins: ScrollScope.() -> Unit = {}) = scroll(MutatePriority.UserInput) {
    begins()
    var gone = 0f
    animate(0f, way, speed, spring) { at, _ -> gone += scrollBy(at - gone) }
}

/** From here to the start of the picture that is nearest to it. */
private val LazyListState.toNearest get() = layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset) }?.offset ?: 0

/** Goes as far as the push would have carried it, and stops at the start of a picture. */
suspend fun LazyListState.settle(speed: Float, calm: Boolean) {
    val (one, next) = layoutInfo.visibleItemsInfo.takeIf { it.size > 1 } ?: return
    val step = next.offset - one.offset
    val way = toNearest + ((speed * COASTS - toNearest) / step).roundToInt() * step.toFloat()
    // At its end a row shows the last one whole, not the first one.
    if (way == 0f || (way > 0 || speed == 0f) && !canScrollForward || (way < 0 || speed == 0f) && !canScrollBackward) return
    if (calm) scrollBy(way) else glide(way, speed, spring(1f, if (speed == 0f) 200f else 60f))
}

/** How many seconds of its speed a push goes on for, about as long as the system's own momentum. */
private const val COASTS = 0.4f

/** Most of what is on screen further, and exactly to the start of a picture. */
suspend fun LazyListState.turn(direction: Int, calm: Boolean) {
    val (one, next) = layoutInfo.visibleItemsInfo.takeIf { it.size > 1 } ?: return
    val step = next.offset - one.offset
    val room = layoutInfo.viewportSize.width - layoutInfo.beforeContentPadding
    val way = toNearest + direction * step * maxOf(1, (room * 0.85f / step).toInt()).toFloat()
    if (calm) scrollBy(way) else animateScrollBy(way, moving())
}

/** The page to stop at: a quick push is enough for the next one, a slow one has to go a bit of the way. */
private fun PagerState.stop(speed: Float, pushed: Float): Int {
    val at = currentPage + currentPageOffsetFraction
    val page = floor(at)
    val on = when {
        speed > pushed -> at > page
        speed < -pushed -> false
        else -> at - page > if (lastScrolledForward) PUSH else 1 - PUSH
    }
    return page.toInt() + if (on) 1 else 0
}

suspend fun PagerState.settle(speed: Float, density: Float, calm: Boolean) {
    val page = stop(speed, PUSHED * density)
    val way = (page - currentPage - currentPageOffsetFraction) * (layoutInfo.pageSize + layoutInfo.pageSpacing)
    if (way == 0f) return
    if (calm) scrollToPage(page) else glide(way, speed, spring(0.9f, 170f)) { updateTargetPage(page) }
}

private const val PUSH = 0.15f

/** While a page changes its size, what is under the mouse stays there and grows around that point. */
class Hold(private var size: Float) {
    private var at = 0f
    private var held: Pair<Int, Float>? = null
    var moved = false

    fun at(new: Float) {
        if (new == at) return
        at = new
        held = null
    }

    fun resized(list: LazyListState, new: Float, holds: Boolean) {
        val grown = new / size
        size = new
        if (grown == 1f || !holds) return
        val info = list.layoutInfo
        val from = at - info.beforeContentPadding
        // Kept as it was at first: worked out anew at every step, rounding would let it creep away.
        val (index, part) = held ?: info.visibleItemsInfo.lastOrNull { it.offset <= from }
            ?.let { it.index to ((from - it.offset) / it.size).coerceAtMost(1f) }?.also { held = it } ?: return
        val long = info.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: return
        list.requestScrollToItem(index, (part * long * grown - from).roundToInt())
        moved = true
    }
}

@Composable
fun rememberHold(list: LazyListState, holds: Boolean = true): Hold {
    val size = LocalDensity.current.density
    val pinching = LocalApp.current?.pinching != false
    val hold = remember(list) { Hold(size) }
    SideEffect { hold.resized(list, size, holds && pinching) }
    return hold
}

/** Where the mouse is, along the way [hold]'s list goes. */
fun Modifier.tells(hold: Hold, along: (Offset) -> Float) = pointerInput(hold) {
    awaitPointerEventScope { while (true) hold.at(along(awaitPointerEvent(PointerEventPass.Initial).changes.first().position)) }
}
