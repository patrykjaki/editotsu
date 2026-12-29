package ani.dantotsu.foryou

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class ListStatus { CURRENT, PLANNING, COMPLETED, DROPPED, PAUSED, REPEATING }

/** One title of the person's list. [score] is on AniList's 100 scale whatever format they use; 0 is not scored. */
data class ListedTitle(
    val id: Int,
    val isAnime: Boolean,
    val title: String,
    val status: ListStatus,
    val score: Int = 0,
    val progress: Int = 0,
    val total: Int? = null,
    val repeats: Int = 0,
    val favourite: Boolean = false,
    /** When it was finished, or last changed; 0 when unknown. */
    val lastSeenSec: Long = 0L,
    val genres: List<String> = emptyList(),
    /** Tag name to its rank, 0..100. */
    val tags: Map<String, Int> = emptyMap(),
    val isAdult: Boolean = false,
    val isPrivate: Boolean = false,
)

/** [PREVIOUS] has to be finished first; [LOOSE] is a shared character and the like, not the same story. */
enum class RelationKind { PREVIOUS, SAME_STORY, LOOSE }

data class RelatedTitle(val id: Int, val kind: RelationKind, val isAnime: Boolean, val listStatus: ListStatus? = null)

/** A title AniList users recommend. [recommendedFrom]: id of the title it was recommended for, to the votes. */
data class Candidate(
    val id: Int,
    val isAnime: Boolean,
    val title: String,
    val recommendedFrom: Map<Int, Int> = emptyMap(),
    val genres: List<String> = emptyList(),
    val tags: Map<String, Int> = emptyMap(),
    val popularity: Int = 0,
    val meanScore: Int? = null,
    val released: Boolean = true,
    val isAdult: Boolean = false,
    val listStatus: ListStatus? = null,
    val related: List<RelatedTitle> = emptyList(),
) {
    /** The ids of everything that tells the same story, this one included. */
    fun story(): Set<Int> = related.filter { it.kind != RelationKind.LOOSE }.mapTo(mutableSetOf(id)) { it.id }
}

sealed interface PickReason {
    data class BecauseOf(val id: Int, val title: String, val isAnime: Boolean) : PickReason
    data class LikesGenre(val genre: String) : PickReason
    data object WellRated : PickReason
}

data class Pick(val id: Int, val score: Double, val reason: PickReason)

data class BecauseRow(val source: PickReason.BecauseOf, val picks: List<Pick>)

data class Recommendations(val forYou: List<Pick> = emptyList(), val because: List<BecauseRow> = emptyList())

data class RecommendOptions(
    val allowAdult: Boolean = false,
    /** Private entries still count, but are never named as a reason. */
    val hidePrivate: Boolean = false,
    /** Not interested, hidden from Home, or put on the list since it was loaded. */
    val excluded: Set<Int> = emptySet(),
    val maxPicks: Int = 40,
    val maxBecauseRows: Int = 3,
    val sameSeries: (String, String) -> Boolean = { a, b -> a == b },
)

/**
 * Ranks what AniList users recommend for the titles on a person's list, on the device.
 *
 * The same input always gives the same result; the time is part of the input.
 */
object Recommender {

    /** How the person uses the scale: a 70 is praise from some and a complaint from others. */
    internal class ScoreScale(scores: List<Int>) {
        private val mean = (scores.sum() + PRIOR_COUNT * PRIOR_MEAN) / (scores.size + PRIOR_COUNT)
        private val spread = max(
            MIN_SPREAD,
            sqrt((scores.sumOf { (it - mean).pow(2) } + PRIOR_COUNT * PRIOR_SPREAD.pow(2)) / (scores.size + PRIOR_COUNT)),
        )

        /** -1 (hated) to 1 (loved); an ordinary score of theirs is mildly good, since they finished it. */
        fun opinion(score: Int): Double {
            val forThem = ((score - mean) / (2 * spread)).coerceIn(-1.0, 1.0)
            val absolute = ((score - 60) / 40.0).coerceIn(-1.0, 1.0)
            val v = 0.6 * forThem + 0.4 * absolute
            return (if (v >= 0) FINISHED + (1 - FINISHED) * v else FINISHED + (1 + FINISHED) * v).coerceIn(-1.0, 1.0)
        }

