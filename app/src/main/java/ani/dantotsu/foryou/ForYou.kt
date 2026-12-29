package ani.dantotsu.foryou

import ani.dantotsu.Mapper
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistCacheCategory
import ani.dantotsu.connections.anilist.AnilistCacheSpec
import ani.dantotsu.connections.anilist.CacheLookup
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.home.sameSeriesName
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import java.io.IOException
import ani.dantotsu.connections.anilist.api.Media as ApiMedia

/** The ranked rows with the titles to show. The lists are the caller's to change. */
class ForYouRows(val recommended: ArrayList<Media>, val because: List<Because>) {
    class Because(val source: PickReason.BecauseOf, val items: ArrayList<Media>)
}

/**
 * The recommendations on Home: AniList's answers, kept for a day in its response cache, and ranked
 * on the device by [Recommender] each time Home loads. Nothing is sent anywhere.
 */
object ForYou {
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val NOT_INTERESTED = "not_interested"
    private const val EDITED = "for_you_edited"
    private const val LIST_CHANGED = "for_you_list_changed"

    private fun spec(key: String) = AnilistCacheSpec(
        AnilistCacheCategory.FOR_YOU, freshTtlMs = DAY_MS, maxStaleTtlMs = 30 * DAY_MS, persistToDisk = true, cacheKeyOverride = key,
    )
    private val tasteSpec = spec("for_you_taste")
    private val candidatesSpec = spec("for_you_candidates")

    private class Loaded(val stamp: String, val list: List<ListedTitle>, val media: Map<Int, ApiMedia>, val candidates: List<Candidate>)

    private val parsing = Any()
    @Volatile private var loaded: Loaded? = null
    @Volatile private var reasons: Map<Int, PickReason> = emptyMap()

    /** Why [mediaId] was recommended, if it is in one of the rows. */
    fun reasonFor(mediaId: Int): PickReason? = reasons[mediaId]

    // region what the person doesn't want

    @Synchronized fun notInterested(): NotInterested = NotInterested.decode(PrefManager.getCustomVal(NOT_INTERESTED, ""))

    @Synchronized fun addNotInterested(media: Media) = save(
        notInterested().plus(NotInterestedTitle(media.id, media.userPreferredName, media.anime != null, nowSec()))
    )

    @Synchronized fun removeNotInterested(ids: Set<Int>) = save(notInterested().minus(ids))

    @Synchronized fun setNotInterested(titles: List<NotInterestedTitle>) = save(NotInterested(titles))

    private fun save(value: NotInterested) = PrefManager.setCustomVal(NOT_INTERESTED, value.encode())

    // endregion

    /** An entry was changed in the app: it is not recommended any more, and [important] asks AniList again soon. */
    @Synchronized fun onListEdited(mediaId: Int?, important: Boolean) {
        if (mediaId != null) PrefManager.setCustomVal(EDITED, edited() + mediaId.toString())
        if (important) PrefManager.setCustomVal(LIST_CHANGED, true)
    }

    private fun edited() = PrefManager.getCustomVal<Set<String>>(EDITED, emptySet())

    private fun nowSec() = System.currentTimeMillis() / 1000

    private fun options(maxPicks: Int, becauseRows: Int) = RecommendOptions(
        allowAdult = Anilist.adult,
        hidePrivate = PrefManager.getVal(PrefName.HidePrivate),
        excluded = (edited() + PrefManager.getCustomVal<Set<String>>("removeList", emptySet()))
            .mapNotNullTo(mutableSetOf()) { it.toIntOrNull() } + notInterested().ids,
        maxPicks = maxPicks,
        maxBecauseRows = becauseRows,
        sameSeries = ::sameSeriesName,
    )

    private fun CacheLookup.entry(): Pair<String, Long>? = when (this) {
        is CacheLookup.Fresh -> value to storedAtMs
        is CacheLookup.Stale -> value to storedAtMs
        CacheLookup.Miss -> null
    }

    private fun peek(spec: AnilistCacheSpec) = Anilist.peekCachedRawQuery("", cacheSpec = spec).entry()

