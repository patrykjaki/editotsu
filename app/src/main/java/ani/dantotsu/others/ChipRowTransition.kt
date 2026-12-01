package ani.dantotsu.others

import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.R
import kotlin.math.roundToInt

/**
 * Updates a row of chips in place instead of rebuilding it. Chips are matched by key: the ones that
 * stay spring to their new place and width, new ones come out from the chip before them, and the
 * ones that go shrink away.
 */
class ChipRowTransition(private val row: ViewGroup) {
    private val next = ArrayList<View>()

    /** The chip already in the row under [key], or a new one. Call in the order they should appear. */
    fun chip(key: String, create: () -> View): View {
        val chip = row.children.firstOrNull { it.getTag(R.id.chip_row_key) == key }
            ?: create().also { it.setTag(R.id.chip_row_key, key) }
        next += chip
        return chip
    }

    fun commit() {
        val animate = row.isLaidOut && row.isShown && row.childCount > 0
        finish(row)
        val old = row.children.toList()
        val before = old.associateWith { Place(it.left, it.right) }
        val gone = old.filter { it !in next }
        // where each new chip comes from: the end of the chip before it in the new order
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
        springFrom(row, next, entering) { i, chip, rtl ->
            before[chip] ?: run {
                val previous = next.getOrNull(i - 1)
                val edge = previous?.let { before[it] ?: Place(it.left, it.right) }?.let { if (rtl) it.left else it.right }
                    ?: if (rtl) row.width else 0
                // it starts against the end of the chip before it
                if (rtl) Place(edge - chip.width, edge) else Place(edge, edge + chip.width)
            }
        }
    }

    private class Place(val left: Int, val right: Int)

    companion object {
        /** M3 Expressive default spatial spring, a touch looser, so the row visibly settles. */
        private const val DAMPING = 0.7f
        private const val STIFFNESS = 380f
        private const val EXIT_MS = 120L
        private const val SMALL = 0.8f
        private const val ENTER_DELAY_MS = 60L

        /** For a row that rebuilds itself with the same chips: their new widths and places spring in. */
        fun rebuild(row: ViewGroup, build: () -> Unit) {
            val before = row.children.map { Place(it.left, it.right) }.toList()
            val animate = row.isLaidOut && row.isShown
            finish(row)
            build()
            val chips = row.children.toList()
            if (animate && chips.size == before.size) springFrom(row, chips, emptyList()) { i, _, _ -> before[i] }
        }

        private fun finish(row: ViewGroup) {
            val running = row.getTag(R.id.chip_row_spring) as? Running ?: return
            row.removeCallbacks(running.enter)
            running.move.cancel()
            running.grow.cancel()
            row.children.forEach(::rest)
            row.setTag(R.id.chip_row_spring, null)
        }

        /**
         * Chips already there move their edges; new ones arrive whole, scaled evenly. Nothing is ever
         * cut through or stretched on the way.
         */
        private fun springFrom(row: ViewGroup, chips: List<View>, entering: List<View>, from: (Int, View, Boolean) -> Place) {
            row.doOnPreDraw {
                val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
                val after = chips.map { Place(it.left, it.right) }
                val start = chips.mapIndexed { i, chip -> from(i, chip, rtl) }
                fun apply(f: Float, new: Boolean) = chips.forEachIndexed { i, chip ->
                    if ((chip in entering) != new) return@forEachIndexed
                    if (new) {
                        chip.translationX = (start[i].left - after[i].left) * (1f - f)
                        chip.pivotX = if (rtl) chip.width.toFloat() else 0f
                        chip.pivotY = chip.height / 2f
                        chip.scaleX = SMALL + (1f - SMALL) * f
                        chip.scaleY = chip.scaleX
                        chip.alpha = (f * 1.5f).coerceIn(0f, 1f)
                        return@forEachIndexed
                    }
                    chip.left = (start[i].left + (after[i].left - start[i].left) * f).roundToInt()
                    chip.right = (start[i].right + (after[i].right - start[i].right) * f).roundToInt()
                }
                apply(0f, new = false)
                apply(0f, new = true)
                // the ones that stay lead; the new ones follow once the old have faded
                val grow = spring { apply(it, new = true) }
                val move = spring { apply(it, new = false) }
                val done = {
                    if (!move.isRunning && !grow.isRunning) {
                        entering.forEach(::rest)
                        row.requestLayout()
                    }
                }
                move.addEndListener { _, _, _, _ -> done() }
                grow.addEndListener { _, _, _, _ -> done() }
                val enter = Runnable { grow.start() }
                row.setTag(R.id.chip_row_spring, Running(move, grow, enter))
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

    private class Running(val move: SpringAnimation, val grow: SpringAnimation, val enter: Runnable)
}
