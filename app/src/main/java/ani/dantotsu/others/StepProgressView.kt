package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import ani.dantotsu.getThemeColor

/** One bar per step; the bar of the step being swiped to fills along with [progress]. */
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
            invalidate()
        }

    private val gap = 6f * resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    }
    private val active = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    }

    override fun onDraw(canvas: Canvas) {
        if (steps == 0) return
        val bar = (width - gap * (steps - 1)) / steps
        val radius = height / 2f
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        for (i in 0 until steps) {
            val start = i * (bar + gap)
            fun draw(length: Float, paint: Paint) {
                val left = if (rtl) width - start - length else start
                canvas.drawRoundRect(left, 0f, left + length, height.toFloat(), radius, radius, paint)
            }
            draw(bar, track)
            val filled = stepFill(progress, i)
            if (filled > 0f) draw((bar * filled).coerceAtLeast(height.toFloat()), active)
        }
    }
}

/** How full the bar of step [index] is at [progress]. */
internal fun stepFill(progress: Float, index: Int): Float = (progress + 1f - index).coerceIn(0f, 1f)
