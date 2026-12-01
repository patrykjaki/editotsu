package ani.dantotsu.settings

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.settings.rows.SettingsCards
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import kotlin.math.roundToInt

/**
 * Pure corner-detach fraction `(topF, bottomF)` for a neighbour row at [position] when
 * [draggedPosition] is lifted by [detachFraction] (0 = merged, 1 = rounded card of its own).
 */
internal fun neighbourDetachFractions(
    position: Int,
    draggedPosition: Int,
    detachFraction: Float,
): Pair<Float, Float> {
    if (draggedPosition < 0 || detachFraction <= 0f) return 0f to 0f
    val clamped = detachFraction.coerceIn(0f, 1f)
    return when (position) {
        draggedPosition - 1 -> 0f to clamped
        draggedPosition + 1 -> clamped to 0f
        else -> 0f to 0f
    }
}

/**
 * Draws the extension lists as one settings-style card group: tonal fill, large corners
 * on the first and last row, small ones between, a 2dp gap. On drag lift, the lifted row
 * and the facing corners of the rows directly above and below it round off via
 * [SettingsCards.detachShape], and rejoin on drop.
 */
class ExtensionCardDecoration : RecyclerView.ItemDecoration() {
    private val shapes = HashMap<Int, MaterialShapeDrawable>()
    private val detachedDrawable = MaterialShapeDrawable()