    fun isDue(pulled: Boolean): Boolean = RefreshRule.isDue(
        ageMs = peek(candidatesSpec)?.let { System.currentTimeMillis() - it.second },
        // on a short list every title says something new
        listChanged = PrefManager.getCustomVal(LIST_CHANGED, false) || ((loaded?.list?.size ?: 0) < 10 && edited().isNotEmpty()),
        pulled = pulled,
    )

    /** The rows out of what was saved last, ranked now. Null when nothing is saved for this account. */
    fun saved(): ForYouRows? {
        val taste = peek(tasteSpec) ?: return null
        val candidates = peek(candidatesSpec) ?: return null
        val stamp = "${Anilist.userid} ${taste.second} ${candidates.second}"
        val data = synchronized(parsing) {
            loaded?.takeIf { it.stamp == stamp } ?: run {
                val list = parseTaste(taste.first) ?: return null
                val found = parseCandidates(candidates.first)?.let(ForYouMapper::recommended) ?: return null
                Loaded(stamp, list, found.associate { it.first.id to it.first }, found.map { it.second }).also { loaded = it }
            }
        }
        val result = Recommender.recommend(data.list, data.candidates, nowSec(), options(maxPicks = 40, becauseRows = 3))
        reasons = (result.forYou + result.because.flatMap { it.picks }).associate { it.id to it.reason }
        return ForYouRows(
            recommended = cards(result.forYou, data.media),
            because = result.because.map { ForYouRows.Because(it.source, cards(it.picks, data.media)) },
        )
    }

    /** Asks AniList again, five of its thirty requests a minute. Null when it didn't answer. */
    suspend fun refresh(): ForYouRows? {
        val userId = Anilist.userid ?: return null
        val editedBefore = synchronized(this) { edited().also { PrefManager.setCustomVal(LIST_CHANGED, false) } }
        var done = false
        try {
            val taste = Anilist.executeRawQuery(ForYouQueries.taste(userId), cacheSpec = tasteSpec, bypassCache = true)
                ?.let(::parseTaste) ?: return null
            val seeds = Recommender.seeds(taste, nowSec())
            Anilist.executeRawQuery(ForYouQueries.candidates(seeds), cacheSpec = candidatesSpec, bypassCache = true)
                ?.let(::parseCandidates) ?: return null
            // AniList knows about these now
            synchronized(this) { PrefManager.setCustomVal(EDITED, edited() - editedBefore) }
            done = true
        } finally {
            if (!done) onListEdited(null, important = true)
        }
        return saved()
    }

    /** One more page for the end of the row, ranked in itself; whether there is another. Throws when AniList didn't answer. */
    suspend fun more(page: Int): Pair<ArrayList<Media>, Boolean> {
        val data = Anilist.executeRawQuery(ForYouQueries.more(page), show = true)?.let(::parseCandidates)
            ?: throw IOException("No recommendations from AniList")
        val found = ForYouMapper.recommended(data)
        val result = Recommender.recommend(
            loaded?.list.orEmpty(), found.map { it.second }, nowSec(), options(maxPicks = 100, becauseRows = 0),
        )
        reasons = reasons + result.forYou.associate { it.id to it.reason }
        val hasNext = data.recRating?.pageInfo?.hasNextPage == true || data.recNew?.pageInfo?.hasNextPage == true
        return cards(result.forYou, found.associate { it.first.id to it.first }) to hasNext
    }

    private fun cards(picks: List<Pick>, media: Map<Int, ApiMedia>): ArrayList<Media> =
        picks.mapNotNullTo(ArrayList()) { pick ->
            media[pick.id]?.let { api -> Media(api).apply { relation = api.type?.toString() } }
        }

    private fun parseTaste(json: String): List<ListedTitle>? =
        parse<Query.TasteResponse>(json)?.data?.takeIf { it.anime != null || it.manga != null }?.let(ForYouMapper::listed)

    private fun parseCandidates(json: String): Query.RecommendationsResponse.Data? = parse<Query.RecommendationsResponse>(json)?.data

    private inline fun <reified T : Any> parse(json: String): T? = try {
        Mapper.parse<T>(json)
    } catch (e: IllegalArgumentException) { // SerializationException is one
        Logger.log("Recommendations can't be read: ${e.message}")
        null
    }
}
