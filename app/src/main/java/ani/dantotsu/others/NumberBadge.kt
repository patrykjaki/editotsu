package ani.dantotsu.others

import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import ani.dantotsu.R
import com.google.android.material.badge.BadgeDrawable
import com.google.android.material.badge.BadgeUtils
import com.google.android.material.badge.ExperimentalBadgeUtils

/**
 * How many wait behind an icon: Material's own badge on the icon's top right corner, "99+" at most.
 * A count after a word is not a badge, see [labelWithCount].
 *
 * [iconDp] is the size of the icon when it is drawn in the middle of a larger view (a button, a
 * round container); null when the view is the icon itself. Not for a single-line text button: that
 * one scrolls its label sideways, and the badge with it. Not for a clipped card: it cuts "99+".
 */
fun View.showBadge(count: Int, iconDp: Int? = null) = badge(count > 0, iconDp) { it.number = count }

/** Something waits, on a picture: a number would cover the face. */
fun View.showDot(shown: Boolean, iconDp: Int? = null) = badge(shown, iconDp) { it.clearNumber() }

@OptIn(ExperimentalBadgeUtils::class)
private fun View.badge(shown: Boolean, iconDp: Int?, fill: (BadgeDrawable) -> Unit) {
    val old = getTag(R.id.number_badge) as? BadgeDrawable
    if (!shown) {
        old?.isVisible = false
        return
    }
    val badge = old ?: BadgeDrawable.create(context).also { new ->
        setTag(R.id.number_badge, new)
        val (numberX, numberY) = new.horizontalOffsetWithText to new.verticalOffsetWithText
        val (dotX, dotY) = new.horizontalOffsetWithoutText to new.verticalOffsetWithoutText
        fun place() {
            // it stands out over the icon, and over the view when the icon fills it
            (parent as? ViewGroup)?.clipChildren = false
            val icon = iconDp?.let { it * resources.displayMetrics.density }
            val x = if (icon == null) 0 else ((width - icon) / 2).toInt()
            val y = if (icon == null) 0 else ((height - icon) / 2).toInt()
            new.horizontalOffsetWithText = numberX + x
            new.verticalOffsetWithText = numberY + y
            new.horizontalOffsetWithoutText = dotX + x
            new.verticalOffsetWithoutText = dotY + y
            BadgeUtils.setBadgeDrawableBounds(new, this, null)
        }
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
        overlay.add(new)
        if (width > 0) place()
    }
    fill(badge)
    badge.isVisible = true
}
