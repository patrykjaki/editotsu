package ani.dantotsu.media.anime.player

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemPlayerLookBinding
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.others.showCookie
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** How the player looks. [PrefName.PlayerLook] stores the position. */
enum class PlayerLook(
    @param:StringRes val label: Int,
    /** A wavy seekbar, a play button on a changing shape, pills behind the icons and springs ([LivelyControls]). */
    val lively: Boolean,
) {
    MODERN(R.string.player_look_modern, lively = true),
    ORIGINAL(R.string.player_look_original, lively = false);

    companion object {
        fun chosen(): PlayerLook = entries.getOrElse(PrefManager.getVal(PrefName.PlayerLook)) { MODERN }

        /**
         * The look the open player was dressed in. Its buttons, seekbar and springs all go by this, so
         * a change in the settings during playback shows the next time the player opens instead of mixing the two.
         */
        var worn: PlayerLook = MODERN
            private set

        fun wearChosen() {
            worn = chosen()
        }

        /** Shows the looks as small players that move like the real one; [onChosen] runs for a new one. */
        fun pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.tiles(
            context, context.getString(R.string.player_look), entries.size, columns = 2, chosen().ordinal,
            tile = { grid, index ->
                val look = entries[index]
                ItemPlayerLookBinding.inflate(LayoutInflater.from(context), grid, false).run {
                    val color = DarkOverlay.accent(context)
                    lookSeekbar.run {
                        isEnabled = false // only a picture; the tile takes the taps
                        wavy = look.lively
                        setPlayedColor(color)
                        setScrubberColor(color)
                        setDuration(100L)
                        setPosition(60L)
                        playing = true
                    }
                    if (look.lively) {
                        lookPlay.showCookie(true, active = color, idle = color)
                        lookPlay.setColorFilter(DarkOverlay.onAccent(context))
                    } else lookPlay.setColorFilter(Color.WHITE)
                    lookLabel.setText(look.label)
                    root.contentDescription = context.getString(look.label)
                    ChoiceSheet.Tile(root, lookPhone, lookLabel)
                }
            },
        ) { index ->
            PrefManager.setVal(PrefName.PlayerLook, index)
            onChosen()
        }
    }
}
