package ani.dantotsu.others

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * A card's fill, and a tint in the same shape that fades in while a finger or focus is on it.
 * No ripple: on a wide card, or one that opens as it is tapped, the wave races across the text.
 */
internal class TouchTintBackground private constructor(
    private val shapes: List<MaterialShapeDrawable>,
    tint: StateListDrawable,
) : LayerDrawable(arrayOf(shapes.first(), tint)) {

    fun setShape(shape: ShapeAppearanceModel) = shapes.forEach { it.shapeAppearanceModel = shape }

    companion object {
        /** M3's pressed state layer: 10%. */
        private const val TINT_ALPHA = 26
        private const val IN_MS = 90
        private const val OUT_MS = 260

        fun of(view: View, shape: ShapeAppearanceModel, fill: Int, stroke: Int? = null): TouchTintBackground {
            fun layer(color: Int) = MaterialShapeDrawable(shape).apply { fillColor = ColorStateList.valueOf(color) }
            val card = layer(fill).apply {
                if (stroke != null) setStroke(view.resources.displayMetrics.density, stroke)
            }
            val touched = ColorUtils.setAlphaComponent(
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface), TINT_ALPHA,
            )
            val pressed = layer(touched)
            val focused = layer(touched)
            val tint = StateListDrawable().apply {
                setEnterFadeDuration(IN_MS)
                setExitFadeDuration(OUT_MS)
                addState(intArrayOf(android.R.attr.state_pressed), pressed)
                addState(intArrayOf(android.R.attr.state_focused), focused)
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            }
            return TouchTintBackground(listOf(card, pressed, focused), tint)
        }
    }
}
