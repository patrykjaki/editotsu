package ani.dantotsu.animethemes

import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import androidx.core.view.ViewCompat
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * Springy M3E [ani.dantotsu.others.ExpressiveChip] audio-only toggle for the theme lists
 * (Themes tab, Themes screen): themes started from there play the .ogg instead of the video.
 */
object ThemeAudioToggle {
    fun bind(chip: Chip) {
        show(chip)
        chip.setOnClickListener {
            val on = !PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
            PrefManager.setVal(PrefName.AnimeThemesAudioOnly, on)
            chip.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            show(chip)
        }
    }

    fun show(chip: Chip) {
        val on = PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
        val ctx = chip.context
        chip.isChecked = on
        val iconAttr = if (on) {
            com.google.android.material.R.attr.colorOnSecondaryContainer
        } else {
            com.google.android.material.R.attr.colorOnSurfaceVariant
        }
        chip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(chip, iconAttr))
        chip.tooltipText = ctx.getString(if (on) R.string.theme_audio_only_on else R.string.theme_audio_only_off)
        ViewCompat.setStateDescription(chip, ctx.getString(if (on) R.string.theme_state_on else R.string.theme_state_off))
    }
}
