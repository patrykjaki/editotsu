package ani.dantotsu.media

import ani.dantotsu.connections.anilist.AniMangaSearchResults

/**
 * Pure policy for the Search Filters sheet and its focused pickers. Zero Android dependencies so
 * every rule (facet visibility, source ordering, year grid, decade jumps, active counts, change
 * detection) is unit-tested on the JVM.
 */
object SearchFilterPolicy {

    const val DEFAULT_SORT = "POPULARITY_DESC"
    const val MIN_YEAR = 1970

    /** AniList finds nothing for its adult genre unless the search asks for adult titles. */
    fun searchesAdult(isAdult: Boolean, genres: List<String>?): Boolean =
        isAdult || genres.orEmpty().any { it.equals("hentai", ignoreCase = true) }

    enum class Facet {
        GENRES_TAGS,
        ADULT,
        FORMAT,
        STATUS,
        YEAR,
        SEASON,
        SOURCE,
        COUNTRY,
        LIST,
    }

    data class DecadeJump(
        val decade: Int,
        val firstIndex: Int,
    )

    /**
     * Value snapshot of every filter field on [AniMangaSearchResults]. Used to detect whether the
     * user actually changed anything while the Filters sheet was open so we fire one search on
     * dismiss/apply and zero redundant searches when nothing changed.
     */
    data class FilterSnapshot(
        val sort: String?,
        val genres: List<String>,
        val excludedGenres: List<String>,
        val tags: List<String>,
        val excludedTags: List<String>,
        val format: String?,
        val status: String?,
        val season: String?,
        val seasonYear: Int?,
        val startYear: Int?,
        val source: String?,
        val countryOfOrigin: String?,
        val onList: Boolean?,
        val isAdult: Boolean,
    ) {
        fun differsFrom(filters: AniMangaSearchResults): Boolean = from(filters) != this

        companion object {
            fun from(f: AniMangaSearchResults): FilterSnapshot = FilterSnapshot(
                sort = normalizeSort(f.sort),
                genres = f.genres.orEmpty().toList(),
                excludedGenres = f.excludedGenres.orEmpty().toList(),
                tags = f.tags.orEmpty().toList(),
                excludedTags = f.excludedTags.orEmpty().toList(),
                format = f.format,
                status = f.status,
                season = f.season,
                seasonYear = f.seasonYear,
                startYear = f.startYear,
                source = f.source,
                countryOfOrigin = f.countryOfOrigin,
                onList = f.onList,
                isAdult = f.isAdult,
            )
        }
    }

    /** In-session memory: remember the last decade jumped to in the Year picker. */
    @Volatile
    var lastYearDecade: Int? = null

    fun resetSessionMemory() {
        lastYearDecade = null
    }

    fun normalizeSort(key: String?): String? = key?.takeUnless { it == DEFAULT_SORT }

    /** Facets with a picker of their own: one wrapping group at the top of the sheet. Sort isn't a filter; it has its own chip on the page. */
    fun visiblePickerFacets(hasGenreData: Boolean, rescue: Boolean, adultEnabled: Boolean): List<Facet> = buildList {
        if (hasGenreData) add(Facet.GENRES_TAGS)
        add(Facet.FORMAT)
        add(Facet.YEAR)
        if (!rescue) add(Facet.SOURCE)
        if (adultEnabled) add(Facet.ADULT)
    }

    /** Short (2–5 option) facets shown as inline single-choice chip rows inside the sheet. */
    fun visibleInlineFacets(anime: Boolean, rescue: Boolean, signedIn: Boolean): List<Facet> = buildList {
        add(Facet.STATUS)
        if (anime && !rescue) add(Facet.SEASON)
        if (!rescue) add(Facet.COUNTRY)
        if (!rescue && signedIn) add(Facet.LIST)
    }

    /** Count of active filter items that apply to the current media type and mode. */
    fun applicableActiveCount(
        filters: AniMangaSearchResults,
        anime: Boolean,
        rescue: Boolean,
        signedIn: Boolean,
        adultEnabled: Boolean,
    ): Int {
        var count = 0
        count += filters.genres?.size ?: 0
        count += filters.excludedGenres?.size ?: 0
        if (!rescue) {
            count += filters.tags?.size ?: 0
            count += filters.excludedTags?.size ?: 0
        }
        if (filters.format != null) count++
        if (filters.status != null) count++
        val year = if (anime) filters.seasonYear else filters.startYear
        if (year != null) count++
        if (anime && !rescue && filters.season != null) count++
        if (!rescue) {
            if (filters.source != null) count++
            if (filters.countryOfOrigin != null) count++
            if (signedIn && filters.onList != null) count++
        }
        if (adultEnabled && filters.isAdult) count++
        return count
    }

    private val COMMON_ANIME_SOURCES = listOf(
        "MANGA",
        "LIGHT NOVEL",
        "ORIGINAL",
        "WEB NOVEL",
        "VISUAL NOVEL",
        "VIDEO GAME",
    )

    private val COMMON_MANGA_SOURCES = listOf(
        "ORIGINAL",
        "MANGA",
        "LIGHT NOVEL",
        "WEB NOVEL",
        "NOVEL",
        "VISUAL NOVEL",
        "VIDEO GAME",
    )

    /** Every source in [allSources]: the usual ones for this type first, "Other" last. */
    fun sources(allSources: List<String>, anime: Boolean): List<String> {
        val usual = (if (anime) COMMON_ANIME_SOURCES else COMMON_MANGA_SOURCES).map(::normalizeKey)
        return allSources.sortedBy { source ->
            val key = normalizeKey(source)
            when {
                key == "OTHER" -> Int.MAX_VALUE
                key in usual -> usual.indexOf(key)
                else -> usual.size
            }
        }
    }

    /** Descending list of unique years from [maxYear] down to [minYear] (inclusive). */
    fun yearsDescending(maxYear: Int, minYear: Int = MIN_YEAR): List<Int> {
        if (maxYear < minYear) return emptyList()
        return (maxYear downTo minYear).toList()
    }

    fun decadeOf(year: Int): Int = (year / 10) * 10

    /** The years of [decade] from [years], newest first; all of [years] when [decade] is null. */
    fun yearsInDecade(years: List<Int>, decade: Int?): List<Int> =
        if (decade == null) years else years.filter { decadeOf(it) == decade }

    /** Distinct decades in [years] paired with the index of the first year in each decade. */
    fun decades(years: List<Int>): List<DecadeJump> {
        val out = ArrayList<DecadeJump>()
        var lastDecade: Int? = null
        years.forEachIndexed { index, year ->
            val decade = decadeOf(year)
            if (decade != lastDecade) {
                out += DecadeJump(decade = decade, firstIndex = index)
                lastDecade = decade
            }
        }
        return out
    }

    /** Matches a stored key (space- or underscore-separated) against [options]. */
    fun findMatchingKey(options: List<String>, stored: String?): String? {
        if (stored == null) return null
        val target = normalizeKey(stored)
        return options.firstOrNull { normalizeKey(it) == target }
    }

    /** "NOT_YET_RELEASED" -> "Not yet released"; short codes (TV, OVA, ONA) stay uppercase. */
    fun pretty(raw: String): String {
        val s = raw.replace('_', ' ')
        if (s.length <= 3) return s
        return s.lowercase().replaceFirstChar { it.uppercase() }.replace(Regex("^Tv\\b"), "TV")
    }

    private fun normalizeKey(raw: String): String = raw.replace('_', ' ').trim().uppercase()
}
