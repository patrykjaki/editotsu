package ani.dantotsu.media.manga.mangareader

/** Which page a scrolling reader counts as the current one. */
object PageOnScreen {
    /** Where an item starts and ends along the scroll axis, in pixels from the start of the screen. */
    data class Span(val start: Int, val end: Int)

    /**
     * Index in [spans] (reading order) of the furthest page that is really being read: it fills
     * half of the screen or is there as a whole. A page that only peeks in doesn't count yet.
     */
    fun pick(spans: List<Span>, screen: Int): Int {
        val read = spans.indexOfLast {
            val visible = minOf(it.end, screen) - maxOf(it.start, 0)
            visible > 0 && (visible * 2 >= screen || visible >= it.end - it.start)
        }
        if (read >= 0) return read
        return spans.indices.maxByOrNull { minOf(spans[it].end, screen) - maxOf(spans[it].start, 0) } ?: -1
    }
}
