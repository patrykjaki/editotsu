package ani.dantotsu.others

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import ani.dantotsu.R
import com.google.android.material.chip.Chip
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Updates a row of chips in place instead of rebuilding it. Chips are matched by key. The row moves as
 * one piece: the ones that stay spring to their new place and width, and the ones that come and go
 * travel with the nearest of them, so the gaps hold and no chip crosses another.
 */
class ChipRowTransition(private val row: ViewGroup) {
    private val next = ArrayList<View>()
    private val icons = HashMap<View, TrailingIconSpan>()

    /** The chip already in the row under [key], or a new one. Call in the order they should appear. */
    fun chip(key: String, create: () -> View): View {
        val chip = row.children.firstOrNull { it.getTag(R.id.chip_row_key) == key }
            ?: create().also { it.setTag(R.id.chip_row_key, key) }
        next += chip
        // as it is now, before the caller changes the text
        chip.trailingIcon()?.let { icons[chip] = it }
        return chip
    }

    /** [toStart]: the row also goes back to its start; the chips still leave from where they are on screen. */
    fun commit(toStart: Boolean = false) {
        row.clipChildren = false
        (row.parent as? ViewGroup)?.clipChildren = false
        val animate = row.isLaidOut && row.isShown && row.childCount > 0
        finish(row)
        val old = row.children.toList()
        val before = old.associateWith { Place(it.left, it.right) }
        val gone = old.filter { it !in next }
        val entering = next.filter { it.parent == null }

        gone.forEach { row.removeView(it) }
        next.forEachIndexed { i, chip ->
            if (row.getChildAt(i) !== chip) {
                if (chip.parent != null) row.removeView(chip)
                row.addView(chip, i)
            }
        }
        val host = row.parent as? ViewGroup ?: return
        val scrolled = host.scrollX
        if (toStart) host.scrollTo(0, 0)
        if (!animate) return

        // the kept chip each gone one travels with: the last before it, or the first after
        val ghosts = gone.map { chip ->
            val at = old.indexOf(chip)
            val lead = old.subList(0, at).lastOrNull { it in next }
            Ghost(chip, lead ?: old.drop(at).firstOrNull { it in next }, followsEnd = lead != null)
        }
        gone.forEach { chip ->
            // drawn on top until it has shrunk away: by the parent, as the row itself may get narrower
            chip.offsetLeftAndRight(row.left)
            chip.offsetTopAndBottom(row.top)
            host.overlay.add(chip)
            chip.pivotX = if (row.layoutDirection == View.LAYOUT_DIRECTION_RTL) chip.width.toFloat() else 0f
            chip.pivotY = chip.height / 2f
        }
        entering.forEach { it.alpha = 0f }
        springFrom(row, next, before, entering, ghosts, icons, host, scrolled)
    }

    private class Place(val left: Int, val right: Int)

    private class Ghost(val chip: View, val with: View?, val followsEnd: Boolean)

