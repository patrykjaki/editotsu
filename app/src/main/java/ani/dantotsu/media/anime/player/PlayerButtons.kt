package ani.dantotsu.media.anime.player

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.view.children
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.card.MaterialCardView

/** The player buttons that can be switched off. [name] is saved in [PrefName.PlayerButtons]. */
enum class PlayerButtons(@param:IdRes private val id: Int, @param:StringRes val label: Int) {
    SleepTimer(R.id.exo_sleep_timer, R.string.sleep_timer),
    Screenshot(R.id.exo_screenshot, R.string.player_cd_screenshot),
    AutoSkip(R.id.exo_skip_op_ed, R.string.auto_skip_op_ed),
    Scaling(R.id.exo_screen, R.string.player_cd_scaling);

    val shown: Boolean get() = name in PrefManager.getVal<Set<String>>(PrefName.PlayerButtons)

    companion object {
        /** Shows the chosen buttons, and the centre ones with or without their circle. */
        fun apply(controls: View) {
            entries.forEach { button ->
                val view = controls.findViewById<View>(button.id) ?: return@forEach
                // Auto skip also needs times to skip, so it is only ever hidden here.
                if (!button.shown) view.isVisible = false else if (button != AutoSkip) view.isVisible = true
            }
            if (PrefManager.getVal(PrefName.PlayerButtonBackgrounds)) return
            controls.findViewById<ViewGroup>(R.id.exo_center_cont)?.children
                ?.filterIsInstance<MaterialCardView>()?.forEach {
                    it.setCardBackgroundColor(Color.TRANSPARENT)
                    it.strokeWidth = 0
                }
        }
    }
}
