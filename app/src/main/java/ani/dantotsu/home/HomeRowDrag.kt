package ani.dantotsu.home

import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import ani.dantotsu.others.SpringInterpolator
import ani.dantotsu.px
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import kotlin.math.abs

/**
 * Moves Home's rows by holding a title and dragging it. While one is dragged every row shrinks to its
 * title, so all of them fit on the screen; the views themselves only change places on release, since
 * taking the touched one out of its parent would end the gesture.
 *
 * A row is a title line followed by its content. [rows] gives the visible ones in the order of the page.
 */
class HomeRowDrag(
    private val scroll: NestedScrollView,
    private val rows: () -> List<ViewGroup>,
    private val onDropped: (List<ViewGroup>) -> Unit,
) {
    private val slop = ViewConfiguration.get(scroll.context).scaledTouchSlop
    private val spring = SpringInterpolator(damping = 0.8f, stiffness = 380f)
    private var drag: Drag? = null

    private class Drag(val row: ViewGroup, val all: List<ViewGroup>, val grab: Float, var finger: Float) {
        val others = all - row
        var slot = all.indexOf(row)
        var tops = emptyList<Int>()
        var heights = emptyList<Int>()
        val settled get() = tops.isNotEmpty()
        fun height(of: ViewGroup) = heights[all.indexOf(of)]
    }

    /**
     * [onLetGo] runs when the title is held and let go in place; for most rows nothing, a hold that
     * didn't become a drag is easily an accident. [edit] stands in for the drag for a long click
     * without a touch (TalkBack).
     */
    fun attach(title: View, row: ViewGroup, edit: () -> Unit, onLetGo: () -> Unit = {}) {
        var touching = false
        var held = false
        var last = 0f
        title.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            if (touching) {
                held = true
                it.parent.requestDisallowInterceptTouchEvent(true)
            } else edit()
            true
        }
        @Suppress("ClickableViewAccessibility") // the long click above is the accessible way
        title.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touching = true
                    held = false
                    last = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!held) last = event.rawY
                    else if (drag != null) move(event.rawY)
                    else if (abs(event.rawY - last) > slop) start(row, event.rawY)
                    held
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasHeld = held
                    val dropped = event.actionMasked == MotionEvent.ACTION_UP
                    touching = false
                    held = false
                    if (wasHeld) {
                        view.isPressed = false
                        if (drag != null) scroll.post { finish(keep = dropped) }
                        else if (dropped) onLetGo()
                    }
                    wasHeld
                }
                else -> held
            }
        }
    }

    private fun start(row: ViewGroup, y: Float) {
        val all = rows()
        if (all.size < 2 || row !in all) return
        val d = Drag(row, all, grab = y - restOnScreen(row), finger = y)
        drag = d
        val before = all.associateWith { restOnScreen(it) }
        val density = row.resources.displayMetrics.density
        setCard(row, InsetDrawable(
            MaterialShapeDrawable(ShapeAppearanceModel.builder().setAllCornerSizes(CORNER_DP * density).build()).apply {
                setTint(MaterialColors.getColor(row, com.google.android.material.R.attr.colorSurfaceContainerHigh))
            },
            SIDE_DP.px, 0, SIDE_DP.px, 0,
        ))
        row.translationZ = LIFT_DP * density
        all.forEach { content(it)?.isVisible = false }
        scroll.doOnPreDraw {
            if (drag !== d) return@doOnPreDraw
            // the row's own place goes under the finger as far as the page allows
            scroll.scrollBy(0, (restOnScreen(row) - (d.finger - d.grab)).toInt())
            d.tops = all.map { it.top }
            d.heights = all.indices.map { i -> if (i < all.lastIndex) d.tops[i + 1] - d.tops[i] else all[i].height }
            d.others.forEach { slide(it, from = before.getValue(it) - restOnScreen(it), to = 0f) }
            move(d.finger)
        }
    }

    private fun move(y: Float) {
        val d = drag ?: return
        d.finger = y
        if (!d.settled) return
        d.row.translationY = y - d.grab - restOnScreen(d.row)
        val top = d.row.top + d.row.translationY - d.tops.first()
        val slot = slot(top, d.others.map { d.height(it) })
        if (slot == d.slot) return
        d.slot = slot
        d.row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        var place = d.tops.first()
        d.others.forEachIndexed { i, other ->
            if (i == slot) place += d.height(d.row)
            slide(other, from = other.translationY, to = (place - other.top).toFloat())
            place += d.height(other)
        }
    }

    private fun finish(keep: Boolean) {
        val d = drag ?: return
        drag = null
        val before = d.all.associateWith { restOnScreen(it) + it.translationY }
        d.all.forEach {
            it.animate().cancel()
            it.translationY = 0f
            content(it)?.isVisible = true
        }
        d.row.translationZ = 0f
        setCard(d.row, null)
        if (keep && d.settled && d.slot != d.all.indexOf(d.row)) {
            onDropped(d.others.toMutableList().apply { add(d.slot, d.row) })
        }
        scroll.doOnPreDraw {
            scroll.scrollBy(0, (restOnScreen(d.row) - before.getValue(d.row)).toInt())
            d.all.forEach {
                slide(it, from = before.getValue(it) - restOnScreen(it), to = 0f)
                content(it)?.run {
                    alpha = 0f
                    animate().alpha(1f).setDuration(CONTENT_FADE_MS).start()
                }
            }
        }
    }

    private fun slide(row: View, from: Float, to: Float) {
        row.animate().cancel()
        row.translationY = from
        row.animate().translationY(to).setInterpolator(spring).setDuration(spring.durationMs).start()
    }

    /** A background brings its own padding, and leaves it behind; the row keeps the one it has. */
    private fun setCard(row: View, card: Drawable?) {
        val (left, top, right, bottom) = listOf(row.paddingLeft, row.paddingTop, row.paddingRight, row.paddingBottom)
        row.background = card
        row.setPadding(left, top, right, bottom)
    }

    private fun content(row: ViewGroup): View? = row.getChildAt(1)

    /** Where the row is on the screen without its translation. */
    private fun restOnScreen(row: View): Float {
        val at = IntArray(2)
        row.getLocationOnScreen(at)
        return at[1] - row.translationY
    }

    companion object {
        private const val CORNER_DP = 20f
        private const val LIFT_DP = 6f
        private const val SIDE_DP = 12f
        private const val CONTENT_FADE_MS = 200L

        /** The place among [others], stacked without a gap, of a row whose top edge is at [top]. */
        fun slot(top: Float, others: List<Int>): Int {
            var y = 0f
            return others.count { height ->
                val middle = y + height / 2f
                y += height
                middle < top
            }
        }
    }
}
