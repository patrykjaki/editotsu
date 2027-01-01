package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.FuzzyDate
import java.text.DateFormatSymbols
import java.util.Locale

/**
 * Pure formatting helpers for the Media Info tab stat strip and fact card.
 * Handles both AniList (popularity = user count) and MAL/Jikan rescue mode (popularity = rank,
 * favourites often null, lowercase season names).
 */
object MediaInfoFormatter {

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

    /** How long a finished show takes from start to end; null when there is nothing to add up. */
    fun formatTotalRuntime(minutesPerEpisode: Int?, episodes: Int?, finished: Boolean): String? {
        if (!finished || minutesPerEpisode == null || episodes == null || episodes < 2) return null
        return formatCompactDuration(minutesPerEpisode * episodes)
    }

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

/** Scores read with one decimal everywhere; anything that isn't a number stays as the source wrote it. */
internal fun oneDecimal(score: String?): String? =
    score?.toDoubleOrNull()?.let { String.format(Locale.US, "%.1f", it) } ?: score

/** 950, 1.2k, 38k, 1.4M: the way like counts read. */
internal fun compactCount(n: Int): String = when {
    n < 1_000 -> n.toString()
    n < 10_000 -> "%.1fk".format(java.util.Locale.US, n / 1_000.0).replace(".0k", "k")
    n < 1_000_000 -> "${n / 1_000}k"
    else -> "%.1fM".format(java.util.Locale.US, n / 1_000_000.0).replace(".0M", "M")
}
