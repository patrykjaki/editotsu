package ani.dantotsu.others

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import androidx.core.animation.doOnEnd
import androidx.core.view.children
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlin.math.roundToInt

/**
 * The M3 Expressive reaction of a group to a press, measured on Pixel quick settings (a tap on
 * Auto-rotate, 60fps): the pressed item grows towards its neighbours within 190ms, each neighbour gives up exactly that space (its far edge doesn't move), and both spring back.
 * A quick tap still plays the whole bounce, because the tile only lets go once it got there.
 *
 * Chips change through their own side padding, so the label stays centred; children sharing a
 * [LinearLayout] by weight change through the weight, buttons through their width (with a label through
 * the padding beside it too, or the label would wrap), and tiles of a
 * [GridLayout] are placed directly: there a width belongs to the whole column, not to one tile.
 */
class NeighbourSpring(private val group: ViewGroup, private val damping: Float = DAMPING, private val stiffness: Float = STIFFNESS) {
    private inner class Item(val child: View) {
        var startPadding = 0f
        var endPadding = 0f
        var weight = 0f
        /** One unit of weight in pixels, for a resting weight that changes under the bounce. */
        var weightPx = 0f
        var left = 0
        var width = 0
        var layoutWidth = 0
        val anim = SpringAnimation(FloatValueHolder(0f)).apply {
            spring = SpringForce(0f).setDampingRatio(damping).setStiffness(stiffness)
            minimumVisibleChange = 0.002f
        }
        var press = 0f
        var releaseAtPeak = false
    }

    /** A fixed growth instead of the 15%, for tiles too wide for it. */
    var growDp: Float? = null

    private val items = HashMap<View, Item>()

    /** Nothing moves and nothing is held: a held one has stopped moving too, but stays wide. */
    private val resting get() = items.values.none { it.anim.isRunning || it.anim.spring.finalPosition != 0f }
    private val density = group.resources.displayMetrics.density

    fun onChildStateChanged(child: View) {
        // not isLaidOut: Android clears that when the page leaves the window, and a page that comes back unchanged keeps it cleared
        if (child.parent !== group || !child.isClickable || child.width == 0) return
        if (child.isPressed) press(child) else release(child)
    }

    /** New resting weights, also while the group is still bouncing: the bounce goes on around them and settles there. */
    fun setRestingWeights(weights: Map<View, Float>) {
        weights.forEach { (child, weight) ->
            items[child]?.takeIf { it.weight > 0f }?.let {
                it.width = (it.weightPx * weight).roundToInt()
                it.weight = weight
            }
            (child.layoutParams as? LinearLayout.LayoutParams)?.weight = weight
        }
        if (items.isNotEmpty()) apply()
    }

    fun onChildRemoved(child: View) {
        items.remove(child)?.anim?.cancel()
    }

    private fun item(child: View) = items.getOrPut(child) {
        Item(child).also { item ->
            (child as? Chip)?.let { item.startPadding = it.chipStartPadding; item.endPadding = it.chipEndPadding }
            (child as? MaterialButton)?.let { item.startPadding = it.paddingStart.toFloat(); item.endPadding = it.paddingEnd.toFloat() }
            (child.layoutParams as? LinearLayout.LayoutParams)?.let { item.weight = it.weight }
            item.left = child.left
            item.width = child.width
            if (item.weight > 0f) item.weightPx = item.width / item.weight
            item.layoutWidth = child.layoutParams.width
            item.anim.addUpdateListener { _, value, _ ->
                item.press = value
                if (item.releaseAtPeak && value >= PEAK) {
                    item.releaseAtPeak = false
                    item.anim.animateToFinalPosition(0f)
                }
                apply()
            }
            item.anim.addEndListener { _, _, _, _ -> if (resting) settle() }
        }
    }

    private fun press(child: View) {
        // everyone's resting size is read before anything moves
        if (resting) {
            items.clear()
            group.children.filter { it.visibility == View.VISIBLE }.forEach { item(it) }
        }
        val item = item(child)
        item.releaseAtPeak = false
        item.anim.animateToFinalPosition(1f)
    }

