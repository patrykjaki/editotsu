package ani.dantotsu.media.anime

import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.settings.saving.PrefManager

/** How far into an episode one is, kept on this device. */
object EpisodeProgress {
    /** 0 to 1, or null when it was never started. */
    fun share(mediaId: Int, episode: String): Float? {
        fun Float.clean() = if (this % 1 == 0f) toInt().toString() else toString()
        val number = (MediaNameAdapter.findChapterNumber(episode) ?: MediaNameAdapter.findEpisodeNumber(episode))?.clean()
        fun saved(end: String) = PrefManager.getNullableCustomVal("${mediaId}_$episode$end", null, Long::class.java)
            ?: number?.let { PrefManager.getNullableCustomVal("${mediaId}_$it$end", null, Long::class.java) }
        val at = saved("") ?: return null
        val length = saved("_max")?.takeIf { it > 0L } ?: return null
        return (at.toFloat() / length).coerceIn(0f, 1f)
    }
}

/** Which episode comes next: the Continue card, the player and the page all ask here. */
object ContinueEpisode {
    /**
     * The key in [episodes] of the one to go on with, or null when all are seen. [progress] is the one on the list, [last] the episode
     * that was opened last on this device. One that is watched for more than [enough], as [share] tells, counts as seen.
     */
    fun find(episodes: Map<String, Episode>, progress: Int?, last: String?, enough: Float, share: (String) -> Float?): String? {
        if (episodes.isEmpty()) return null
        fun numberOf(key: String) = MediaNameAdapter.findEpisodeNumber(key)
        fun ownNumberOf(key: String) = episodes[key]?.number?.let { MediaNameAdapter.findEpisodeNumber(it) }
        val opened = last?.let { MediaNameAdapter.findEpisodeNumber(it)?.toInt() ?: it.toIntOrNull() } ?: 1
        val newest = episodes.keys.maxOf { numberOf(it) ?: ownNumberOf(it) ?: 0f }
        if (progress != null && progress >= newest && progress >= opened) return null
        val wanted = maxOf((progress ?: 0) + 1, opened)
        val keys = episodes.keys.toList()
        val found = keys.find { numberOf(it) == wanted.toFloat() || ownNumberOf(it) == wanted.toFloat() } ?: keys.getOrNull(wanted - 1) ?: return null
        return if ((share(found) ?: 0f) > enough) keys.getOrNull(keys.indexOf(found) + 1) else found
    }
}
