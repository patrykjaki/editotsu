package ani.dantotsu.others

import android.animation.ValueAnimator
import android.view.animation.LinearInterpolator

/**
 * A slow, endless turn for a shape, off when the system's animations are. It keeps its angle when it
 * stops, so nothing jumps. The owner turns [running] off while it is not on screen.
 */
class SlowTurn(turnMs: Long = 12_000L, onFrame: () -> Unit) {
    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = turnMs
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onFrame() }
    }

    val degrees get() = animator.animatedValue as? Float ?: 0f

    var running = false
        set(value) {
            val run = value && ValueAnimator.areAnimatorsEnabled()
            if (field == run) return
            field = run
            when {
                !run -> animator.pause()
                animator.isStarted -> animator.resume()
                else -> animator.start()
            }
        }
}
