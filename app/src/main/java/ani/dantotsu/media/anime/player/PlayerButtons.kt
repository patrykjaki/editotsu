package ani.dantotsu.media.anime.player

import ani.dantotsu.others.showCookie
import ani.dantotsu.others.DarkOverlay
import android.widget.ImageButton
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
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
    /** Only an icon on the title; tapping the title opens the list either way. */
    EpisodeList(R.id.exo_ep_sel, R.string.player_episode_list),
    WatchParty(R.id.exo_watch_party, R.string.watch_party),
    Speed(androidx.media3.ui.R.id.exo_playback_speed, R.string.speed),
    Lock(R.id.exo_lock, R.string.player_cd_lock),
    VideoInfo(R.id.exo_video_info, R.string.player_video_info),
    Audio(R.id.exo_audio, R.string.player_cd_audio),
    SleepTimer(R.id.exo_sleep_timer, R.string.sleep_timer),
    Screenshot(R.id.exo_screenshot, R.string.player_cd_screenshot),
    AutoSkip(R.id.exo_skip_op_ed, R.string.auto_skip_op_ed),
    Scaling(R.id.exo_screen, R.string.player_cd_scaling);

    val shown: Boolean get() = name in PrefManager.getVal<Set<String>>(PrefName.PlayerButtons)

    companion object {
        /** The circle of the play button turns into a cookie while the video plays. */
        fun showPlaying(play: ImageButton, playing: Boolean) {
            if (!PlayerLook.worn.lively) return
            (play.parent as? MaterialCardView)?.run {
                setCardBackgroundColor(Color.TRANSPARENT)
                strokeWidth = 0
            }
            val color = DarkOverlay.accent(play.context)
            play.imageTintList = ColorStateList.valueOf(DarkOverlay.onAccent(play.context))
            play.showCookie(playing, active = color, idle = color)
        }

        /** The dot between the title and the video info, only while both are there. */
        fun showInfoDot(controls: View) {
            fun says(@IdRes id: Int) = controls.findViewById<TextView>(id)?.let { it.isVisible && it.text.isNotEmpty() } == true
            controls.findViewById<View>(R.id.exo_video_info_sep)?.isVisible =
                says(R.id.exo_anime_title) && says(R.id.exo_video_info)
        }

        /** Shows or hides the buttons [changed] is true for, and the centre ones with or without their circle. */
        fun apply(controls: View, changed: (PlayerButtons) -> Boolean = { true }) {
            entries.forEach { button ->
                val view = controls.findViewById<View>(button.id) ?: return@forEach
                if (button == EpisodeList) {
                    if (!button.shown) {
                        view.background = null
                        view.setPadding(0, 0, 0, 0)
                    }
                    return@forEach
                }
                if (!changed(button)) return@forEach
                // Auto skip needs times to skip and audio more than one track, so they are only ever hidden here.
                if (!button.shown) view.isVisible = false else if (button != AutoSkip && button != Audio) view.isVisible = true
            }
            showInfoDot(controls)
            if (PrefManager.getVal(PrefName.PlayerButtonBackgrounds)) return
            controls.findViewById<ViewGroup>(R.id.exo_center_cont)?.children
                ?.filterIsInstance<MaterialCardView>()?.forEach {
                    it.setCardBackgroundColor(Color.TRANSPARENT)
                    it.strokeWidth = 0
                }
        }
    }
}
