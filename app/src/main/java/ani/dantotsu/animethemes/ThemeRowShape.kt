package ani.dantotsu.animethemes

import android.view.View
import ani.dantotsu.others.TouchTintBackground
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * Grouped theme rows (Themes tab, Themes screen): one card split by thin gaps, large
 * corners on the first and last row, rounded inner corners so the rows read as one card.
 */
object ThemeRowShape {
    private const val OUTER_DP = 16f
    private const val INNER_DP = 4f

    /** [active]: the row of the loaded song, tinted like any other selected item. */
    fun apply(view: View, first: Boolean, last: Boolean, active: Boolean = false) {
        val d = view.resources.displayMetrics.density
        val top = (if (first) OUTER_DP else INNER_DP) * d
        val bottom = (if (last) OUTER_DP else INNER_DP) * d
        val model = ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(top).setTopRightCornerSize(top)
            .setBottomLeftCornerSize(bottom).setBottomRightCornerSize(bottom)
            .build()
        val fill = MaterialColors.getColor(
            view,
            if (active) com.google.android.material.R.attr.colorSecondaryContainer
            else com.google.android.material.R.attr.colorSurfaceContainerHigh,
        )
        view.background = TouchTintBackground.of(view, model, fill)
        view.clipToOutline = true
    }
}
