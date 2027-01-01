package ani.dantotsu.media

import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The corners of covers. Layouts read them from the theme (coverCorner, and coverCornerSmall for the
 * cover inside a card), where [overlay] sets them, so every screen follows.
 * [PrefName.CoverShape] stores the position.
 */
enum class CoverShape(@param:StringRes val label: Int, @param:StyleRes val overlay: Int, val cornerDp: Float) {
    ROUND(R.string.cover_shape_round, R.style.ThemeOverlay_Dantotsu_CoverRound, 24f),
    SOFT(R.string.cover_shape_soft, R.style.ThemeOverlay_Dantotsu_CoverSoft, 16f),
    SQUARE(R.string.cover_shape_square, R.style.ThemeOverlay_Dantotsu_CoverSquare, 4f);

    companion object {
        fun chosen(): CoverShape = entries.getOrElse(PrefManager.getVal(PrefName.CoverShape)) { SOFT }
    }
}