    private fun release(child: View) {
        val item = items[child] ?: return
        if (item.anim.spring.finalPosition == 0f) return
        if (item.press < PEAK) item.releaseAtPeak = true else item.anim.animateToFinalPosition(0f)
    }

    private fun apply() {
        val row = group.children.filter { it.visibility == View.VISIBLE && items.containsKey(it) && it.isClickable }.toList()
        val line = HashMap<View, Int>()
        row.forEach { line[it] = it.top }
        val start = FloatArray(row.size)
        val end = FloatArray(row.size)
        row.forEachIndexed { i, v ->
            val p = items[v]?.press ?: 0f
            if (p == 0f) return@forEachIndexed
            val previous = row.getOrNull(i - 1)?.takeIf { line[it] == line[v] }
            val next = row.getOrNull(i + 1)?.takeIf { line[it] == line[v] }
            val sides = listOfNotNull(previous, next).size
            if (sides == 0) return@forEachIndexed
            val wanted = p * growth(v) / sides
            val spare = if (p > 0f && isFull(row.filter { line[it] == line[v] })) ROUNDING_PX else 0f
            if (previous != null) { val g = wanted.coerceAtMost(room(previous)); start[i] += g; end[i - 1] -= g + spare }
            if (next != null) { val g = wanted.coerceAtMost(room(next)); end[i] += g; start[i + 1] -= g + spare }
        }
        row.forEachIndexed { i, v ->
            val item = items[v] ?: return@forEachIndexed
            val delta = start[i] + end[i]
            when {
                v is Chip -> {
                    // half on each side: the label stays in the middle of the chip
                    // (giving up space, each side in proportion: a dropdown arrow has only 5dp behind it)
                    val sum = item.startPadding + item.endPadding
                    val startShare = if (delta < 0 && sum > 0f) item.startPadding / sum else 0.5f
                    v.chipStartPadding = (item.startPadding + delta * startShare).coerceAtLeast(0f)
                    v.chipEndPadding = (item.endPadding + delta * (1f - startShare)).coerceAtLeast(0f)
                }
                item.weight > 0f && item.width > 0 -> {
                    (v.layoutParams as LinearLayout.LayoutParams).weight = item.weight * (item.width + delta) / item.width
                }
                v is MaterialButton && item.width > 0 -> {
                    val change = delta.roundToInt()
                    v.layoutParams.width = item.width + change
                    if (hasLabel(v)) {
                        val atStart = change / 2
                        v.setPaddingRelative(item.startPadding.toInt() + atStart, v.paddingTop, item.endPadding.toInt() + change - atStart, v.paddingBottom)
                    }
                }
            }
        }
        if (group is GridLayout) placeInGrid(row, start, end) else layOutAgain()
    }

    private fun placeInGrid(row: List<View>, start: FloatArray, end: FloatArray) = row.forEachIndexed { i, v ->
        val item = items[v] ?: return@forEachIndexed
        val left = (item.left - start[i]).roundToInt()
        val right = (item.left + item.width + end[i]).roundToInt()
        if (left == v.left && right == v.right) return@forEachIndexed
        v.measure(
            View.MeasureSpec.makeMeasureSpec(right - left, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY),
        )
        v.layout(left, v.top, right, v.bottom)
    }

