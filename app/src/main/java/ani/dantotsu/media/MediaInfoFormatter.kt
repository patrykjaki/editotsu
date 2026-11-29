package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.FuzzyDate
import java.text.DateFormatSymbols
import java.util.Locale

/**
 * Pure formatting helpers for the Media Info tab stat strip and fact card.
 * Handles both AniList (popularity = user count) and MAL/Jikan rescue mode (popularity = rank,
 * favourites often null, lowercase season names).
 */
internal object MediaInfoFormatter {

    private val shortMonths = DateFormatSymbols.getInstance(Locale.US).shortMonths

    fun formatScore(meanScore: Int?): String? =
        meanScore?.takeIf { it > 0 }?.let { (it / 10.0).toString() }

    fun formatCompactDuration(minutes: Int?): String? {
        if (minutes == null || minutes <= 0) return null
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    fun formatEpisodeStat(
        totalEpisodes: Int?,
        nextAiringEpisode: Int?,
        durationMinutes: Int?,
    ): String? {
        val countPart = when {
            nextAiringEpisode != null -> "$nextAiringEpisode | ${totalEpisodes ?: "~"}"
            totalEpisodes != null && totalEpisodes > 0 -> totalEpisodes.toString()
            else -> null
        }
        val durationPart = formatCompactDuration(durationMinutes)
        return listOfNotNull(countPart, durationPart).joinToString(" · ").ifEmpty { null }
    }

    fun formatChapterStat(totalChapters: Int?): String? =
        totalChapters?.takeIf { it > 0 }?.toString()

    /**
     * MAL / Jikan stores popularity as a rank (#12); AniList stores user count (412k).
     */
    fun formatPopularity(popularity: Int?, isMalRank: Boolean): String? {
        if (popularity == null || popularity <= 0) return null
        return if (isMalRank) "#$popularity" else compactCount(popularity)
    }

    fun formatFavourites(favourites: Int?): String? =
        favourites?.takeIf { it >= 0 }?.let { compactCount(it) }

    fun formatMediaLabel(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val upper = trimmed.uppercase(Locale.US)
        return when (upper) {
            "TV", "OVA", "ONA" -> upper
            "TV_SHORT" -> "TV short"
            else -> {
                val normalized = trimmed.replace('_', ' ')
                if (trimmed == upper || trimmed == trimmed.lowercase(Locale.US)) {
                    normalized.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() }
                } else {
                    normalized
                }
            }
        }
    }

    fun formatSeason(season: String?, year: Int?): String? {
        val cleanSeason = season?.trim()?.takeIf { it.isNotEmpty() }
            ?.lowercase(Locale.US)
            ?.replaceFirstChar { it.uppercaseChar() }
        val cleanYear = year?.takeIf { it > 0 }?.toString()
        return listOfNotNull(cleanSeason, cleanYear).joinToString(" ").ifEmpty { null }
    }

    fun formatFuzzyDate(date: FuzzyDate?): String? {
        if (date == null || date.isEmpty()) return null
        val month = date.month?.takeIf { it in 1..12 }?.let { shortMonths[it - 1] }
        val day = date.day?.takeIf { it > 0 }?.toString()
        val year = date.year?.takeIf { it > 0 }?.toString()
        val monthDay = listOfNotNull(month, day).joinToString(" ").ifEmpty { null }
        return listOfNotNull(monthDay, year).joinToString(" ").ifEmpty { null }
    }

    fun formatDateRange(start: FuzzyDate?, end: FuzzyDate?): String? {
        val s = formatFuzzyDate(start)
        val e = formatFuzzyDate(end)
        return when {
            s != null && e != null && s == e -> s
            s != null && e != null -> "$s – $e"
            s != null -> s
            e != null -> e
            else -> null
        }
    }

    fun formatAiredLine(
        season: String?,
        seasonYear: Int?,
        start: FuzzyDate?,
        end: FuzzyDate?,
    ): String? {
        val seasonPart = formatSeason(season, seasonYear)
        val rangePart = formatDateRange(start, end)
        return listOfNotNull(seasonPart, rangePart).joinToString(" · ").ifEmpty { null }
    }
}