        private companion object {
            const val PRIOR_COUNT = 4
            const val PRIOR_MEAN = 70.0
            const val PRIOR_SPREAD = 15.0
            const val MIN_SPREAD = 12.0
            const val FINISHED = 0.35
        }
    }

    /** -1 (stay away) to 1 (more of this). Works without a single score too. */
    internal fun opinion(entry: ListedTitle, scale: ScoreScale): Double {
        val scored = entry.score.takeIf { it > 0 }?.let(scale::opinion)
        val total = entry.total
        if (entry.status == ListStatus.DROPPED) {
            val late = total != null && entry.progress * 2 >= total
            return min(scored ?: if (late) -0.4 else -0.6, -0.4)
        }
        if (entry.favourite) return max(scored ?: 0.0, 0.9)
        val base = when (entry.status) {
            ListStatus.PLANNING -> return 0.15
            ListStatus.COMPLETED -> scored ?: 0.4
            ListStatus.REPEATING -> scored ?: 0.6
            ListStatus.PAUSED -> (scored ?: 0.0) * 0.7
            else -> scored ?: if (entry.progress >= 3 || (total != null && entry.progress * 4 >= total)) 0.35 else 0.1
        }
        return (if (entry.repeats > 0) base + 0.25 else base).coerceIn(-1.0, 1.0)
    }

    private fun halved(entry: ListedTitle, nowSec: Long, halfLifeDays: Double): Double {
        if (entry.lastSeenSec <= 0L) return 0.3
        return 0.5.pow(max(0L, nowSec - entry.lastSeenSec) / DAY / halfLifeDays)
    }

    private class Known(val entry: ListedTitle, val opinion: Double, val weight: Double)

    private fun known(list: List<ListedTitle>, nowSec: Long): List<Known> {
        val scale = ScoreScale(list.map { it.score }.filter { it > 0 })
        return list.map {
            val opinion = opinion(it, scale)
            // taste changes slowly: what is years old still counts for something
            Known(it, opinion, opinion * (0.4 + 0.6 * halved(it, nowSec, 365.0)))
        }
    }

    /**
     * The titles to ask AniList about: what was finished lately, and old favourites in turn, a few
     * each day, so the rows change for someone who has not finished anything new.
     */
    fun seeds(list: List<ListedTitle>, nowSec: Long, count: Int = 16): List<Int> {
        val liked = known(list.distinctBy { it.id }, nowSec).filter { it.weight > 0 }
        if (liked.size <= count) return liked.map { it.entry.id }
        val mangaCount = liked.count { !it.entry.isAnime }
        val mangaSlots = (count * shareOfManga(liked)).roundToInt()
            .coerceIn(max(0, count - (liked.size - mangaCount)), min(count, mangaCount))
        fun pick(isAnime: Boolean, slots: Int): List<Int> {
            val titles = liked.filter { it.entry.isAnime == isAnime }
            val recent = titles.sortedWith(
                compareByDescending<Known> { it.opinion * halved(it.entry, nowSec, 90.0) }.thenBy { it.entry.id }
            ).take((slots * 5 + 7) / 8)
            val best = (titles - recent.toSet())
                .sortedWith(compareByDescending<Known> { it.opinion }.thenBy { it.entry.id })
                .take(OLD_FAVOURITES)
            val old = min(slots - recent.size, best.size)
            if (old <= 0) return recent.map { it.entry.id }
            val first = (nowSec / DAY.toLong() * old % best.size).toInt()
            return recent.map { it.entry.id } + List(old) { best[(first + it) % best.size].entry.id }
        }
        return pick(true, count - mangaSlots) + pick(false, mangaSlots)
    }

    /** How much of what the person likes is manga, 0 to 1. A little of either is always some. */
    private fun shareOfManga(liked: List<Known>): Double {
        val (anime, manga) = liked.partition { it.entry.isAnime }
        if (manga.isEmpty()) return 0.0
        if (anime.isEmpty()) return 1.0
        val sum = manga.sumOf { it.weight }
        return (sum / (sum + anime.sumOf { it.weight })).coerceIn(MIN_SHARE, 1 - MIN_SHARE)
    }

