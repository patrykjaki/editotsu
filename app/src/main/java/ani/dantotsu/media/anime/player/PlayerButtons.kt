package ani.dantotsu.media.anime.player

import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** The player buttons that can be switched off. [name] is saved in [PrefName.PlayerButtons]. */
enum class PlayerButtons(@param:StringRes val label: Int) {
    /** Only an icon on the title; tapping the title opens the list either way. */
    EpisodeList(R.string.player_episode_list),
    WatchParty(R.string.watch_party),
    Speed(R.string.speed),
    Lock(R.string.player_cd_lock),
    VideoInfo(R.string.player_video_info),
    Audio(R.string.player_cd_audio),
    SleepTimer(R.string.sleep_timer),
    Screenshot(R.string.player_cd_screenshot),
    AutoSkip(R.string.auto_skip_op_ed),
    Scaling(R.string.player_cd_scaling);

    val shown: Boolean get() = name in PrefManager.getVal<Set<String>>(PrefName.PlayerButtons)

    companion object {
        /** The ones this player has; a computer's has nothing to lock. */
        var offered: List<PlayerButtons> = entries
    }
}
