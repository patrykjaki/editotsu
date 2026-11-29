package ani.dantotsu.others

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import androidx.core.view.children
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.shape.RelativeCornerSize
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A checkable chip with the M3 Expressive shape: 8dp corners at rest, a full pill when selected
 * (ChipsTokens: UnselectedShape CornerMedium-ish 8dp, SelectedShape CornerFull). Used by every filter
 * and dropdown chip layout, so the shape follows the checked state wherever it is set from, and
 * springs between the two (Expressive fast spatial spring) when the user changes it.
 */
class ExpressiveChip @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.chipStyle,
) : Chip(context, attrs, defStyleAttr) {

    // false while Chip's own constructor runs (it calls setChecked before this class is set up)
    private var ready = false
    private val restCorner = 8f * resources.displayMetrics.density
    /** 0 = rest shape, 1 = pill; springs past both ends a little, like Pixel quick settings tiles. */
    private var morph = 0f
    private var animator: ValueAnimator? = null

    init {
        ready = true
        morph = if (isChecked) 1f else 0f
        applyShape()
    }

    override fun setChecked(checked: Boolean) {
        val changed = checked != isChecked
        super.setChecked(checked)
        if (!ready || !isCheckable) return
        val target = if (checked) 1f else 0f
        animator?.cancel()
        if (!changed || !isAttachedToWindow || !isLaidOut) {
            morph = target
            applyShape()
            return
        }
        animator = ValueAnimator.ofFloat(morph, target).apply {
            duration = FAST_SPATIAL.durationMs
            interpolator = FAST_SPATIAL
            addUpdateListener {
                morph = it.animatedValue as Float
                applyShape()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (ready) applyShape()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun applyShape() {
        if (!isCheckable) return
        val pill = height / 2f
        val corner = if (pill <= 0f) {
            null
        } else {
            (restCorner + morph * (pill - restCorner)).coerceIn(0f, pill)
        }
        shapeAppearanceModel = shapeAppearanceModel.toBuilder().apply {
            when {
                corner != null -> setAllCornerSizes(corner)
                morph >= 0.5f -> setAllCornerSizes(RelativeCornerSize(0.5f))
                else -> setAllCornerSizes(restCorner)
            }
        }.build()
    }

    private companion object {
        /** M3 Expressive fast spatial spring (ExpressiveMotionTokens: damping 0.6, stiffness 800). */
        val FAST_SPATIAL = SpringInterpolator(damping = 0.6f, stiffness = 800f)
    }
}

/**
 * A damped spring as a time interpolator, so plain ValueAnimators (and the system animation scale)
 * can use the M3 Expressive spring tokens. Runs until the spring is within 0.1% of rest.
 */
class SpringInterpolator(private val damping: Float, stiffness: Float) : TimeInterpolator {
    private val omega = sqrt(stiffness)
    private val omegaD = omega * sqrt(1f - damping * damping)
    private val settleSeconds = (ln(1000f) / (damping * omega))
    val durationMs: Long = (settleSeconds * 1000f).toLong()

    override fun getInterpolation(input: Float): Float {
        val t = input * settleSeconds
        val decay = exp(-damping * omega * t)
        return 1f - decay * (cos(omegaD * t) + (damping * omega / omegaD) * sin(omegaD * t))
    }
}

/**
 * A single-select chip row (forum categories, list statuses, inline filter rows): one is always the
 * answer, so no check. Selection shows by the [ExpressiveChip] pill shape and fill.
 */
fun ChipGroup.useChoiceChips() {
    children.filterIsInstance<Chip>().forEach { it.isCheckedIconVisible = false }
}
