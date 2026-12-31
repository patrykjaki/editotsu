package ani.dantotsu.media.anime.player

import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.getThemeColor
import ani.dantotsu.databinding.ItemPlayerSwipesBinding
import androidx.annotation.DrawableRes
import android.view.LayoutInflater
import android.content.res.ColorStateList
import android.content.Context
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * What swiping up and down changes on each half of the player. [PrefName.PlayerSwipes] stores the position.
 * The bar appears across from the finger, and the texts and pictures show where the bars are.
 */
enum class PlayerSwipes(
    @param:StringRes val label: Int,
    @param:StringRes private val shortLabel: Int,
    private val volumeLeft: Boolean,
    private val volumeRight: Boolean,
) {
    BRIGHTNESS_VOLUME(R.string.player_swipes_volume_brightness, R.string.player_swipes_short_volume_brightness, volumeLeft = false, volumeRight = true),
    VOLUME_BRIGHTNESS(R.string.player_swipes_brightness_volume, R.string.player_swipes_short_brightness_volume, volumeLeft = true, volumeRight = false),
    VOLUME(R.string.player_swipes_volume, R.string.player_swipes_short_volume, volumeLeft = true, volumeRight = true),
    BRIGHTNESS(R.string.player_swipes_brightness, R.string.player_swipes_short_brightness, volumeLeft = false, volumeRight = false);

    /** Whether the right or the left side changes the volume; the brightness otherwise. */
    fun changesVolume(right: Boolean) = if (right) volumeRight else volumeLeft

    /** Whether the bar on the right or the left side is the volume's: the other half moves it. */
    fun volumeBar(right: Boolean) = changesVolume(!right)

    @DrawableRes
    private fun icon(right: Boolean) =
        if (volumeBar(right)) R.drawable.ic_round_volume_up_24 else R.drawable.ic_round_brightness_medium_24

    companion object {
        fun chosen(): PlayerSwipes = entries.getOrElse(PrefManager.getVal(PrefName.PlayerSwipes)) { BRIGHTNESS_VOLUME }

        /** Shows the choices as phones held sideways; [onChosen] runs for a new one. */
        fun pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.tiles(
            context, context.getString(R.string.player_swipes), entries.size, columns = 2, chosen().ordinal,
            tile = { grid, index ->
                val swipes = entries[index]
                ItemPlayerSwipesBinding.inflate(LayoutInflater.from(context), grid, false).run {
                    swipesLeft.setImageResource(swipes.icon(right = false))
                    swipesRight.setImageResource(swipes.icon(right = true))
                    swipesLabel.setText(swipes.shortLabel)
                    root.contentDescription = context.getString(swipes.label)
                    val plain = swipesPhone.cardBackgroundColor
                    ChoiceSheet.Tile(root, swipesPhone, swipesLabel) { on ->
                        if (on) swipesPhone.setCardBackgroundColor(context.getThemeColor(com.google.android.material.R.attr.colorSecondaryContainer))
                        else swipesPhone.setCardBackgroundColor(plain)
                        val color = ColorStateList.valueOf(context.getThemeColor(
                            if (on) com.google.android.material.R.attr.colorOnSecondaryContainer
                            else com.google.android.material.R.attr.colorOnSurfaceVariant
                        ))
                        swipesLeft.imageTintList = color
                        swipesRight.imageTintList = color
                    }
                }
            },
        ) { index ->
            PrefManager.setVal(PrefName.PlayerSwipes, index)
            onChosen()
        }
    }
}

/** How much faster the video plays while it is held; [PrefName.HoldSpeed] stores the position. */
val HOLD_SPEEDS = listOf(1.5f, 2f, 2.5f, 3f)

fun holdSpeed(): Float = HOLD_SPEEDS.getOrElse(PrefManager.getVal(PrefName.HoldSpeed)) { 2f }