    private var draggedView: View? = null
    private var draggedPosition: Int = RecyclerView.NO_POSITION
    private var detachFraction: Float = 0f
    private var detachAnim: SpringAnimation? = null

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val d = parent.resources.displayMetrics.density
        val position = parent.getChildAdapterPosition(view)
        outRect.top = ((if (position == 0) FIRST_TOP_DP else GAP_DP) * d).roundToInt()
    }

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val count = parent.adapter?.itemCount ?: return
        val d = parent.resources.displayMetrics.density
        val fill = ColorStateList.valueOf(SettingsCards.fill(parent))
        val activeDragPos = draggedView
            ?.let { parent.getChildAdapterPosition(it) }
            ?.takeIf { it != RecyclerView.NO_POSITION }
            ?: draggedPosition

        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            // A row being dragged carries its own card (see onDragStart).
            if (child === draggedView || child.elevation > 0f) continue

            val first = position == 0
            val last = position == count - 1
            val (topF, bottomF) = neighbourDetachFractions(position, activeDragPos, detachFraction)
            val drawable = if (topF == 0f && bottomF == 0f) {
                shape(parent, first = first, last = last)
            } else {
                detachedDrawable.apply {
                    shapeAppearanceModel = SettingsCards.detachShape(d, first, last, topF, bottomF)
                }
            }
            drawable.fillColor = fill
            drawable.alpha = (child.alpha * 255).roundToInt()
            drawable.setBounds(
                (child.left + child.translationX).roundToInt(),
                (child.top + child.translationY).roundToInt(),
                (child.right + child.translationX).roundToInt(),
                (child.bottom + child.translationY).roundToInt(),
            )
            drawable.draw(c)
        }
    }

    /** Lifts [holder] into its own rounded card and rounds the facing corners of its neighbours. */
    fun onDragStart(parent: RecyclerView, holder: RecyclerView.ViewHolder) {
        detachAnim?.cancel()
        detachAnim = null
        draggedView?.takeIf { it !== holder.itemView }?.let(::resetView)

        val view = holder.itemView
        draggedView = view
        draggedPosition = holder.bindingAdapterPosition

        val d = view.resources.displayMetrics.density
        val count = parent.adapter?.itemCount ?: 1
        val initialShape = SettingsCards.detachShape(
            d,
            first = draggedPosition == 0,
            last = draggedPosition == count - 1,
            topF = 0f,
            bottomF = 0f,
        )
        view.background = MaterialShapeDrawable(initialShape).apply {
            fillColor = ColorStateList.valueOf(SettingsCards.fill(view))
        }

        if (!animatorsEnabled(parent.context)) {
            applyDragFrame(parent, view, 1f)
            return
        }

        detachAnim = SpringAnimation(FloatValueHolder(detachFraction), 1f).apply {
            spring = SpringForce(1f).setDampingRatio(LIFT_DAMPING).setStiffness(STIFFNESS)
            minimumVisibleChange = 0.01f
            addUpdateListener { _, value, _ -> applyDragFrame(parent, view, value) }
            start()
        }
    }

    /** Keeps the rounded facing corners tracking the gap as the dragged card crosses rows. */
    fun onDragMove(parent: RecyclerView, toPosition: Int) {
        if (toPosition != RecyclerView.NO_POSITION) {
            draggedPosition = toPosition
            parent.invalidateItemDecorations()
        }
    }

    /** Rejoins the dropped card and its new neighbours' facing corners back to the merged card. */
    fun onDragEnd(parent: RecyclerView, holder: RecyclerView.ViewHolder) {
        val view = holder.itemView
        if (view !== draggedView) {
            resetView(view)
            return
        }
        val settledPos = holder.bindingAdapterPosition
        if (settledPos != RecyclerView.NO_POSITION) draggedPosition = settledPos

        detachAnim?.cancel()
        detachAnim = null

        fun finish() {
            detachFraction = 0f
            draggedPosition = RecyclerView.NO_POSITION
            draggedView = null
            resetView(view)
            parent.invalidateItemDecorations()
        }

        if (!animatorsEnabled(parent.context) || detachFraction <= 0f) {
            finish()
            return
        }

        detachAnim = SpringAnimation(FloatValueHolder(detachFraction), 0f).apply {
            spring = SpringForce(0f).setDampingRatio(DROP_DAMPING).setStiffness(STIFFNESS)
            minimumVisibleChange = 0.01f
            addUpdateListener { _, value, _ -> applyDragFrame(parent, view, value) }
            addEndListener { _, _, _, _ -> finish() }
            start()
        }
    }

    private fun applyDragFrame(parent: RecyclerView, view: View, rawFraction: Float) {
        val f = rawFraction.coerceIn(0f, 1f)
        detachFraction = f
        val d = view.resources.displayMetrics.density
        val count = parent.adapter?.itemCount ?: 1
        val pos = parent.getChildAdapterPosition(view)
            .takeIf { it != RecyclerView.NO_POSITION }
            ?: draggedPosition
        (view.background as? MaterialShapeDrawable)?.shapeAppearanceModel =
            SettingsCards.detachShape(d, first = pos == 0, last = pos == count - 1, topF = f, bottomF = f)
        view.elevation = LIFT_ELEVATION_DP * d * f
        val scale = 1f + LIFT_SCALE_DELTA * f
        view.scaleX = scale
        view.scaleY = scale
        parent.invalidateItemDecorations()
    }

    private fun resetView(view: View) {
        view.background = null
        view.elevation = 0f
        view.translationZ = 0f
        view.scaleX = 1f
        view.scaleY = 1f
    }

    private fun shape(parent: RecyclerView, first: Boolean, last: Boolean): MaterialShapeDrawable {
        val key = (if (first) 1 else 0) or (if (last) 2 else 0)
        return shapes.getOrPut(key) {
            val d = parent.resources.displayMetrics.density
            val top = (if (first) OUTER_DP else INNER_DP) * d
            val bottom = (if (last) OUTER_DP else INNER_DP) * d
            MaterialShapeDrawable(
                ShapeAppearanceModel.builder()
                    .setTopLeftCornerSize(top).setTopRightCornerSize(top)
                    .setBottomLeftCornerSize(bottom).setBottomRightCornerSize(bottom)
                    .build()
            )
        }
    }

    companion object {
        // Same numbers as the settings cards.
        private const val OUTER_DP = 20f
        private const val INNER_DP = 4f
        private const val GAP_DP = 2f
        private const val FIRST_TOP_DP = 8f
        private const val LIFT_ELEVATION_DP = 8f
        private const val LIFT_SCALE_DELTA = 0.02f
        private const val LIFT_DAMPING = 0.75f
        private const val DROP_DAMPING = 0.80f
        private const val STIFFNESS = 500f
    }
}