    /**
     * The group keeps its size while its children trade space, so it lays itself out and the page around it
     * isn't measured on every frame. Chips ask for their own layout: a wrapping group may need another line.
     */
    private fun layOutAgain() {
        if (group is ChipGroup || group.width == 0 || group.isInLayout) return
        items.keys.forEach { it.forceLayout() }
        group.forceLayout()
        group.measure(
            View.MeasureSpec.makeMeasureSpec(group.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(group.height, View.MeasureSpec.EXACTLY),
        )
        group.layout(group.left, group.top, group.right, group.bottom)
    }

    private val wraps get() = group is ChipGroup && !group.isSingleLine

    /** A line with no room left: a pixel of rounding would send its last chip to the next one. */
    private fun isFull(line: List<View>): Boolean =
        wraps && line.sumOf { items[it]?.width ?: 0 } + (line.size - 1) * (group as ChipGroup).chipSpacingHorizontal >
            group.width - group.paddingLeft - group.paddingRight - line.size

    /** M3 Expressive: a pressed button in a group takes 15% more width. In a scrolling chip row, only a hint. */
    private fun growth(v: View): Float =
        if (growDp != null) growDp!! * density
        else if (v is Chip && !wraps) CHIP_GROW_DP * density
        else (items[v]!!.width * GROW_RATIO).coerceIn(GROW_MIN_DP * density, GROW_MAX_DP * density)

    /** What a neighbour can give up without squeezing its label. */
    private fun room(v: View): Float {
        val item = items[v] ?: return 0f
        val inPadding = v is Chip || (item.weight == 0f && hasLabel(v))
        return if (inPadding) (item.startPadding + item.endPadding) * 0.6f else item.width * 0.2f
    }

    private fun hasLabel(v: View) = v is MaterialButton && !v.text.isNullOrEmpty()

    /** Back to the exact resting values, so rounding never drifts. */
    private fun settle() {
        if (group is GridLayout) {
            val row = items.keys.toList()
            placeInGrid(row, FloatArray(row.size), FloatArray(row.size))
            items.clear()
            return
        }
        items.values.forEach { item ->
            val v = item.child
            if (v is Chip) {
                v.chipStartPadding = item.startPadding
                v.chipEndPadding = item.endPadding
            } else if (item.weight > 0f) {
                (v.layoutParams as? LinearLayout.LayoutParams)?.weight = item.weight
            } else if (v is MaterialButton) {
                v.layoutParams?.width = item.layoutWidth
                if (hasLabel(v)) v.setPaddingRelative(item.startPadding.toInt(), v.paddingTop, item.endPadding.toInt(), v.paddingBottom)
            }
        }
        layOutAgain()
        items.clear()
    }

    private companion object {
        /** Peaks 190ms after the press and overshoots by an eighth, as measured on the Pixel. */
        const val DAMPING = 0.65f
        const val STIFFNESS = 400f
        const val GROW_RATIO = 0.12f
        const val GROW_MIN_DP = 6f
        const val GROW_MAX_DP = 14f
        const val CHIP_GROW_DP = 4f
        const val ROUNDING_PX = 2f
        /** A quick tap releases here, still on the way out, so the bounce never waits. */
        const val PEAK = 0.85f
    }
}

/** A [LinearLayout] whose children react to each other's press ([NeighbourSpring]). */
class ExpressiveRowLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val neighbours by lazy(LazyThreadSafetyMode.NONE) { NeighbourSpring(this) }
    var growDp: Float?
        get() = neighbours.growDp
        set(value) { neighbours.growDp = value }
    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)
        neighbours.onChildStateChanged(child)
    }
    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        neighbours.onChildRemoved(child)
    }
}

/** A [GridLayout] whose tiles react to the press of one beside them ([NeighbourSpring]). */
class ExpressiveGridLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : GridLayout(context, attrs) {
    private val neighbours by lazy(LazyThreadSafetyMode.NONE) { NeighbourSpring(this) }
    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)
        neighbours.onChildStateChanged(child)
    }
    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        neighbours.onChildRemoved(child)
    }
}

/** A [ChipGroup] whose chips react to each other's press ([NeighbourSpring]). */
class ExpressiveChipGroup @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ChipGroup(context, attrs) {
    private val neighbours by lazy(LazyThreadSafetyMode.NONE) { NeighbourSpring(this) }
    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)
        neighbours.onChildStateChanged(child)
    }
    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        neighbours.onChildRemoved(child)
    }
}

/**
 * Connected segments that also react to each other: the pressed one widens into its neighbours
 * ([NeighbourSpring]) and the fill crossfades. The library group only morphs the inner corners.
 */