    /** The same title found through several lists of recommendations becomes one candidate. */
    fun merge(candidates: List<Candidate>): List<Candidate> =
        candidates.groupBy { it.id }.map { (_, same) ->
            val votes = mutableMapOf<Int, Int>()
            same.forEach { c -> c.recommendedFrom.forEach { (from, n) -> votes[from] = max(n, votes[from] ?: n) } }
            same.first().copy(recommendedFrom = votes)
        }

    internal fun isAllowed(c: Candidate, listed: Map<Int, ListedTitle>, options: RecommendOptions): Boolean {
        if (c.listStatus != null || c.id in listed || c.id in options.excluded) return false
        if (!c.released || (c.isAdult && !options.allowAdult)) return false
        fun status(r: RelatedTitle) = listed[r.id]?.status ?: r.listStatus
        if (c.related.any { it.kind != RelationKind.LOOSE && status(it) == ListStatus.DROPPED }) return false
        // the manga of an anime they finished is no discovery
        if (c.related.any { it.kind == RelationKind.SAME_STORY && it.isAnime != c.isAnime && isDone(status(it)) }) return false
        val previous = c.related.filter { it.kind == RelationKind.PREVIOUS && it.isAnime == c.isAnime }
        return previous.isEmpty() || previous.any { isDone(status(it)) }
    }

    private fun isDone(status: ListStatus?) = status == ListStatus.COMPLETED || status == ListStatus.REPEATING

    private class Scored(val c: Candidate, val score: Double, val reason: PickReason) {
        val pick get() = Pick(c.id, score, reason)
        val story = c.story()
        val genres = c.genres.toSet()
    }

    private class Taste(list: List<Known>, pool: List<Candidate>) {
        val byId = list.associateBy { it.entry.id }
        private val evidence = list.sumOf { abs(it.weight) } + 3.0
        private val genres = HashMap<String, Double>()
        private val tags = HashMap<String, Double>()
        private val rarity = HashMap<String, Double>()

        /** With three titles on the list a genre says little; with thirty it says a lot. */
        val confidence = list.count { it.entry.status != ListStatus.PLANNING }.let { it / (it + 8.0) }

        init {
            list.forEach { k ->
                k.entry.genres.forEach { genres[it] = (genres[it] ?: 0.0) + k.weight / evidence }
                k.entry.tags.forEach { (tag, rank) ->
                    if (rank >= MIN_TAG_RANK) tags[tag] = (tags[tag] ?: 0.0) + k.weight * rank / 100.0 / evidence
                }
            }
            // "Male protagonist" is on everything and tells nothing apart
            val seen = HashMap<String, Int>()
            pool.forEach { c -> c.tags.keys.forEach { seen[it] = (seen[it] ?: 0) + 1 } }
            val size = ln(pool.size + 2.0)
            seen.forEach { (tag, n) -> rarity[tag] = (ln((pool.size + 2.0) / (n + 1.0)) / size).coerceIn(0.1, 1.0) }
        }

        fun genre(name: String) = genres[name] ?: 0.0

        fun genreMatch(c: Candidate): Double =
            if (c.genres.isEmpty()) 0.0 else c.genres.sumOf(::genre) / sqrt(c.genres.size.toDouble())

        fun tagMatch(c: Candidate): Double {
            var match = 0.0
            var length = 0.0
            c.tags.forEach { (tag, rank) ->
                if (rank < MIN_TAG_RANK) return@forEach
                val x = rank / 100.0 * (rarity[tag] ?: 1.0)
                match += x * (tags[tag] ?: 0.0)
                length += x * x
            }
            return if (length == 0.0) 0.0 else match / sqrt(length)
        }
    }

    private fun votes(n: Int): Double = if (n <= 0) 0.0 else min(1.0, ln(1.0 + n) / ln(1501.0))

    /** 1 up to 50 000 people, 0.67 at half a million: those are on every list of the best already. */
    private fun fame(popularity: Int): Double = 1 / (1 + 0.5 * max(0.0, log10(max(1, popularity) / 50_000.0)))

