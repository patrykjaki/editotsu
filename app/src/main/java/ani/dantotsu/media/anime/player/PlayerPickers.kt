package ani.dantotsu.media.anime.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import androidx.annotation.DrawableRes
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemPlayerLookBinding
import ani.dantotsu.databinding.ItemPlayerSwipesBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.others.showCookie
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Shows the looks as small players that move like the real one; [onChosen] runs for a new one. */
fun PlayerLook.Companion.pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.tiles(
    context, context.getString(R.string.player_look), PlayerLook.entries.size, columns = 2, chosen().ordinal,
    tile = { grid, index ->
        val look = PlayerLook.entries[index]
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

@DrawableRes
private fun PlayerSwipes.icon(right: Boolean) =
    if (volumeBar(right)) R.drawable.ic_round_volume_up_24 else R.drawable.ic_round_brightness_medium_24

/** Shows the choices as phones held sideways; [onChosen] runs for a new one. */
fun PlayerSwipes.Companion.pick(context: Context, onChosen: () -> Unit) = ChoiceSheet.tiles(
    context, context.getString(R.string.player_swipes), PlayerSwipes.entries.size, columns = 2, chosen().ordinal,
    tile = { grid, index ->
        val swipes = PlayerSwipes.entries[index]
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
