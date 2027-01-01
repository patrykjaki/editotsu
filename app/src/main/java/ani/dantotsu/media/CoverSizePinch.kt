package ani.dantotsu.media

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.media.CoverSize.Companion.after
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveInt
import ani.dantotsu.settings.saving.PrefName

/**
 * Lets [grid] be pinched while [isGrid]. [apply] runs for the current size and for every
 * change, also one made on another page.
 */
fun CoverSize.Companion.attach(grid: RecyclerView, owner: LifecycleOwner, isGrid: () -> Boolean, apply: () -> Unit) {
    grid.addOnItemTouchListener(Pinch(grid, isGrid))
    var shown = CoverSize.chosen()
    PrefManager.getLiveVal(PrefName.CoverSize, CoverSize.NORMAL.ordinal).asLiveInt().observe(owner) {
        val size = CoverSize.chosen()
        if (size != shown) {
            shown = size
            apply()
        }
    }
}

private class Pinch(private val grid: RecyclerView, private val isGrid: () -> Boolean) :
    RecyclerView.SimpleOnItemTouchListener() {
    private var factor = 1f

    private val detector = ScaleGestureDetector(grid.context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            factor = 1f
            return isGrid()
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            factor *= detector.scaleFactor
            val next = CoverSize.chosen().after(factor) ?: return true
            factor = 1f
            PrefManager.setVal(PrefName.CoverSize, next.ordinal)
            grid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        detector.onTouchEvent(e)
        val pinching = e.pointerCount > 1 && isGrid()
        // or the pager and pull to refresh take the second finger for theirs
        if (pinching) rv.parent?.requestDisallowInterceptTouchEvent(true)
        return pinching
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        detector.onTouchEvent(e)
    }
}
