package ani.dantotsu.media.anime.player

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.core.view.children
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.others.showCookie
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.card.MaterialCardView

@get:IdRes
private val PlayerButtons.id: Int
    get() = when (this) {
        PlayerButtons.EpisodeList -> R.id.exo_ep_sel
        PlayerButtons.WatchParty -> R.id.exo_watch_party
        PlayerButtons.Speed -> androidx.media3.ui.R.id.exo_playback_speed
        PlayerButtons.Lock -> R.id.exo_lock
        PlayerButtons.VideoInfo -> R.id.exo_video_info
        PlayerButtons.Audio -> R.id.exo_audio
        PlayerButtons.SleepTimer -> R.id.exo_sleep_timer
        PlayerButtons.Screenshot -> R.id.exo_screenshot
        PlayerButtons.AutoSkip -> R.id.exo_skip_op_ed
        PlayerButtons.Scaling -> R.id.exo_screen
    }

/** The circle of the play button turns into a cookie while the video plays. */
fun PlayerButtons.Companion.showPlaying(play: ImageButton, playing: Boolean) {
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
fun PlayerButtons.Companion.showInfoDot(controls: View) {
    fun says(@IdRes id: Int) = controls.findViewById<TextView>(id)?.let { it.isVisible && it.text.isNotEmpty() } == true
    controls.findViewById<View>(R.id.exo_video_info_sep)?.isVisible =
        says(R.id.exo_anime_title) && says(R.id.exo_video_info)
}

/** Shows or hides the buttons [changed] is true for, and the centre ones with or without their circle. */
fun PlayerButtons.Companion.apply(controls: View, changed: (PlayerButtons) -> Boolean = { true }) {
    PlayerButtons.entries.forEach { button ->
        val view = controls.findViewById<View>(button.id) ?: return@forEach
        if (button == PlayerButtons.EpisodeList) {
            if (!button.shown) {
                view.background = null
                view.setPadding(0, 0, 0, 0)
            }
            return@forEach
        }
        if (!changed(button)) return@forEach
        // Auto skip needs times to skip and audio more than one track, so they are only ever hidden here.
        if (!button.shown) view.isVisible = false else if (button != PlayerButtons.AutoSkip && button != PlayerButtons.Audio) view.isVisible = true
    }
    showInfoDot(controls)
    if (PrefManager.getVal(PrefName.PlayerButtonBackgrounds)) return
    controls.findViewById<ViewGroup>(R.id.exo_center_cont)?.children
        ?.filterIsInstance<MaterialCardView>()?.forEach {
            it.setCardBackgroundColor(Color.TRANSPARENT)
            it.strokeWidth = 0
        }
}
