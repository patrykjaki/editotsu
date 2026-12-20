package ani.dantotsu.animethemes

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.HapticFeedbackConstants
import androidx.core.view.ViewCompat
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.button.MaterialButton

/**
 * Labeled M3E audio-only toggle pill for the theme lists (Themes tab, Themes screen):
 * themes started from there play the .ogg instead of the video.
 */
object ThemeAudioToggle {
    fun bind(button: MaterialButton) {
        show(button)
        button.setOnClickListener {
            val on = !PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
            PrefManager.setVal(PrefName.AnimeThemesAudioOnly, on)
            button.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            show(button)
        }
    }

    fun show(button: MaterialButton) {
        val on = PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
        val ctx = button.context
        val density = ctx.resources.displayMetrics.density
        val fg: Int
        if (on) {
            button.backgroundTintList = ColorStateList.valueOf(
                ctx.getThemeColor(com.google.android.material.R.attr.colorSecondaryContainer)
            )
            button.strokeWidth = 0
            fg = ctx.getThemeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            button.strokeWidth = (1 * density).toInt().coerceAtLeast(1)
            button.strokeColor = ColorStateList.valueOf(
                ctx.getThemeColor(com.google.android.material.R.attr.colorOutlineVariant)
            )
            fg = ctx.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
        }
        button.setTextColor(fg)
        button.iconTint = ColorStateList.valueOf(fg)
        button.isSelected = on
        button.tooltipText = ctx.getString(if (on) R.string.theme_audio_only_on else R.string.theme_audio_only_off)
        ViewCompat.setStateDescription(button, ctx.getString(if (on) R.string.theme_state_on else R.string.theme_state_off))
    }
}
