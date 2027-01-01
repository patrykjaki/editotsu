package ani.dantotsu.media

import android.view.LayoutInflater
import androidx.activity.ComponentActivity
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

/** Shows the shapes on a cover from Home; [onChosen] runs for a new one. */
fun CoverShape.Companion.pick(activity: ComponentActivity, onChosen: () -> Unit) {
    val tiles = ArrayList<ItemCoverShapeBinding>()
    ChoiceSheet.tiles(
        activity, activity.getString(R.string.cover_shape), CoverShape.entries.size, columns = CoverShape.entries.size, chosen().ordinal,
        tile = { grid, index ->
            val shape = CoverShape.entries[index]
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
