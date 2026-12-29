package ani.dantotsu.foryou

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A title the person doesn't want recommended. It is kept on the device only and never changes their list. */
@Serializable
data class NotInterestedTitle(val id: Int, val title: String, val isAnime: Boolean, val addedSec: Long)

/** The titles marked "Not interested", newest first. */
class NotInterested(titles: List<NotInterestedTitle> = emptyList()) {
    val titles: List<NotInterestedTitle> = titles.distinctBy { it.id }.take(LIMIT)
    val ids: Set<Int> get() = titles.mapTo(mutableSetOf()) { it.id }

    fun plus(title: NotInterestedTitle) = NotInterested(listOf(title) + titles.filter { it.id != title.id })

    fun minus(ids: Set<Int>) = NotInterested(titles.filter { it.id !in ids })

    fun encode(): String = json.encodeToString(Saved(VERSION, titles))

    @Serializable
    private data class Saved(val version: Int, val titles: List<NotInterestedTitle> = emptyList())

    companion object {
        const val VERSION = 1
        const val LIMIT = 2000
        private val json = Json { ignoreUnknownKeys = true }

        /** Empty for nothing saved or text that can't be read; fields of a later version are left out. */
        fun decode(text: String?): NotInterested {
            if (text.isNullOrBlank()) return NotInterested()
            return try {
                NotInterested(json.decodeFromString<Saved>(text).titles)
            } catch (_: SerializationException) {
                NotInterested()
            } catch (_: IllegalArgumentException) {
                NotInterested()
            }
        }
    }
}

/** When the saved recommendations are asked for again; between that they are only ranked again on the device. */
object RefreshRule {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /** [ageMs]: null when nothing is saved. [listChanged]: a title was finished or removed since. */
    fun isDue(ageMs: Long?, listChanged: Boolean, pulled: Boolean): Boolean = when {
        ageMs == null || ageMs < 0 -> true
        listChanged -> ageMs > 5 * MINUTE
        pulled -> ageMs > HOUR
        else -> ageMs > 24 * HOUR
    }
}
