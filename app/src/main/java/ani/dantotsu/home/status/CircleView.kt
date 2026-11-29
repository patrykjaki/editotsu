package ani.dantotsu.home.status

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import ani.dantotsu.getThemeColor

class CircleView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private var parts: Int = 0
    private var maxGapAngle: Float = 12f
    private val path = Path()
    private var isUser = false
    private var booleanList = listOf<Boolean>()

    private val density = resources.displayMetrics.density
    private var primaryColor: Int = 0
    private var secondaryColor: Int = 0
    private var watchedColor: Int = 0

    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        strokeCap = Paint.Cap.ROUND
    }

    init {
        resolveColors()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resolveColors()
    }

    private fun resolveColors() {
        primaryColor = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        secondaryColor = context.getThemeColor(com.google.android.material.R.attr.colorSecondary)
        watchedColor = context.getThemeColor(com.google.android.material.R.attr.colorOutlineVariant)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = centerX.coerceAtMost(centerY) - paint.strokeWidth / 2f
        if (radius <= 0f) return

        fun drawSegment(index: Int, hasActivity: Boolean) {
            paint.color = when {
                !hasActivity -> watchedColor
                index < booleanList.size && booleanList[index] -> watchedColor
                isUser -> secondaryColor
                else -> primaryColor
            }
            canvas.drawPath(path, paint)
        }

        if (parts <= 1) {
            path.reset()
            path.addArc(
                centerX - radius,
                centerY - radius,
                centerX + radius,
                centerY + radius,
                0f,
                360f
            )
            drawSegment(0, hasActivity = parts == 1)
        } else {
            // Scale gap angle down so total gaps never exceed 30% of the circle
            val maxTotalGap = 360f * 0.30f
            val gapAngle = maxGapAngle.coerceAtMost(maxTotalGap / parts)
            val totalGapAngle = gapAngle * parts
            val totalAngle = 360f - totalGapAngle
            val effectiveAngle = totalAngle / parts

            for (i in 0 until parts) {
                val startAngle = i * (effectiveAngle + gapAngle) - 90f
                path.reset()
                path.addArc(
                    centerX - radius,
                    centerY - radius,
                    centerX + radius,
                    centerY + radius,
                    startAngle,
                    effectiveAngle
                )
                drawSegment(i, hasActivity = true)
            }
        }
    }

    fun setParts(parts: Int, list: List<Boolean> = emptyList(), isUser: Boolean) {
        this.parts = parts
        this.booleanList = list
        this.isUser = isUser
        invalidate()
    }
}
