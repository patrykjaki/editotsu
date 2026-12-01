package ani.dantotsu.others

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.animation.PathInterpolator
import android.widget.FrameLayout

/**
 * Takes the height of what's in it, moving there when asked to ([smoothNext]). A transition would do
 * the same, but it blocks layout on the way: chips inside stopped reacting to presses, some for good.
 */
class SmoothHeightLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    private var shown = -1
    private var goal = -1
    private var asked = false
    private var animator: ValueAnimator? = null

    fun smoothNext() {
        asked = isLaidOut && animatorsEnabled(context)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val wanted = measuredHeight
        if (wanted != goal) {
            val moving = asked || animator?.isRunning == true
            goal = wanted
            asked = false
            if (moving && shown >= 0) moveTo(wanted) else {
                animator?.cancel()
                shown = wanted
            }
        }
        setMeasuredDimension(measuredWidth, shown)
    }

    private fun moveTo(height: Int) {
        animator?.cancel()
        animator = ValueAnimator.ofInt(shown, height).apply {
            duration = DURATION_MS
            interpolator = EMPHASIZED
            addUpdateListener {
                shown = it.animatedValue as Int
                requestLayout()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        shown = -1
        goal = -1
        asked = false
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DURATION_MS = 250L
        val EMPHASIZED = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
