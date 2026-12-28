package ani.dantotsu.media

import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemCoverShapeBinding
import ani.dantotsu.loadImage
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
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
            val tiles = ArrayList<ItemCoverShapeBinding>()
            ChoiceSheet.tiles(
                activity, activity.getString(R.string.cover_shape), entries.size, columns = entries.size, chosen().ordinal,
                tile = { grid, index ->
                    val shape = entries[index]
                    ItemCoverShapeBinding.inflate(LayoutInflater.from(activity), grid, false).run {
                        tiles += this
                        coverShapeCard.radius = shape.cornerDp.px.toFloat()
                        coverShapeLabel.setText(shape.label)
                        root.contentDescription = activity.getString(shape.label)
                        ChoiceSheet.Tile(root, coverShapeCard, coverShapeLabel)
                    }
                },
            ) { index ->
                PrefManager.setVal(PrefName.CoverShape, index)
                onChosen()
            }
            activity.lifecycleScope.launch {
                val cover = withContext(Dispatchers.IO) { sampleCover() } ?: return@launch
                tiles.forEach { it.coverShapeImage.loadImage(cover) }
            }
        }

        private suspend fun sampleCover(): String? =
            Anilist.query.loadHomePageCacheStale()?.values?.firstNotNullOfOrNull { row -> row.firstNotNullOfOrNull { it.cover } }
                ?: tryWithSuspend(snackbar = false) { Anilist.query.getMedia(EXAMPLE_ID)?.cover }

        /** Frieren, for a new user whose Home is still empty. */
        private const val EXAMPLE_ID = 154587
    }
}
