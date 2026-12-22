package ani.dantotsu.animethemes

import android.view.HapticFeedbackConstants
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewThemeFormatBinding
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The video or audio switch of the theme lists (Themes tab, Themes screen): themes started from
 * there play the video, or only its .ogg.
 */
object ThemeFormatSwitch {
    fun bind(b: ViewThemeFormatBinding) {
        show(b)
        b.root.addOnButtonCheckedListener { group, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val audio = id == R.id.themeFormatAudio
            if (audio == PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)) return@addOnButtonCheckedListener
            PrefManager.setVal(PrefName.AnimeThemesAudioOnly, audio)
            group.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    fun show(b: ViewThemeFormatBinding) {
        val audio = PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
        b.root.check(if (audio) R.id.themeFormatAudio else R.id.themeFormatVideo)
    }
}
