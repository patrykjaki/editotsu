package ani.dantotsu.media.novel.novelreader

import kotlin.math.abs

/** Where each chapter begins and ends in the whole book: up to the next one, the last up to 1. */
internal fun chapterSpans(starts: List<Double>): List<Pair<Double, Double>> =
    starts.mapIndexed { i, start -> start to (starts.getOrNull(i + 1) ?: 1.0) }

/** The chapter, of [count] of the same length, that [progression] of the whole falls in. */
internal fun chapterAt(progression: Double, count: Int): Int =
    (progression * count + 0.001).toInt().coerceIn(0, count - 1) // a slider keeps no more digits

/**
 * Index in [entries] (the table of contents) of the chapter that [current] belongs to, -1 before
 * the first one. Entries may point into a file ("c1.xhtml#part"), and one chapter may span
 * several files of the reading [order]: then the last chapter that began counts. Of several
 * chapters in one file the [selected] one stays.
 */
internal fun chapterEntryAt(entries: List<String>, order: List<String>, current: String, selected: Int = -1): Int {
    fun file(href: String) = href.substringBefore('#')
    val at = order.indexOf(file(current))
    val starts = entries.map { order.indexOf(file(it)) }
    val began = starts.filter { it in 0..at }.maxOrNull() ?: return -1
    return if (starts.getOrNull(selected) == began) selected else starts.indexOf(began)
}

/**
 * Whether nothing of a file is left after the part on screen. Pages turn sideways ([x] is negative
 * from right to left) and may end in an empty column; a [paged] file has nothing below.
 */
internal fun isScrolledToEnd(
    x: Double, width: Double, fullWidth: Double,
    y: Double, height: Double, fullHeight: Double,
    paged: Boolean,
): Boolean {
    if (width <= 0 || height <= 0) return false // not laid out yet
    val lastPage = abs(x) + width >= fullWidth - width / 2
    return lastPage && (paged || y + height >= fullHeight - 16)
}
