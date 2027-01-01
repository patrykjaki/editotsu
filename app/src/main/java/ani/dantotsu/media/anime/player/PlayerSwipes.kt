package ani.dantotsu.media.anime.player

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
    @param:StringRes val shortLabel: Int,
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

    companion object {
        fun chosen(): PlayerSwipes = entries.getOrElse(PrefManager.getVal(PrefName.PlayerSwipes)) { BRIGHTNESS_VOLUME }
    }
}

/** How much faster the video plays while it is held; [PrefName.HoldSpeed] stores the position. */
val HOLD_SPEEDS = listOf(1.5f, 2f, 2.5f, 3f)

fun holdSpeed(): Float = HOLD_SPEEDS.getOrElse(PrefManager.getVal(PrefName.HoldSpeed)) { 2f }
