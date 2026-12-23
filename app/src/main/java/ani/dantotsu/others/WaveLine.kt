package ani.dantotsu.others

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.annotation.ColorInt
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.PI
import kotlin.math.sin

/**
 * The finished part of a bar drawn by [view]: a wave that runs along while [waving] and springs flat
 * when it isn't. It only redraws while [onScreen], which the view keeps up to date.
 */
class WaveLine(private val view: View, thicknessDp: Float) {
    private val density = view.resources.displayMetrics.density
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = thicknessDp * density
    }

    /** 0 flat, 1 the full wave. */
    private var amount = 0f
    private val spring = SpringAnimation(FloatValueHolder(0f)).apply {
        spring = SpringForce(0f).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY).setStiffness(SpringForce.STIFFNESS_LOW)
        minimumVisibleChange = 0.01f
        addUpdateListener { _, value, _ ->
            amount = value
            view.invalidate()
        }
    }
    private val run = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = RUN_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { view.invalidate() }
    }

    var waving = false
        set(value) {
            if (field == value) return
            field = value
            update()
        }

    var onScreen = false
        set(value) {
            if (field == value) return
            field = value
            update()
        }

    fun setColor(@ColorInt color: Int) {
        paint.color = color
    }

    private fun update() {
        val moves = waving && ValueAnimator.areAnimatorsEnabled()
        spring.animateToFinalPosition(if (moves) 1f else 0f)
        if (!onScreen && spring.isRunning) spring.skipToEnd()
        if (moves && onScreen) {
            if (run.isPaused) run.resume() else if (!run.isStarted) run.start()
        } else if (run.isStarted) run.pause()
    }

    /** Call when the view leaves its window. */
    fun stop() {
        onScreen = false
        run.cancel()
    }

    fun draw(canvas: Canvas, from: Float, to: Float, middle: Float) {
        if (to <= from) return
        val phase = if (run.isStarted) run.animatedValue as Float else 0f
        path.rewind()
        var x = from
        path.moveTo(x, middle + offset(x, phase, amount, density))
        while (x < to) {
            x = (x + STEP_DP * density).coerceAtMost(to)
            path.lineTo(x, middle + offset(x, phase, amount, density))
        }
        canvas.drawPath(path, paint)
    }

    companion object {
        private const val STEP_DP = 2f
        private const val RUN_MS = 2_200L
        private const val LENGTH_DP = 40f
        const val HEIGHT_DP = 1.6f

        /** How far the wave is from the middle at [x] px; it moves to the right as [phase] goes from 0 to 1. */
        internal fun offset(x: Float, phase: Float, amount: Float, density: Float): Float =
            sin((x / (LENGTH_DP * density) - phase) * 2f * PI.toFloat()) * HEIGHT_DP * density * amount
    }
}
