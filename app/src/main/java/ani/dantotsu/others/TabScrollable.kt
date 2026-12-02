package ani.dantotsu.others

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView

/** Implemented by top-level bottom-bar tab fragments so re-tapping the active tab scrolls to top. */
interface TabScrollable {
    fun scrollToTop()
}

/**
 * Smoothly scrolls [this] RecyclerView to the very top edge (`SNAP_TO_START` on position 0).
 * No-ops when already at the top — plain `smoothScrollToPosition(0)` uses `SNAP_TO_ANY`, which
 * scrolls *down* to the bottom edge of a tall header item at position 0.
 */
fun scrollToTop(rv: RecyclerView) = rv.smoothScrollToTop()

fun RecyclerView.smoothScrollToTop() {
    if (!canScrollVertically(-1)) return
    val lm = layoutManager as? LinearLayoutManager ?: return
    if (lm.findFirstVisibleItemPosition() > 4) scrollToPosition(4)
    val scroller = object : LinearSmoothScroller(context) {
        override fun getVerticalSnapPreference(): Int = SNAP_TO_START
    }
    scroller.targetPosition = 0
    lm.startSmoothScroll(scroller)
}