class ExpressiveSegmentGroup @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : MaterialButtonToggleGroup(context, attrs) {
    private val neighbours by lazy(LazyThreadSafetyMode.NONE) { NeighbourSpring(this, damping = 0.65f, stiffness = 550f) }
    /** The segments' fill; a group on a filled card takes [R.color.segment_on_card]. */
    var container: ColorStateList = context.getColorStateList(R.color.segment_container)
    private val content = context.getColorStateList(R.color.segment_content)
    private val fades = HashMap<Int, ValueAnimator>()
    private val custom = HashMap<Int, Pair<ColorStateList, ColorStateList>>()

    /** Other colours for one segment, as selectors on state_checked. */
    fun setSegmentColors(button: MaterialButton, container: ColorStateList, content: ColorStateList) {
        custom[button.id] = container to content
        button.backgroundTintList = container
        button.setTextColor(content)
        button.iconTint = content
    }

    private var widths: ValueAnimator? = null

    /** Shares the row by [weights], one for each segment; [animate] springs there from what they have. */
    fun shareBy(weights: List<Float>, animate: Boolean) {
        widths?.cancel()
        val segments = children.toList()
        val from = resting ?: weights
        fun at(f: Float) {
            val now = segments.indices.map { from[it] + (weights[it] - from[it]) * f }
            neighbours.setRestingWeights(segments.zip(now).toMap())
            resting = now
            requestLayout()
        }
        if (!animate || !isShown || !animatorsEnabled(context)) return at(1f)
        widths = ValueAnimator.ofFloat(0f, 1f).apply {
            val spring = SpringInterpolator(0.65f, 380f)
            interpolator = spring
            duration = spring.durationMs
            addUpdateListener { at(it.animatedValue as Float) }
            start()
        }
    }

    private var resting: List<Float>? = null

    private val fadeListener = OnButtonCheckedListener { _, id, checked ->
        findViewById<MaterialButton>(id)?.let { fade(it, checked) }
    }

    init {
        super.addOnButtonCheckedListener(fadeListener)
    }

    override fun clearOnButtonCheckedListeners() {
        super.clearOnButtonCheckedListeners()
        super.addOnButtonCheckedListener(fadeListener)
    }

    override fun onDetachedFromWindow() {
        fades.values.forEach { it.cancel() }
        fades.clear()
        widths?.end()
        super.onDetachedFromWindow()
    }

    private fun fade(button: MaterialButton, checked: Boolean) {
        fades.remove(button.id)?.cancel()
        if (button.width == 0 || !button.isShown) return
        val (container, content) = custom[button.id] ?: (container to content)
        val from = state(!checked)
        val to = state(checked)
        val containerFrom = container.getColorForState(from, 0)
        val containerTo = container.getColorForState(to, 0)
        val contentFrom = content.getColorForState(from, 0)
        val contentTo = content.getColorForState(to, 0)
        val blend = android.animation.ArgbEvaluator()
        fades[button.id] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FADE_MS
            addUpdateListener {
                val f = it.animatedFraction
                button.backgroundTintList = ColorStateList.valueOf(blend.evaluate(f, containerFrom, containerTo) as Int)
                val c = ColorStateList.valueOf(blend.evaluate(f, contentFrom, contentTo) as Int)
                button.setTextColor(c)
                button.iconTint = c
            }
            doOnEnd {
                button.backgroundTintList = container
                button.setTextColor(content)
                button.iconTint = content
            }
            start()
        }
    }

    private fun state(checked: Boolean) =
        if (checked) intArrayOf(android.R.attr.state_enabled, android.R.attr.state_checked)
        else intArrayOf(android.R.attr.state_enabled)

    override fun childDrawableStateChanged(child: View) {
        super.childDrawableStateChanged(child)
        neighbours.onChildStateChanged(child)
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        neighbours.onChildRemoved(child)
    }

    private companion object {
        const val FADE_MS = 150L
    }
}