    private fun quality(c: Candidate): Double {
        val mean = c.meanScore ?: return 0.0
        return ((mean - 70) / 20.0).coerceIn(-1.0, 1.0) * (c.popularity / (c.popularity + 2000.0))
    }

    private fun nameable(entry: ListedTitle, options: RecommendOptions) =
        entry.status != ListStatus.PLANNING && !(options.hidePrivate && entry.isPrivate) && (options.allowAdult || !entry.isAdult)

    private fun score(pool: List<Candidate>, list: List<Known>, options: RecommendOptions): List<Scored> {
        val taste = Taste(list, pool)
        val genreMatch = pool.associate { it.id to taste.genreMatch(it) }
        val tagMatch = pool.associate { it.id to taste.tagMatch(it) }
        val genreScale = max(0.05, genreMatch.values.maxOfOrNull { abs(it) } ?: 0.0)
        val tagScale = max(0.02, tagMatch.values.maxOfOrNull { abs(it) } ?: 0.0)
        return pool.map { c ->
            val from = c.recommendedFrom.mapNotNull { (id, n) -> taste.byId[id]?.let { it to it.weight * votes(n) } }
            val sum = from.sumOf { it.second }
            val community = if (sum >= 0) 1 - exp(-1.2 * sum) else exp(1.2 * sum) - 1
            val content = 0.55 * genreMatch.getValue(c.id) / genreScale + 0.45 * tagMatch.getValue(c.id) / tagScale
            val match = 0.5 * community + 0.35 * taste.confidence * content
            val total = (if (match > 0) match * fame(c.popularity) else match) + 0.15 * quality(c)

            val source = from.filter { nameable(it.first.entry, options) && it.second >= 0.08 }
                .sortedWith(compareByDescending<Pair<Known, Double>> { it.second }.thenBy { it.first.entry.id })
                .firstOrNull()?.first?.entry
            val genre = c.genres.sortedWith(compareByDescending<String> { taste.genre(it) }.thenBy { it })
                .firstOrNull { taste.genre(it) > 0.05 }
            val reason = when {
                source != null -> PickReason.BecauseOf(source.id, source.title, source.isAnime)
                genre != null -> PickReason.LikesGenre(genre)
                else -> PickReason.WellRated
            }
            // a good average alone is no reason, unless nothing is known about the person yet
            Scored(c, total, reason).takeIf { total > 0 && (match > 0 || list.isEmpty()) }
        }.filterNotNull().sortedWith(BEST_FIRST)
    }

    /** Takes the best again and again, but one of each story, and prefers what differs from the last few. */
    private fun mix(scored: List<Scored>, count: Int): List<Scored> {
        val left = scored.toMutableList()
        val top = scored.firstOrNull()?.score ?: return emptyList()
        val picked = mutableListOf<Scored>()
        val stories = mutableSetOf<Int>()
        val perReason = mutableMapOf<PickReason, Int>()
        while (picked.size < count && left.isNotEmpty()) {
            val recent = picked.takeLast(6)
            // of equals the first one wins, and they come best first
            val next = left.maxBy { s ->
                val alike = recent.maxOfOrNull { overlap(it.genres, s.genres) } ?: 0.0
                s.score / top - 0.25 * alike - 0.05 * min(4, perReason[s.reason] ?: 0)
            }
            picked += next
            stories += next.story
            perReason[next.reason] = (perReason[next.reason] ?: 0) + 1
            left.removeAll { it.story.any(stories::contains) }
        }
        return picked
    }

    private fun overlap(a: Set<String>, b: Set<String>): Double {
        val shared = a.count { it in b }
        return if (shared == 0) 0.0 else shared / (a.size + b.size - shared).toDouble()
    }

    /** Anime and manga take turns by how much of each the person likes. */
    private fun interleave(anime: List<Scored>, manga: List<Scored>, mangaShare: Double, count: Int): List<Scored> {
        val out = mutableListOf<Scored>()
        var a = 0
        var m = 0
        while (out.size < count && (a < anime.size || m < manga.size)) {
            val mangaDue = (out.size + 1) * mangaShare - m >= 0.5
            out += if (m < manga.size && (mangaDue || a >= anime.size)) manga[m++] else anime[a++]
        }
        return out
    }

