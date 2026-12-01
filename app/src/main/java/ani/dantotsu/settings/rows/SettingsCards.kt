package ani.dantotsu.settings.rows

import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

/**
 * Settings sections are grouped cards: one rounded card per section, rows 2dp apart, big
 * corners on the first and last row and small ones between (same shape as the AnimeThemes
 * list). The fill is the theme's surfaceVariant, so every app theme, Material You and the
 * custom colour tint the cards.
 */
internal object SettingsCards {
    private const val OUTER_DP = 20f
    private const val INNER_DP = 4f
    private const val SIDE_DP = 16
    private const val GAP_DP = 2

    /** Cards on a sheet are a step lighter, the sheet itself is already lifted off the page. */
    fun fill(view: View, onSheet: Boolean = false) = MaterialColors.getColor(
        view,
        if (onSheet) com.google.android.material.R.attr.colorSurfaceContainerHighest
        else com.google.android.material.R.attr.colorSurfaceContainerHigh,
    )

    /** Card background and ripple for one row at its place in the section; [fillColor] replaces the card fill (selected option). */
    fun apply(view: View, first: Boolean, last: Boolean, topMarginDp: Int = 0, fillColor: Int? = null, onSheet: Boolean = false) {
        val shape = shape(view, first, last)
        val color = fillColor ?: fill(view, onSheet)
        val content = MaterialShapeDrawable(shape).apply { setFillColor(ColorStateList.valueOf(color)) }
        val mask = MaterialShapeDrawable(shape).apply { setFillColor(ColorStateList.valueOf(0xFFFFFFFF.toInt())) }
        val ripple = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorControlHighlight)
        view.background = RippleDrawable(ColorStateList.valueOf(ripple), content, mask)
        margins(view, top = if (first) topMarginDp else GAP_DP)
    }

    /** Interpolated corner shape from merged section row ([topF]/[bottomF] = 0) to detached card (1). */
    fun detachShape(density: Float, first: Boolean, last: Boolean, topF: Float, bottomF: Float): ShapeAppearanceModel {
        fun corner(outer: Boolean, f: Float) =
            if (outer) OUTER_DP * density
            else (INNER_DP + (OUTER_DP - INNER_DP) * f).coerceIn(0f, OUTER_DP) * density
        val top = corner(first, topF)
        val bottom = corner(last, bottomF)
        return ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(top).setTopRightCornerSize(top)
            .setBottomLeftCornerSize(bottom).setBottomRightCornerSize(bottom)
            .build()
    }

    /** Rounds a card row's top or bottom corners from their place in the section ([f] 0) to a card of its own (1). */
    fun detach(view: View, first: Boolean, last: Boolean, topF: Float, bottomF: Float) {
        val shape = detachShape(view.resources.displayMetrics.density, first, last, topF, bottomF)
        val background = view.background as? RippleDrawable ?: return
        for (i in 0 until background.numberOfLayers) {
            (background.getDrawable(i) as? MaterialShapeDrawable)?.shapeAppearanceModel = shape
        }
    }

    /** A MaterialButton row (the avatar sheet's shortcuts): same card shape, fill and margins via the button's own shape and tint. */
    fun applyToButton(button: MaterialButton, first: Boolean, last: Boolean, topMarginDp: Int = 0) {
        button.shapeAppearanceModel = shape(button, first, last)
        button.backgroundTintList = ColorStateList.valueOf(fill(button, onSheet = true))
        margins(button, top = if (first) topMarginDp else GAP_DP)
    }

    private fun shape(view: View, first: Boolean, last: Boolean): ShapeAppearanceModel {
        val d = view.resources.displayMetrics.density
        val big = OUTER_DP * d
        val small = INNER_DP * d
        return ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(if (first) big else small)
            .setTopRightCornerSize(if (first) big else small)
            .setBottomLeftCornerSize(if (last) big else small)
            .setBottomRightCornerSize(if (last) big else small)
            .build()
    }

    /** Custom rows that are already a card (storage) get the same fill and side margins. */
    fun applyToCard(card: MaterialCardView) {
        card.setCardBackgroundColor(fill(card))
        card.radius = OUTER_DP * card.resources.displayMetrics.density
        card.strokeWidth = 0
        margins(card, top = 8)
    }

    private fun margins(view: View, top: Int) {
        val d = view.resources.displayMetrics.density
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val side = (SIDE_DP * d).toInt()
        val t = (top * d).toInt()
        if (lp.marginStart != side || lp.marginEnd != side || lp.topMargin != t || lp.bottomMargin != 0) {
            lp.marginStart = side
            lp.marginEnd = side
            lp.topMargin = t
            lp.bottomMargin = 0
            view.layoutParams = lp
        }
    }

    /** True when [item] is drawn as part of a section card. */
    fun isCardRow(item: ScreenItem?) = item is ScreenItem.More ||
        item is ScreenItem.RowItem && (item.row.kind as? Kind.Custom)?.inSection != false

    /** True when [item] is a custom row drawn as its own card (accounts). */
    fun isStandaloneCard(item: ScreenItem?) =
        item is ScreenItem.RowItem && (item.row.kind as? Kind.Custom)?.inSection == false
}
