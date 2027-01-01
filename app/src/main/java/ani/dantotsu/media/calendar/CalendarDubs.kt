package ani.dantotsu.media.calendar

import ani.dantotsu.media.Media
import ani.dantotsu.client
import ani.dantotsu.Mapper
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

private const val DUB_FEED_URL =
    "https://raw.githubusercontent.com/RockinChaos/AniSchedule/master/readable/dub-episode-feed-readable.json"

/** The feed can identify a show by either catalogue's id. */
class CalendarDubs(private val anilist: Set<Int>, private val mal: Set<Int>) {
    fun contains(media: Media, rescueMode: Boolean = false): Boolean =
        (if (rescueMode) media.id in mal else media.id in anilist) || media.idMAL?.let(mal::contains) == true

    companion object {
        suspend fun load(): CalendarDubs? {
            val items = Mapper.json.decodeFromString<List<DubEpisodeFeedItem>>(client.get(DUB_FEED_URL).text)
            if (items.isEmpty()) return null
            return CalendarDubs(items.mapNotNull { it.id }.toSet(), items.mapNotNull { it.idMal }.toSet())
        }
    }
}

@Serializable
private data class DubEpisodeFeedItem(
    @SerialName("id") val id: Int? = null,
    @SerialName("idMal") val idMal: Int? = null,
)
