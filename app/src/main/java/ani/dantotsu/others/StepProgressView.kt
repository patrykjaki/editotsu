package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import ani.dantotsu.getThemeColor

/** How far through the steps we are: a wave that grows along with [progress] and lies flat on the last step. */
class StepProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var steps = 0
        set(value) {
            field = value
            invalidate()
        }

    /** Position in steps: 0 is the first step, whose bar is full. */
    var progress = 0f
        set(value) {
            if (field == value) return
            field = value
            done.waving = value < steps - 1
            invalidate()
        }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    }
    private val done = WaveLine(this, thicknessDp = THICKNESS_DP).apply {
        setColor(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        waving = true
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        done.onScreen = isVisible
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        done.stop()
    }

    override fun onDraw(canvas: Canvas) {
        if (steps == 0) return
        val density = resources.displayMetrics.density
        val radius = THICKNESS_DP * density / 2f
        val middle = height / 2f
        val end = (width * stepsDone(progress, steps)).coerceIn(2 * radius, width.toFloat())
        val save = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, width / 2f, 0f)
        val rest = end + GAP_DP * density
        if (rest < width - 2 * radius) {
            canvas.drawRoundRect(rest, middle - radius, width.toFloat(), middle + radius, radius, radius, track)
        }
        done.draw(canvas, radius, end - radius, middle)
        canvas.restoreToCount(save)
    }

    private companion object {
        const val THICKNESS_DP = 4f
        const val GAP_DP = 4f
    }
}

/** The finished share at [progress], where 0 is the first step; that one counts as done already. */
internal fun stepsDone(progress: Float, steps: Int): Float = ((progress + 1f) / steps).coerceIn(0f, 1f)
