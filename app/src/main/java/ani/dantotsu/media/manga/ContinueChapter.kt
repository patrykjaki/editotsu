package ani.dantotsu.media.manga

import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.mangareader.readOnce

/** Which chapter comes next. */
object ContinueChapter {
    /** More of a chapter than this, and it counts as read. */
    private const val ENOUGH = 0.8f

    /**
     * The one of [chapters] to go on with, or null when all are read. [progress] is the one on the list, [last] the name of the chapter
     * that was opened last on this device and [lastNumber] its number; [share] tells how far one is in a chapter.
     */
    fun find(chapters: List<MangaChapter>, progress: Int?, last: String?, lastNumber: String?, share: (String) -> Float?): MangaChapter? {
        if (chapters.isEmpty()) return null
        fun numberOf(chapter: MangaChapter) = MediaNameAdapter.findChapterNumber(chapter.number)
        val opened = last?.let { MediaNameAdapter.findChapterNumber(it)?.toInt() ?: it.toIntOrNull() } ?: lastNumber?.toIntOrNull() ?: 1
        val newest = chapters.maxOf { numberOf(it) ?: 0f }
        if (progress != null && progress >= newest && progress >= opened) return null
        // One version of each chapter, from the group that was read last.
        val toRead = chapters.readOnce(MediaNameAdapter.findSaved(last, chapters, { it.number }, MediaNameAdapter::findChapterNumber))
        val wanted = maxOf((progress ?: 0) + 1, opened)
        val found = toRead.find { numberOf(it)?.toInt() == wanted } ?: toRead.getOrNull(wanted - 1) ?: return null
        return if ((share(found.number) ?: 0f) > ENOUGH) toRead.getOrNull(toRead.indexOf(found) + 1) else found
    }
}
