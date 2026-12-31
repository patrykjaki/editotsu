package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.FuzzyDate
import java.text.DateFormatSymbols

const val DEFAULT_PROGRESS_MAX = 5000

/**
 * Compact date string ("28 Sep 2026", "Sep 2026", "2026") so two equal date fields never
 * ellipsize on narrow phones, while keeping the underlying [FuzzyDate] untouched.
 */
fun formatListEditorDate(
    date: FuzzyDate?,
    shortMonths: Array<String> = DateFormatSymbols().shortMonths,
): String {
    if (date == null || date.isEmpty()) return ""
    val monthLabel = date.month?.let { m ->
        shortMonths.getOrNull(m - 1)?.takeIf { it.isNotBlank() }
    }
    return listOfNotNull(
        date.day?.toString(),
        monthLabel,
        date.year?.toString(),
    ).joinToString(" ")
}

fun isMediaOnUserList(userStatus: String?, userListId: Int?): Boolean =
    userStatus != null || userListId != null

fun stepProgressValue(current: Int?, delta: Int, max: Int?): Int {
    val upper = max ?: DEFAULT_PROGRESS_MAX
    return ((current ?: 0) + delta).coerceIn(0, upper)
}

fun canDecrementProgress(current: Int?): Boolean = (current ?: 0) > 0

fun canIncrementProgress(current: Int?, max: Int?): Boolean =
    (current ?: 0) < (max ?: DEFAULT_PROGRESS_MAX)

/** Episodes, or chapters, the title has in all; null when unknown. */
fun Media.totalProgress(): Int? = if (anime != null) anime.totalEpisodes else manga?.totalChapters
