package ani.dantotsu.desktop

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Longer than the gap between two moves of the fingers or of their momentum. */
private const val STILL_MS = 90L

/** A trackpad only pushes a row and leaves it where it stops, unlike a finger on a phone. This calls [settle] when it has stopped. */
@Composable
fun Settles(scroll: ScrollableState, settle: suspend () -> Unit) = LaunchedEffect(scroll) {
    snapshotFlow { scroll.isScrollInProgress }.drop(1).filter { !it }.collect {
        delay(STILL_MS)
        // On its own, as the next push ends it halfway.
        if (!scroll.isScrollInProgress) launch { settle() }.join()
    }
}

/** From here to the start of the picture that is nearest to it. */
private val LazyListState.toNearest get() = layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset) }?.offset ?: 0

suspend fun LazyListState.settle(calm: Boolean) {
    val way = toNearest.toFloat()
    // At its end a row shows the last one whole, not the first one.
    if (way == 0f || !canScrollForward || !canScrollBackward) return
    if (calm) scrollBy(way) else animateScrollBy(way, moving())
}

/** Most of what is on screen further, and exactly to the start of a picture. */
suspend fun LazyListState.turn(direction: Int, calm: Boolean) {
    val (one, next) = layoutInfo.visibleItemsInfo.takeIf { it.size > 1 } ?: return
    val step = next.offset - one.offset
    val room = layoutInfo.viewportSize.width - layoutInfo.beforeContentPadding
    val way = toNearest + direction * step * maxOf(1, (room * 0.85f / step).toInt()).toFloat()
    if (calm) scrollBy(way) else animateScrollBy(way, moving())
}

/** The page to stop at: a short push is enough for the next one, whichever way it goes. */
val PagerState.nextStop: Int
    get() {
        val at = currentPage + currentPageOffsetFraction
        val page = floor(at)
        return page.toInt() + if (at - page > if (lastScrolledForward) PUSH else 1 - PUSH) 1 else 0
    }

private const val PUSH = 0.15f
