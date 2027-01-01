package ani.dantotsu.media

import android.widget.TextView
import ani.dantotsu.R
import ani.dantotsu.getThemeDimension

/** The shape and spacing of the count badge: a tab in the corner of the cover, or [floating] inside it. */
internal fun styleCoverCount(badge: TextView, floating: Boolean) {
    val dp = badge.resources.displayMetrics.density
    badge.setBackgroundResource(if (floating) R.drawable.cover_new_bg else R.drawable.cover_count_bg)
    // the tab's text keeps clear of the cover's corner, which can be round
    val start = if (floating) 6 * dp else badge.context.getThemeDimension(R.attr.coverCountInset, 8)
    badge.setPaddingRelative(start.toInt(), 0, ((if (floating) 6 else 12) * dp).toInt(), 0)
}
