package ani.dantotsu.others

import android.view.View
import androidx.annotation.OptIn
import androidx.core.view.isVisible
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
@OptIn(ExperimentalBadgeUtils::class)
fun View.showBadge(count: Int, iconDp: Int? = null) {
    val shown = getTag(R.id.number_badge) as? BadgeDrawable
    if (count <= 0) {
        shown?.isVisible = false
        return
    }
    val badge = shown ?: BadgeDrawable.create(context).also { new ->
        setTag(R.id.number_badge, new)
        val offsetX = new.horizontalOffsetWithText
        val offsetY = new.verticalOffsetWithText
        fun place() {
            val icon = iconDp?.let { it * resources.displayMetrics.density }
            new.horizontalOffsetWithText = offsetX + if (icon == null) 0 else ((width - icon) / 2).toInt()
            new.verticalOffsetWithText = offsetY + if (icon == null) 0 else ((height - icon) / 2).toInt()
            BadgeUtils.setBadgeDrawableBounds(new, this, null)
        }
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
        overlay.add(new)
        if (width > 0) place()
    }
    badge.number = count
    badge.isVisible = true
}
