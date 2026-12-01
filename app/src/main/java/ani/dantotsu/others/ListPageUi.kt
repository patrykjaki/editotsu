package ani.dantotsu.others

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewEmptyStateBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.color.MaterialColors

/**
 * Marks a 48dp M3 icon toggle button active with a tonal container fill (`colorSecondaryContainer`)
 * and `colorOnSecondaryContainer` icon, or quiet (`colorOnSurfaceVariant` on transparent) when off.
 * No alpha hacks and no checkmarks.
 */
fun MaterialButton.setIconToggleSelected(selected: Boolean) {
    val bg = if (selected) {
        MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer)
    } else {
        Color.TRANSPARENT
    }
    val tint = MaterialColors.getColor(
        this,
        if (selected) com.google.android.material.R.attr.colorOnSecondaryContainer
        else com.google.android.material.R.attr.colorOnSurfaceVariant
    )
    backgroundTintList = ColorStateList.valueOf(bg)
    iconTint = ColorStateList.valueOf(tint)
    isSelected = selected
}

/** Wires [R.layout.view_layout_toggle]: shows [grid], then reports each change once. */
fun MaterialButtonToggleGroup.bindLayoutToggle(grid: Boolean, onPick: (grid: Boolean) -> Unit) {
    clearOnButtonCheckedListeners()
    check(if (grid) R.id.layoutGrid else R.id.layoutList)
    addOnButtonCheckedListener { _, id, checked -> if (checked) onPick(id == R.id.layoutGrid) }
}

/** New content in place of old (a layout change, a search state) fades in instead of cutting. */
fun View.fadeInContent() {
    animate().cancel()
    alpha = 0.3f
    animate().alpha(1f).setDuration(200L).start()
}

fun ViewEmptyStateBinding.showEmpty(
    @StringRes messageRes: Int = R.string.nothing_here,
    @DrawableRes iconRes: Int = R.drawable.inbox_empty,
) {
    root.isVisible = true
    emptyIcon.setImageResource(iconRes)
    emptyText.setText(messageRes)
    emptyRetry.isVisible = false
    emptyRetry.setOnClickListener(null)
}

fun ViewEmptyStateBinding.showError(
    @StringRes messageRes: Int,
    onRetry: () -> Unit,
) {
    root.isVisible = true
    emptyIcon.setImageResource(R.drawable.ic_round_refresh_24)
    emptyText.setText(messageRes)
    emptyRetry.isVisible = true
    emptyRetry.setOnClickListener { onRetry() }
}

fun ViewEmptyStateBinding.hide() {
    root.isVisible = false
}