    companion object {
        /** M3 Expressive default spatial spring, a touch looser, so the row visibly settles. */
        private const val DAMPING = 0.7f
        private const val STIFFNESS = 380f
        private const val EXIT_S = 0.07f
        private const val SMALL = 0.9f
        /** How far past its place this spring goes, and how far the row may. */
        private const val OVERSHOOT = 0.046f
        private const val OVERSHOOT_DP = 4f

        private fun finish(row: ViewGroup) {
            val running = row.getTag(R.id.chip_row_spring) as? Running ?: return
            running.clock.stop()
            running.settle()
            row.setTag(R.id.chip_row_spring, null)
        }

        /**
         * Chips already there move their edges; new ones arrive whole, scaled evenly. Nothing is ever
         * cut through or stretched on the way.
         */
        private fun springFrom(
            row: ViewGroup,
            chips: List<View>,
            before: Map<View, Place>,
            entering: List<View> = emptyList(),
            ghosts: List<Ghost> = emptyList(),
            icons: Map<View, TrailingIconSpan> = emptyMap(),
            host: ViewGroup? = null,
            scrolled: Int = 0,
        ) {
            row.doOnPreDraw {
                val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
                // a shorter row may have scrolled back under the chips
                val scroll = (host?.scrollX ?: 0) - scrolled
                val after = chips.associateWith { Place(it.left, it.right) }
                val start = chips.filter { it in before }
                    .associateWith { Place(before.getValue(it).left + scroll, before.getValue(it).right + scroll) }
                // how far from its final place a kept chip starts, at its start or its end
                fun shift(chip: View?, end: Boolean): Float {
                    val from = start[chip] ?: return 0f
                    val to = after[chip] ?: return 0f
                    return if (end != rtl) (from.right - to.right).toFloat() else (from.left - to.left).toFloat()
                }
                val travel = entering.associateWith { chip ->
                    val at = chips.indexOf(chip)
                    val lead = chips.subList(0, at).lastOrNull { it in start }
                    if (lead != null) shift(lead, end = true)
                    else shift(chips.drop(at).firstOrNull { it in start }, end = false)
                }
                val ghostTravel = ghosts.map { shift(it.with, it.followsEnd) }
                val swaps = start.keys.mapNotNull { chip ->
                    val old = icons[chip]
                    val new = chip.trailingIcon()
                    when {
                        chip !is Chip || (old == null) == (new == null) -> null
                        new != null -> IconSwap(chip, new, null)
                        else -> IconSwap(chip, null, LeavingIcon(chip, old!!, before.getValue(chip).run { right - left }, rtl))
                    }
                }
                swaps.forEach { swap -> swap.leaving?.let { swap.chip.overlay.add(it) } }

                val farthest = start.maxOfOrNull { (chip, from) ->
                    val to = after.getValue(chip)
                    maxOf(abs(from.left - to.left), abs(from.right - to.right))
                } ?: 0
                val past = (OVERSHOOT_DP * row.resources.displayMetrics.density / (OVERSHOOT * farthest.coerceAtLeast(1))).coerceAtMost(1f)
                var at = 0f
                fun moveTo(raw: Float) {
                    at = raw
                    val f = if (raw > 1f) 1f + (raw - 1f) * past else raw
                    start.forEach { (chip, from) ->
                        val to = after.getValue(chip)
                        chip.left = (from.left + (to.left - from.left) * f).roundToInt()
                        chip.right = (from.right + (to.right - from.right) * f).roundToInt()
                    }
                    travel.forEach { (chip, by) -> chip.translationX = by * (1f - f) }
                    ghosts.forEachIndexed { i, ghost -> ghost.chip.translationX = scroll - ghostTravel[i] * f }
                    swaps.forEach { it.progress(f) }
                }
                fun growTo(f: Float) = entering.forEach { chip ->
                    chip.pivotX = if (rtl) chip.width.toFloat() else 0f
                    chip.pivotY = chip.height / 2f
                    chip.scaleX = SMALL + (1f - SMALL) * f
                    chip.scaleY = chip.scaleX
                    chip.alpha = (f * 1.5f).coerceIn(0f, 1f)
                }
                fun fadeOut(f: Float) = ghosts.map { it.chip }.forEach { chip ->
                    chip.alpha = 1f - f
                    chip.scaleX = 1f - (1f - SMALL) * f
                    chip.scaleY = chip.scaleX
                }
                // a layout on the way puts the chips at their final place
                val relaid = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> moveTo(at) }
                row.addOnLayoutChangeListener(relaid)
                val settle = {
                    row.removeOnLayoutChangeListener(relaid)
                    chips.forEach(::rest)
                    ghosts.forEach { host?.overlay?.remove(it.chip) }
                    swaps.forEach { it.progress(1f) }
                    swaps.forEach { swap -> swap.leaving?.let { swap.chip.overlay.remove(it) } }
                }
                moveTo(0f)
                growTo(0f)
                // the row leads; the new ones appear in it once the old have faded
                val move = Spring()
                val grow = Spring()
                val delay = if (ghosts.isEmpty()) 0f else EXIT_S
                var elapsed = 0f
                val clock = SteadyClock { seconds ->
                    elapsed += seconds
                    fadeOut((elapsed / EXIT_S).coerceAtMost(1f))
                    moveTo(move.step(seconds))
                    if (elapsed > delay) growTo(grow.step(seconds))
                    val done = move.done && elapsed > delay && (entering.isEmpty() || grow.done)
                    if (done) {
                        settle()
                        row.setTag(R.id.chip_row_spring, null)
                        row.requestLayout()
                    }
                    !done
                }
                row.setTag(R.id.chip_row_spring, Running(clock, settle))
                if (animatorsEnabled(row.context)) clock.start() else finish(row)
            }
        }

