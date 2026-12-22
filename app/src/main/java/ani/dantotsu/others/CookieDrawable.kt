package ani.dantotsu.others

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import com.google.android.material.shape.MaterialShapes

/**
 * The background of the one item that is chosen or playing: a circle that springs into a scalloped
 * cookie, from the [idle] colour to the [active] one. A transparent [idle] grows out of nothing.
 */
class CookieDrawable(@param:ColorInt private val active: Int, @param:ColorInt private val idle: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hidden = Color.alpha(idle) == 0
    private val path = Path()
    private val matrix = Matrix()
    private var amount = 0f
    private var shownAlpha = 255
    private val spring = SpringAnimation(FloatValueHolder(0f)).apply {
        spring = SpringForce(0f).setDampingRatio(0.6f).setStiffness(400f)
        minimumVisibleChange = 0.002f
        addUpdateListener { _, value, _ ->
            amount = value
            invalidateSelf()
        }
    }

    private val turn = SlowTurn { invalidateSelf() }

    var on = false
        private set

    /** Turns slowly, for as long as it is on screen. */
    var turns = false
        set(value) {
            field = value
            updateTurning()
        }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        updateTurning()
        return changed
    }

    private fun updateTurning() {
        turn.running = turns && isVisible && callback != null
    }

    fun set(on: Boolean, animate: Boolean) {
        if (this.on == on) return
        this.on = on
        val target = if (on) 1f else 0f
        spring.animateToFinalPosition(target)
        if (!animate && spring.isRunning) spring.skipToEnd()
    }

    override fun draw(canvas: Canvas) {
        val scale = if (hidden) amount.coerceAtLeast(0f) else 1f
        if (scale <= 0f) return
        paint.color = if (hidden) active else ColorUtils.blendARGB(idle, active, amount.coerceIn(0f, 1f))
        paint.alpha = paint.alpha * shownAlpha / 255
        val size = minOf(bounds.width(), bounds.height()).toFloat()
        path.rewind()
        MORPH.toPath(amount.coerceIn(0f, 1f), path)
        matrix.setScale(size, size)
        matrix.postTranslate(-size / 2f, -size / 2f)
        matrix.postRotate(amount * TURN + turn.degrees)
        matrix.postScale(scale, scale)
        matrix.postTranslate(bounds.exactCenterX(), bounds.exactCenterY())
        path.transform(matrix)
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        shownAlpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val TURN = 40f
        val MORPH by lazy { Morph(MaterialShapes.CIRCLE, MaterialShapes.COOKIE_9) }
    }
}

/** Gives the view a [CookieDrawable] the first time, then moves it to [on]. */
fun View.showCookie(
    on: Boolean,
    @ColorInt active: Int,
    @ColorInt idle: Int = Color.TRANSPARENT,
    animate: Boolean = true,
    turns: Boolean = false,
) {
    val cookie = background as? CookieDrawable ?: CookieDrawable(active, idle).also {
        backgroundTintList = null
        background = it
    }
    // a view that isn't on screen yet starts in its state
    cookie.set(on, animate && isLaidOut)
    cookie.turns = turns
}
