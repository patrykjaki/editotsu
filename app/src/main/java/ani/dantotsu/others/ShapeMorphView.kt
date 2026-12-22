package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import ani.dantotsu.getThemeColor
import com.google.android.material.shape.MaterialShapes
import kotlin.math.abs

/**
 * An icon on a Material shape that turns into the next step's icon and shape as [progress] moves
 * between whole steps, following the finger. The shape also turns slowly while it is on screen; the
 * icon stays upright. A step without an icon shrinks the shape away.
 */
class ShapeMorphView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    class Step(val shape: RoundedPolygon, @param:DrawableRes val icon: Int?)

    private var icons: List<Drawable?> = emptyList()
    private var morphs: List<Morph> = emptyList()
    private val path = Path()
    private val matrix = Matrix()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    }

    private val turn = SlowTurn(turnMs = 20_000L) { invalidate() }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        turn.running = isVisible
    }

    override fun onDetachedFromWindow() {
        turn.running = false
        super.onDetachedFromWindow()
    }

    var progress = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    fun setSteps(steps: List<Step>) {
        val tint = context.getThemeColor(com.google.android.material.R.attr.colorOnPrimary)
        icons = steps.map { step ->
            step.icon?.let { AppCompatResources.getDrawable(context, it) }?.mutate()?.apply { setTint(tint) }
        }
        morphs = steps.zipWithNext { a, b -> Morph(a.shape, b.shape) }
        invalidate()
    }

    /** Grows [step] out of nothing with a spring, for something that just finished. */
    fun springOpen(step: Step) {
        setSteps(listOf(Step(MaterialShapes.CIRCLE, null), step))
        SpringAnimation(FloatValueHolder(0f)).apply {
            spring = SpringForce(1f).setDampingRatio(0.6f).setStiffness(200f)
            minimumVisibleChange = 0.002f
            addUpdateListener { _, value, _ -> progress = value }
        }.start()
    }

    override fun onDraw(canvas: Canvas) {
        if (morphs.isEmpty()) return
        val at = progress.coerceIn(0f, morphs.size.toFloat())
        val index = at.toInt().coerceAtMost(morphs.lastIndex)
        val fraction = at - index
        val from = if (icons[index] == null) 0f else 1f
        val to = if (icons[index + 1] == null) 0f else 1f
        val scale = from + (to - from) * fraction
        if (scale <= 0f) return

        val size = minOf(width, height).toFloat()
        path.rewind()
        morphs[index].toPath(fraction, path)
        matrix.setScale(size, size)
        matrix.postTranslate(-size / 2f, -size / 2f)
        matrix.postRotate(at * TURN_PER_STEP + turn.degrees)
        matrix.postScale(scale, scale)
        matrix.postTranslate(width / 2f, height / 2f)
        path.transform(matrix)
        canvas.drawPath(path, fill)

        // The nearer step's icon, gone at the halfway point where the two swap.
        val icon = icons[if (fraction < 0.5f) index else index + 1] ?: return
        val shown = abs(fraction - 0.5f) * 2f
        val half = size * ICON_FRACTION / 2f * (0.6f + 0.4f * shown) * scale
        icon.setBounds(
            (width / 2f - half).toInt(), (height / 2f - half).toInt(),
            (width / 2f + half).toInt(), (height / 2f + half).toInt(),
        )
        icon.alpha = (255 * shown).toInt()
        icon.draw(canvas)
    }

    private companion object {
        const val ICON_FRACTION = 0.44f
        const val TURN_PER_STEP = 30f
    }
}