        private fun rest(chip: View) {
            chip.alpha = 1f
            chip.scaleX = 1f
            chip.scaleY = 1f
            chip.translationX = 0f
        }
    }

    private class Running(val clock: SteadyClock, val settle: () -> Unit)

    /** From 0 to 1. */
    private class Spring {
        private var value = 0f
        private var velocity = 0f
        val done get() = abs(1f - value) < 0.002f && abs(velocity) < 0.05f

        fun step(seconds: Float): Float {
            repeat(STEPS) {
                val dt = seconds / STEPS
                velocity += (STIFFNESS * (1f - value) - 2f * DAMPING * sqrt(STIFFNESS) * velocity) * dt
                value += velocity * dt
            }
            return value
        }

        private companion object {
            const val STEPS = 8
        }
    }

    /**
     * Runs every frame of an animation that begins together with heavy work (new results under the
     * row): it waits for that work's slow frames to pass, and a late frame later on makes it pause,
     * never skip ahead.
     */
    private class SteadyClock(private val onFrame: (seconds: Float) -> Boolean) : Choreographer.FrameCallback {
        private var last = 0L
        private var first = 0L
        private var onTime = 0
        private var running = false

        fun start() {
            running = true
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun stop() {
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
        }

        override fun doFrame(now: Long) {
            if (!running) return
            val gap = now - last
            if (first == 0L) first = now
            else if (onTime < SMOOTH_FRAMES) onTime = if (gap <= LATE_NS) onTime + 1 else 0
            val begun = onTime >= SMOOTH_FRAMES || now - first > MAX_WAIT_NS
            if (begun) onTime = SMOOTH_FRAMES
            val more = !begun || onFrame((gap.coerceAtMost(LATE_NS)) / 1e9f)
            last = now
            if (more && running) Choreographer.getInstance().postFrameCallback(this) else running = false
        }

        private companion object {
            const val SMOOTH_FRAMES = 2
            /** Longer than one frame at 60Hz, shorter than two. */
            const val LATE_NS = 25_000_000L
            const val MAX_WAIT_NS = 250_000_000L
        }
    }

    /** A chip that gained or lost its trailing icon: the icon grows or shrinks in step with the box. */
    private class IconSwap(val chip: Chip, val coming: TrailingIconSpan?, val leaving: LeavingIcon?) {
        fun progress(f: Float) {
            coming?.shown = f.coerceIn(0f, 1f)
            leaving?.shown = (1f - f).coerceIn(0f, 1f)
            chip.invalidate()
        }
    }

    /** The icon a chip has just lost, drawn where it was, over the chip's new text. */
    private class LeavingIcon(private val chip: Chip, private val span: TrailingIconSpan, width: Int, private val rtl: Boolean) : Drawable() {
        private val fromStart = width - chip.chipEndPadding - chip.textEndPadding - span.size
        var shown = 1f

        override fun draw(canvas: Canvas) {
            val x = if (rtl) chip.width - fromStart - span.size * shown else fromStart
            span.drawIcon(canvas, x, chip.height / 2f, shown, chip.currentTextColor)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}

internal fun <T> foldingVisibleOptions(
    options: List<Pair<T, String>>,
    selected: T,
    defaultValue: T,
): List<Pair<T, String>> =
    if (selected != defaultValue) options.filter { it.first == selected } else options

internal fun <T> foldingNextValue(tapped: T, selected: T, defaultValue: T): T =
    if (selected != defaultValue) defaultValue else tapped

/**
 * Single-choice chip row with the same spring-fold and clearable `×` as Search:
 * at [defaultValue] every option is shown; picking another folds the rest away into `<label> ×`,
 * and tapping it unfolds them back to [defaultValue].
 */
fun <T> bindFoldingChoices(
    row: ViewGroup,
    options: List<Pair<T, String>>,
    selected: T,
    defaultValue: T,
    onSelect: (T) -> Unit,
) {
    val transition = ChipRowTransition(row)
    transition.addFoldingChoices(row, options, selected, defaultValue, onSelect)
    transition.commit(toStart = true)
}

/** The choices of [bindFoldingChoices], for a row that also holds other chips. */
internal fun <T> ChipRowTransition.addFoldingChoices(
    row: ViewGroup,
    options: List<Pair<T, String>>,
    selected: T,
    defaultValue: T,
    onSelect: (T) -> Unit,
) {
    val folded = selected != defaultValue
    val visible = foldingVisibleOptions(options, selected, defaultValue)
    val inflater = android.view.LayoutInflater.from(row.context)
    visible.forEach { (value, label) ->
        val isSelected = value == selected
        val chip = chip("choice:$value") {
            inflater.inflate(R.layout.item_search_chip, row, false)
        } as Chip
        if (folded) chip.setClearableText(label) else chip.text = label
        chip.contentDescription = label
        chip.isCheckedIconVisible = false
        chip.isChecked = isSelected
        chip.setOnClickListener {
            chip.isChecked = isSelected
            val next = foldingNextValue(value, selected, defaultValue)
            if (next != selected) onSelect(next)
        }
    }
}
