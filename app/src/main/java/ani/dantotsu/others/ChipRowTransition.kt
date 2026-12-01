package ani.dantotsu.others

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.R
import com.google.android.material.chip.Chip
import kotlin.math.roundToInt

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

    fun commit() {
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
        if (!animate) return

        val host = row.parent as? ViewGroup ?: return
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
            chip.animate().alpha(0f).scaleX(SMALL).scaleY(SMALL).setDuration(EXIT_MS)
                .withEndAction { host.overlay.remove(chip) }.start()
        }
        entering.forEach { it.alpha = 0f }
        springFrom(row, next, before, entering, ghosts, icons, host, host.scrollX)
    }

    private class Place(val left: Int, val right: Int)

    private class Ghost(val chip: View, val with: View?, val followsEnd: Boolean)

    companion object {
        /** M3 Expressive default spatial spring, a touch looser, so the row visibly settles. */
        private const val DAMPING = 0.7f
        private const val STIFFNESS = 380f
        private const val EXIT_MS = 70L
        private const val SMALL = 0.8f
        private const val ENTER_DELAY_MS = 70L

        private fun finish(row: ViewGroup) {
            val running = row.getTag(R.id.chip_row_spring) as? Running ?: return
            row.removeCallbacks(running.enter)
            running.move.cancel()
            running.grow.cancel()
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

                fun moveTo(f: Float) {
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
                val settle = {
                    chips.forEach(::rest)
                    swaps.forEach { it.progress(1f) }
                    swaps.forEach { swap -> swap.leaving?.let { swap.chip.overlay.remove(it) } }
                }
                moveTo(0f)
                growTo(0f)
                // the row leads; the new ones appear in it once the old have faded
                val grow = spring(::growTo)
                val move = spring(::moveTo)
                val enter = Runnable { grow.start() }
                val running = Running(move, grow, enter, settle)
                var moved = false
                var grown = entering.isEmpty()
                val done = {
                    if (moved && grown && row.getTag(R.id.chip_row_spring) === running) {
                        settle()
                        row.setTag(R.id.chip_row_spring, null)
                        row.requestLayout()
                    }
                }
                move.addEndListener { _, cancelled, _, _ -> if (!cancelled) { moved = true; done() } }
                grow.addEndListener { _, cancelled, _, _ -> if (!cancelled) { grown = true; done() } }
                row.setTag(R.id.chip_row_spring, running)
                move.start()
                if (entering.isNotEmpty()) row.postDelayed(enter, ENTER_DELAY_MS)
            }
        }

        private fun rest(chip: View) {
            chip.alpha = 1f
            chip.scaleX = 1f
            chip.scaleY = 1f
            chip.translationX = 0f
        }

        private fun spring(onUpdate: (Float) -> Unit) = SpringAnimation(FloatValueHolder(0f), 1f).apply {
            spring = SpringForce(1f).setDampingRatio(DAMPING).setStiffness(STIFFNESS)
            minimumVisibleChange = 0.002f
            addUpdateListener { _, value, _ -> onUpdate(value) }
        }
    }

    private class Running(val move: SpringAnimation, val grow: SpringAnimation, val enter: Runnable, val settle: () -> Unit)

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
