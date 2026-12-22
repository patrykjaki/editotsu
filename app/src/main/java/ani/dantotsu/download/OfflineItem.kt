package ani.dantotsu.download

import android.net.Uri
import ani.dantotsu.connections.anilist.cardScoreText
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType

/** One title on the download pages and the local files page. */
data class OfflineItem(
    val title: String,
    val type: String,
    /** " Episodes", " Chapters" or " Volumes": what [total] counts. */
    val unit: String,
    val total: String,
    /** The number on the large card, where [total] may say "aired | total". */
    val totalShort: String = total,
    /** "~" for files that are on no list: there is no progress to show. */
    val progress: String = "~",
    val score: String = "0",
    val isOngoing: Boolean = false,
    val image: Uri? = null,
    val banner: Uri? = null,
    val folderName: String = "",
    val description: String? = null,
    val genres: String? = null,
    val status: String? = null,
    val author: String? = null,
) {
    /** " Episodes", or " Episode" when there is just one. */
    fun unitFor(count: String) = if (count == "1") unit.removeSuffix("s") else unit

    companion object {
        const val EPISODES = " Episodes"
        const val CHAPTERS = " Chapters"
        const val VOLUMES = " Volumes"

        private fun unitOf(type: MediaType) = if (type == MediaType.ANIME) EPISODES else CHAPTERS

        fun of(media: Media, type: MediaType, releasing: String?, image: Uri?, banner: Uri?): OfflineItem {
            val aired = media.anime?.nextAiringEpisode?.toString()
            val total = if (type == MediaType.ANIME) (media.anime?.totalEpisodes ?: "~").toString()
            else (media.manga?.totalChapters ?: "??").toString()
            return OfflineItem(
                title = media.mainName(),
                type = type.asText(),
                unit = unitOf(type),
                total = if (aired != null) "$aired | $total" else total,
                totalShort = aired ?: total,
                progress = (media.userProgress ?: "~").toString(),
                score = cardScoreText(media.userScore, media.meanScore),
                isOngoing = media.status == releasing,
                image = image,
                banner = banner,
            )
        }

        /** A download whose saved details can't be read: only its name is known. */
        fun unreadable(title: String, type: MediaType) =
            OfflineItem(title = title, type = type.asText(), unit = unitOf(type), total = "??")
    }
}
