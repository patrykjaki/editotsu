package ani.dantotsu.sections

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** A row of Home someone made: the titles of a [search], or of the custom list called [list]. */
@Serializable
data class OwnRow(
    /** Which row it is, next to the numbers of the rows that come with the app. */
    val id: Int,
    val name: String,
    val anime: Boolean,
    /** How many of the app's own rows are above it. */
    val place: Int = Int.MAX_VALUE,
    val search: RowSearch? = null,
    val list: String? = null,
)

/** The filters of a search, as the search page has them. */
@Serializable
data class RowSearch(
    val text: String? = null,
    val sort: String? = null,
    val genres: List<String> = emptyList(),
    @SerialName("no_genres") val excludedGenres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    @SerialName("no_tags") val excludedTags: List<String> = emptyList(),
    val format: String? = null,
    val status: String? = null,
    val source: String? = null,
    val country: String? = null,
    val season: String? = null,
    val year: Int? = null,
    @SerialName("on_list") val onList: Boolean? = null,
    val adult: Boolean = false,
)

object OwnRows {
    /** Each one can cost a request when Home loads. */
    const val MAX = 5
    const val MAX_NAME = 30
    private const val FIRST_ID = 100
    private const val VERSION = 1
    private const val PULL_AGAIN_MS = 5 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }

    fun isOwn(id: Int) = id >= FIRST_ID

    fun write(rows: List<OwnRow>): String = buildJsonObject {
        put("v", JsonPrimitive(VERSION))
        put("rows", JsonArray(rows.map { json.encodeToJsonElement(it) }))
    }.toString()

    /** The saved rows; one that can't be read, or that is neither a search nor a list, is left out. */
    fun read(text: String): List<OwnRow> = try {
        ((json.parseToJsonElement(text) as? JsonObject)?.get("rows") as? JsonArray).orEmpty().mapNotNull {
            try {
                json.decodeFromJsonElement<OwnRow>(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    } catch (_: IllegalArgumentException) { // SerializationException is one
        emptyList()
    }.filter { isOwn(it.id) && it.name.isNotBlank() && (it.search == null) != (it.list == null) }
        .distinctBy { it.id }.take(MAX)

    /** [rows] with [row] at the end of Home, or null when there are [MAX] already. */
    fun add(rows: List<OwnRow>, row: OwnRow): List<OwnRow>? {
        if (rows.size >= MAX) return null
        val id = (FIRST_ID..FIRST_ID + MAX).first { free -> rows.none { it.id == free } }
        return rows + row.copy(id = id, name = row.name.trim().take(MAX_NAME).trim(), place = Int.MAX_VALUE)
    }

    /** Every row of Home from top to bottom, given the order of the app's own ones. */
    fun arrange(builtIn: List<Int>, own: List<OwnRow>): List<Int> = buildList {
        for (above in 0..builtIn.size) {
            own.filter { it.place.coerceIn(0, builtIn.size) == above }.forEach { add(it.id) }
            builtIn.getOrNull(above)?.let(::add)
        }
    }

    /**
     * The reverse of [arrange]: the order of the app's own rows, and [own] with their new places. One that
     * isn't in [order] was made after that was read, and stays.
     */
    fun split(order: List<Int>, own: List<OwnRow>): Pair<List<Int>, List<OwnRow>> {
        val builtIn = order.filterNot(::isOwn)
        val placed = order.withIndex().mapNotNull { (at, id) ->
            own.firstOrNull { it.id == id }?.copy(place = order.take(at).count { !isOwn(it) })
        }
        return builtIn to placed + own.filter { it.id !in order }
    }

    /** Whether pulling Home down asks for the rows again; the time in between spares AniList's limit. */
    fun reloadOnPull(loadedAt: Long?, now: Long): Boolean = loadedAt == null || now - loadedAt !in 0 until PULL_AGAIN_MS
}

sealed interface OwnRowState<out T> {
    data object Loading : OwnRowState<Nothing>
    data object Empty : OwnRowState<Nothing>
    data object Failed : OwnRowState<Nothing>
    data class Items<T>(val items: List<T>) : OwnRowState<T>

    companion object {
        /** [loaded] is null when it could not be loaded: what is on the screen then stays. */
        fun <T> next(shown: OwnRowState<T>?, loaded: List<T>?): OwnRowState<T> = when {
            loaded == null -> if (shown is Items || shown is Empty) shown else Failed
            loaded.isEmpty() -> Empty
            else -> Items(loaded)
        }
    }
}
