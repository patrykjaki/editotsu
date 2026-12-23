package ani.dantotsu.media

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Whether episodes and chapters start with the newest: as chosen on a title's page, or [PrefName.NewestFirst]. */
object EpisodeOrder {
    private fun key(mediaId: Int) = "EpisodeOrder-$mediaId"

    fun choose(mediaId: Int, newestFirst: Boolean) = PrefManager.setCustomVal(key(mediaId), if (newestFirst) NEWEST else OLDEST)

    /**
     * [saved] is what the title had before its choice was kept on its own. It counts only the first time:
     * from then on it also holds the setting's order, which must not stick to the title.
     */
    fun of(mediaId: Int, saved: Boolean): Boolean {
        val chosen = PrefManager.getCustomVal(key(mediaId), "").ifEmpty {
            firstChoice(saved).also { PrefManager.setCustomVal(key(mediaId), it) }
        }
        return resolve(chosen, PrefManager.getVal(PrefName.NewestFirst))
    }

    fun firstChoice(saved: Boolean) = if (saved) NEWEST else SETTING

    fun resolve(chosen: String, newestFirst: Boolean) = when (chosen) {
        NEWEST -> true
        OLDEST -> false
        else -> newestFirst
    }

    const val NEWEST = "newest"
    const val OLDEST = "oldest"
    const val SETTING = "setting"
}
