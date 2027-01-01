package ani.dantotsu.media

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * How large the covers are in the grids: lists, search results and "see all" pages. Set by pinching
 * the grid or in the settings. [PrefName.CoverSize] stores the position. [cellDp]: least width of a column.
 */
enum class CoverSize(@param:StringRes val label: Int, private val cellDp: Int) {
    SMALL(R.string.cover_size_small, 90),
    NORMAL(R.string.cover_size_normal, 120),
    LARGE(R.string.cover_size_large, 160);

    fun columns(widthDp: Float): Int = (widthDp / cellDp).toInt().coerceAtLeast(2)

    /** Against the 102dp cover every other place uses. Normal stays exactly that. */
    fun scale(widthDp: Float): Float {
        if (this == NORMAL) return 1f
        val cell = (widthDp - 2 * GRID_SIDE_DP) / columns(widthDp)
        return (cell - GAP_DP) / COVER_DP
    }

    companion object {
        const val COVER_DP = 102
        const val COVER_HEIGHT_DP = 154
        private const val GRID_SIDE_DP = 10
        private const val GAP_DP = 14
        private const val LARGER = 1.25f
        private const val SMALLER = 0.8f

        fun chosen(): CoverSize = entries.getOrElse(PrefManager.getVal(PrefName.CoverSize)) { NORMAL }

        /** The size after a pinch that has reached [factor], or null while it is too short to count. */
        fun CoverSize.after(factor: Float): CoverSize? = when {
            factor >= LARGER -> entries.getOrNull(ordinal + 1)
            factor <= SMALLER -> entries.getOrNull(ordinal - 1)
            else -> null
        }
    }
}
