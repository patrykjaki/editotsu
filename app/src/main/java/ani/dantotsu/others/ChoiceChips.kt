package ani.dantotsu.others

import android.animation.ArgbEvaluator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.AttributeSet
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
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
    /** The state the shape and fill stand for, or are on their way to. */
    private var shownChecked = false
    private var settleChecked: OneShotPreDrawListener? = null
    /** 1 while held: the corners tighten, the shape half of the press that [NeighbourSpring] widens. */
    private var press = 0f
    private var releaseAtPeak = false
    /** Corner of a chip that only acts (links, tags): it has one shape, from its layout. */
    private var ownCorner = 0f
    private val pressSpring = SpringAnimation(FloatValueHolder(0f)).apply {
        spring = SpringForce(0f).setDampingRatio(0.65f).setStiffness(800f)
        minimumVisibleChange = 0.005f
        addUpdateListener { _, value, _ ->
            press = value
            if (releaseAtPeak && value >= 0.85f) {
                releaseAtPeak = false
                animateToFinalPosition(0f)
            }
            applyShape()
        }
    }

    init {
        ready = true
        ownCorner = chipCornerRadius
        shownChecked = isChecked
        morph = if (isChecked) 1f else 0f
        applyShape()
    }

    override fun setChecked(checked: Boolean) {
        super.setChecked(checked)
        if (!ready || !isCheckable) return
        if (!isAttachedToWindow || !isLaidOut) {
            animator?.cancel()
            fade?.cancel()
            shownChecked = isChecked
            morph = if (isChecked) 1f else 0f
            applyShape()
            return
        }
        // a chip that opens something checks itself on a tap and is put back by its listener:
        // only what is left when the frame is drawn counts
        settleChecked?.removeListener()
        settleChecked = doOnPreDraw {
            settleChecked = null
            if (isChecked != shownChecked) animateChecked(isChecked)
        }
    }

    private fun animateChecked(checked: Boolean) {
        shownChecked = checked
        animator?.cancel()
        // the new shape takes over from the press
        releaseAtPeak = false
        if (press > 0f) pressSpring.animateToFinalPosition(0f)
        animator = ValueAnimator.ofFloat(morph, if (checked) 1f else 0f).apply {
            duration = FAST_SPATIAL.durationMs
            interpolator = FAST_SPATIAL
            addUpdateListener {
                morph = it.animatedValue as Float
                applyShape()
            }
            start()
        }
        fadeFill(checked)
    }

    /** The fill crossfades with the shape instead of snapping. */
    private fun fadeFill(checked: Boolean) {
        fade?.cancel() // puts the resting fill back
        val fill = chipBackgroundColor ?: return
        val off = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_checkable)
        val on = off + android.R.attr.state_checked
        val from = fill.getColorForState(if (checked) off else on, 0)
        val to = fill.getColorForState(if (checked) on else off, 0)
        val stroke = chipStrokeColor
        val strokeFrom = stroke?.getColorForState(if (checked) off else on, 0) ?: 0
        val strokeTo = stroke?.getColorForState(if (checked) on else off, 0) ?: 0
        val blend = ArgbEvaluator()
        // a transparent end takes the other's colour, or the way there would be grey
        fun end(c: Int, other: Int) = if (Color.alpha(c) == 0) ColorUtils.setAlphaComponent(other, 0) else c
        fade = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 150L
            addUpdateListener {
                chipBackgroundColor =
                    ColorStateList.valueOf(blend.evaluate(it.animatedFraction, end(from, to), end(to, from)) as Int)
                if (stroke != null) chipStrokeColor = ColorStateList.valueOf(
                    blend.evaluate(it.animatedFraction, end(strokeFrom, strokeTo), end(strokeTo, strokeFrom)) as Int,
                )
            }
            doOnEnd {
                chipBackgroundColor = fill
                chipStrokeColor = stroke
            }
            start()
        }
    }

    private var fade: ValueAnimator? = null

    /** Fill and outline for both states; they crossfade when the checked state changes. */
    fun setFill(fill: ColorStateList, stroke: ColorStateList) {
        fade?.cancel() // or its end would put the old ones back
        chipBackgroundColor = fill
        chipStrokeColor = stroke
    }

    override fun setPressed(pressed: Boolean) {
        val changed = pressed != isPressed
        super.setPressed(pressed)
        if (!ready || !changed || !isLaidOut) return
        if (pressed) {
            releaseAtPeak = false
            pressSpring.animateToFinalPosition(1f)
        } else if (press < 0.85f && pressSpring.isRunning) {
            releaseAtPeak = true
        } else {
            pressSpring.animateToFinalPosition(0f)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (ready) applyShape()
    }

    override fun onDetachedFromWindow() {
        settleChecked?.removeListener()
        settleChecked = null
        shownChecked = isChecked
        morph = if (isChecked) 1f else 0f
        animator?.cancel()
        fade?.cancel()
        pressSpring.cancel()
        press = 0f
        super.onDetachedFromWindow()
    }

    /** Alone, or in a plain row, nothing makes room: the chip itself gives a little. */
    private fun squish() {
        val scale = if (parent is ExpressiveChipGroup || parent is ExpressiveRowLayout) 1f else 1f - 0.05f * press
        scaleX = scale
        scaleY = scale
    }

    private fun applyShape() {
        squish()
        val pill = height / 2f
        if (!isCheckable) {
            // held, it rounds off towards a pill
            if (pill > 0f) shapeAppearanceModel = shapeAppearanceModel.withCornerSize(
                (ownCorner + press * (pill - ownCorner)).coerceIn(0f, pill),
            )
            return
        }
        val corner = if (pill <= 0f) {
            null
        } else {
            val rest = restCorner + morph * (pill - restCorner)
            val held = restCorner * (0.5f + morph)
            // on the way from pill to rest it must not pass through a tighter box
            val tightest = if (!isChecked && animator?.isRunning == true) minOf(restCorner, pill) else 0f
            (rest + press * (held - rest)).coerceIn(tightest, pill)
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
