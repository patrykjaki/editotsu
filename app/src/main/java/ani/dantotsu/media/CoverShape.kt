package ani.dantotsu.media

import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemCoverShapeBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.others.addTile
import ani.dantotsu.others.tileGrid
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

        /** Shows the shapes on a cover from Home; [onChosen] runs for a new one. */
        fun pick(activity: ComponentActivity, onChosen: () -> Unit) {
            val current = chosen()
            val grid = tileGrid(activity, columns = entries.size)
            var close = {}
            val tiles = entries.map { shape ->
                ItemCoverShapeBinding.inflate(LayoutInflater.from(activity), grid, false).apply {
                    val on = shape == current
                    grid.addTile(root)
                    coverShapeCard.radius = shape.cornerDp.px.toFloat()
                    coverShapeCard.strokeWidth = if (on) 3f.px else 0
                    coverShapeLabel.setText(shape.label)
                    if (on) coverShapeLabel.setTextColor(activity.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                    root.isSelected = on
                    root.contentDescription = activity.getString(shape.label)
                    root.setOnClickListener {
                        close()
                        if (!on) {
                            PrefManager.setVal(PrefName.CoverShape, shape.ordinal)
                            onChosen()
                        }
                    }
                }
            }
            val sheet = ChoiceSheet.custom(activity, activity.getString(R.string.cover_shape), note = null, grid, onReset = null, onClose = {})
            close = { sheet?.dismiss() }
            activity.lifecycleScope.launch {
                val cover = withContext(Dispatchers.IO) { sampleCover() } ?: return@launch
                tiles.forEach { it.coverShapeImage.loadImage(cover) }
            }
        }

        private fun sampleCover(): String? =
            Anilist.query.loadHomePageCacheStale()?.values?.firstNotNullOfOrNull { row -> row.firstNotNullOfOrNull { it.cover } }
    }
}
