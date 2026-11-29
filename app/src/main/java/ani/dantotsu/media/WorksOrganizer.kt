package ani.dantotsu.media

import java.util.Calendar

enum class WorksSort {
    POPULAR,
    NEWEST,
    OLDEST,
}

/**
 * Pure works ordering, banner selection, and sparse-year folding shared by StudioActivity
 * and AuthorActivity.
 */
internal object WorksOrganizer {

    private const val SPARSE_YEAR_MAX_ITEMS = 2
    private const val FOLD_TARGET_ITEMS = 4
    internal const val KEY_CANCELLED = "CANCELLED"
    private const val KEY_TBA = "TBA"

    /**
     * Comparator for popularity:
     * - MAL/Jikan rescue mode stores popularity as a rank (lower positive int = more popular).
     * - AniList stores popularity as a user count (higher int = more popular).
     * Ties break by meanScore descending, then id ascending.
     */
    fun popularityComparator(rescueMode: Boolean): Comparator<Media> = Comparator { a, b ->
        val popCmp = comparePopularity(a, b, rescueMode)
        if (popCmp != 0) return@Comparator popCmp
        val scoreCmp = (b.meanScore ?: -1).compareTo(a.meanScore ?: -1)
        if (scoreCmp != 0) return@Comparator scoreCmp
        a.id.compareTo(b.id)
    }

    /**
     * One sort key per item, so the order stays transitive when counts and ranks are mixed:
     * user counts first (higher first), then MAL ranks (lower first), then items without a value.
     */
    private fun comparePopularity(a: Media, b: Media, rescueMode: Boolean): Int {
        val ka = popularityKey(a, rescueMode)
        val kb = popularityKey(b, rescueMode)
        if (ka.first != kb.first) return ka.first.compareTo(kb.first)
        return ka.second.compareTo(kb.second)
    }

    private fun popularityKey(m: Media, rescueMode: Boolean): Pair<Int, Long> {
        val value = m.popularity?.takeIf { it > 0 } ?: return 2 to 0L
        val isRank = m.popularityIsRank || (rescueMode && isMalIdentityMode(true, m.id, m.idMAL))
        return if (isRank) 1 to value.toLong() else 0 to -value.toLong()
    }

    /** Flattens [yearMedia], deduplicates by media id, and sorts by popularity. */
    fun sortPopular(
        yearMedia: Map<String, List<Media>>,
        rescueMode: Boolean = false,
    ): List<Media> {
        val seen = LinkedHashMap<Int, Media>()
        yearMedia.values.forEach { list ->
            list.forEach { media ->
                seen.putIfAbsent(media.id, media)
            }
        }
        return seen.values.sortedWith(popularityComparator(rescueMode))
    }

    /** Picks the banner (optionally falling back to cover) of the most popular work that has one. */
    fun pickPopularBanner(
        yearMedia: Map<String, List<Media>>,
        rescueMode: Boolean = false,
        fallbackToCover: Boolean = true,
    ): String? {
        val popular = sortPopular(yearMedia, rescueMode)
        return popular.firstOrNull { !it.banner.isNullOrBlank() }?.banner
            ?: if (fallbackToCover) popular.firstOrNull { !it.cover.isNullOrBlank() }?.cover else null
    }

    /**
     * Groups [yearMedia] for [YearRowsAdapter]:
     * - TBA and future years (> [currentYear]) collapse into one [upcomingLabel] row.
     * - Consecutive sparse released years (<= 2 items each) fold into ranges like "2015–2017"
     *   until they reach ~4 items or hit a non-sparse year.
     * - [KEY_CANCELLED] stays last (rendered via `relationLabel` in [YearRowsAdapter]).
     * - Items inside each row are sorted by popularity so well-known works lead the row.
     */
    fun buildYearRows(
        yearMedia: Map<String, List<Media>>,
        newestFirst: Boolean,
        upcomingLabel: String,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
        rescueMode: Boolean = false,
    ): Map<String, List<Media>> {
        val comparator = popularityComparator(rescueMode)
        val releasedByYear = mutableMapOf<Int, MutableList<Media>>()
        val upcoming = mutableListOf<Media>()
        val cancelled = mutableListOf<Media>()
        val otherBuckets = LinkedHashMap<String, MutableList<Media>>()

        yearMedia.forEach { (rawKey, items) ->
            if (items.isEmpty()) return@forEach
            val key = rawKey.trim()
            val yearInt = key.toIntOrNull()
            when {
                key.equals(KEY_CANCELLED, ignoreCase = true) -> cancelled.addAll(items)
                key.equals(KEY_TBA, ignoreCase = true) -> upcoming.addAll(items)
                yearInt != null && yearInt > currentYear -> upcoming.addAll(items)
                yearInt != null -> releasedByYear.getOrPut(yearInt) { mutableListOf() }.addAll(items)
                else -> otherBuckets.getOrPut(key) { mutableListOf() }.addAll(items)
            }
        }

        val orderedYears = if (newestFirst) {
            releasedByYear.keys.sortedDescending()
        } else {
            releasedByYear.keys.sorted()
        }

        val foldedReleased = LinkedHashMap<String, List<Media>>()
        val runYears = mutableListOf<Int>()
        val runItems = mutableListOf<Media>()

        fun flushRun() {
            if (runYears.isEmpty()) return
            val label = if (runYears.size == 1) {
                runYears[0].toString()
            } else {
                "${runYears.min()}–${runYears.max()}"
            }
            foldedReleased[label] = runItems.sortedWith(comparator)
            runYears.clear()
            runItems.clear()
        }

        for (year in orderedYears) {
            val items = releasedByYear[year].orEmpty()
            if (items.size <= SPARSE_YEAR_MAX_ITEMS) {
                runYears.add(year)
                runItems.addAll(items)
                if (runYears.size >= 2 && runItems.size >= FOLD_TARGET_ITEMS) {
                    flushRun()
                }
            } else {
                flushRun()
                foldedReleased[year.toString()] = items.sortedWith(comparator)
            }
        }
        flushRun()

        val result = LinkedHashMap<String, List<Media>>()
        if (newestFirst && upcoming.isNotEmpty()) {
            result[upcomingLabel] = upcoming.sortedWith(comparator)
        }
        result.putAll(foldedReleased)
        if (!newestFirst && upcoming.isNotEmpty()) {
            result[upcomingLabel] = upcoming.sortedWith(comparator)
        }
        otherBuckets.forEach { (k, v) ->
            result[k] = v.sortedWith(comparator)
        }
        if (cancelled.isNotEmpty()) {
            result[KEY_CANCELLED] = cancelled.sortedWith(comparator)
        }
        return result
    }
}