    fun recommend(
        list: List<ListedTitle>,
        candidates: List<Candidate>,
        nowSec: Long,
        options: RecommendOptions = RecommendOptions(),
    ): Recommendations {
        val entries = list.distinctBy { it.id }
        val known = known(entries, nowSec)
        val listed = entries.associateBy { it.id }
        val pool = merge(candidates).filter { isAllowed(it, listed, options) }
        val scored = score(pool, known, options)

        val liked = known.filter { it.weight > 0 }
        val share = shareOfManga(liked)
        // someone who only watches is not given manga, and the other way round
        val fits = scored.filter { liked.isEmpty() || if (it.c.isAnime) share < 1 else share > 0 }
        fun row(from: List<Scored>, count: Int): List<Scored> {
            // a story shows once, as what the person mostly follows
            val mostly = mix(from.filter { it.c.isAnime == (share <= 0.5) }, count)
            val shown = stories(mostly)
            val other = mix(from.filter { it.c.isAnime != (share <= 0.5) && it.story.none(shown::contains) }, count)
            return if (share <= 0.5) interleave(mostly, other, share, count) else interleave(other, mostly, share, count)
        }

        // the first screen of the first row gets the best; after that no row repeats a story
        val best = stories(row(fits, FIRST_SCREEN))
        val because = becauseRows(known, fits, best, nowSec, share, options)
        val inRows = because.flatMapTo(mutableSetOf()) { row -> row.picks.map { it.id } }
        val used = stories(fits.filter { it.c.id in inRows })
        return Recommendations(row(fits.filter { it.story.none(used::contains) }, options.maxPicks).map { it.pick }, because)
    }

    private fun stories(of: List<Scored>): Set<Int> = of.flatMapTo(mutableSetOf()) { it.story }

    private fun becauseRows(
        known: List<Known>,
        scored: List<Scored>,
        reserved: Set<Int>,
        nowSec: Long,
        mangaShare: Double,
        options: RecommendOptions,
    ): List<BecauseRow> {
        val used = reserved.toMutableSet()
        val rows = mutableListOf<BecauseRow>()
        val sources = known
            .filter { isDone(it.entry.status) }
            .filter { it.opinion >= 0.3 && nameable(it.entry, options) }
            .sortedWith(compareByDescending<Known> { it.opinion * halved(it.entry, nowSec, 60.0) }.thenBy { it.entry.id })
        for (source in sources) {
            if (rows.size >= options.maxBecauseRows) break
            val entry = source.entry
            // two rows for what the person mostly follows, one for the other
            val limit = if (entry.isAnime == (mangaShare <= 0.5)) 2 else 1
            if (rows.count { it.source.isAnime == entry.isAnime } >= limit) continue
            if (rows.any { options.sameSeries(it.source.title, entry.title) }) continue
            val reason = PickReason.BecauseOf(entry.id, entry.title, entry.isAnime)
            val found = scored.filter { entry.id !in it.story && it.story.none(used::contains) && (it.c.recommendedFrom[entry.id] ?: 0) > 0 }
            if (found.size < MIN_BECAUSE_PICKS) continue
            fun votesHere(s: Scored) = votes(s.c.recommendedFrom.getValue(entry.id))
            val top = found.maxOf(::votesHere)
            val ranked = found.map { Scored(it.c, 0.5 * votesHere(it) / top + 0.5 * it.score, reason) }.sortedWith(BEST_FIRST)
            val picks = mix(ranked, MAX_BECAUSE_PICKS)
            if (picks.size < MIN_BECAUSE_PICKS) continue
            used += stories(picks)
            rows += BecauseRow(reason, picks.map { it.pick })
        }
        return rows
    }

    private val BEST_FIRST = compareByDescending<Scored> { it.score }.thenBy { it.c.id }
    private const val DAY = 86_400.0
    private const val MIN_TAG_RANK = 40
    private const val MIN_SHARE = 0.15
    private const val OLD_FAVOURITES = 30
    private const val FIRST_SCREEN = 6
    private const val MAX_BECAUSE_PICKS = 15
    private const val MIN_BECAUSE_PICKS = 5
}
