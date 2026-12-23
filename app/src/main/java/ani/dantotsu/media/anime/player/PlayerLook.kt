package ani.dantotsu.media.anime.player

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemPlayerLookBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.others.showCookie
import ani.dantotsu.px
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

        /** Shows the looks as small players that move like the real one; [onChosen] runs for a new one. */
        fun pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.tiles(
            context, context.getString(R.string.player_look), entries.size, columns = 2, chosen().ordinal,
            tile = { grid, index, on ->
                val look = entries[index]
                ItemPlayerLookBinding.inflate(LayoutInflater.from(context), grid, false).run {
                    val color = DarkOverlay.accent(context)
                    lookPhone.strokeWidth = if (on) 3f.px else 0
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
                    if (on) lookLabel.setTextColor(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                    root.contentDescription = context.getString(look.label)
                    root
                }
            },
        ) { index ->
            PrefManager.setVal(PrefName.PlayerLook, index)
            onChosen()
        }
    }
}
