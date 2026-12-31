package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.settings.CurrentReaderSettings.Directions

/*
 * Chapter order rules for the manga reader (pure, unit-tested).
 *
 * The reader's chapter list is in reading order: index + 1 is the next
 * chapter in every reading direction. The direction only decides which side
 * of the screen the next chapter is on (continuous mode lays the list out
 * reversed for right-to-left and bottom-to-top, so items appended to the
 * adapter still sit further along the reading direction). It never changes
 * which chapter is next.
 */

/** Right-to-left and bottom-to-top: the reader lays pages out reversed. */
fun isReversedReadingDirection(direction: Directions): Boolean =
    direction == Directions.RIGHT_TO_LEFT || direction == Directions.BOTTOM_TO_TOP

/** The chapter after [currentIndex], or null at the end or for an unknown index. */
fun nextChapterIndex(currentIndex: Int, chapterCount: Int): Int? =
    if (currentIndex !in 0 until chapterCount) null
    else (currentIndex + 1).takeIf { it < chapterCount }

/** The chapter before [currentIndex], or null at the start or for an unknown index. */
fun previousChapterIndex(currentIndex: Int, chapterCount: Int): Int? =
    if (currentIndex !in 0 until chapterCount) null
    else (currentIndex - 1).takeIf { it >= 0 }

private val CHAPTER_PART = Regex("""\b(?:part|pt)\.?\s*(\d+)""", RegexOption.IGNORE_CASE)
private val CHAPTER_VOLUME = Regex("""\b(?:volume|vol)\.?\s*(\d+)""", RegexOption.IGNORE_CASE)

/** The same chapter from another group. What one group lists twice are two different things. */
private fun isOtherVersion(a: MangaChapter, b: MangaChapter): Boolean {
    val number = MediaNameAdapter.findChapterNumber(a.number) ?: return false
    if (number != MediaNameAdapter.findChapterNumber(b.number) || a.scanlator == b.scanlator) return false
    fun MangaChapter.has(what: Regex) = what.find(this.number)?.groupValues?.get(1)?.toInt()
    if (a.has(CHAPTER_PART) != b.has(CHAPTER_PART)) return false
    val volumes = listOfNotNull(a.has(CHAPTER_VOLUME), b.has(CHAPTER_VOLUME))
    return volumes.distinct().size < 2
}

/**
 * The chapters to read one after the other: a source may list a chapter once per group, and only one of
 * those is wanted. That is [current] itself, else the one from its group, else the first.
 */
fun List<MangaChapter>.readOnce(current: MangaChapter?): List<MangaChapter> {
    val versions = mutableListOf<MutableList<MangaChapter>>()
    for (chapter in this) {
        val last = versions.lastOrNull()
        if (last != null && last.all { isOtherVersion(it, chapter) }) last += chapter else versions += mutableListOf(chapter)
    }
    return versions.map { same ->
        same.find { it === current } ?: same.find { it.scanlator == current?.scanlator } ?: same.first()
    }
}

/**
 * Continuous mode preloads both neighbours, so a chapter change is not proof
 * the user finished the outgoing chapter. Only a move to a later chapter is
 * forward, in every reading direction.
 */
fun isForwardChapterTransition(fromIndex: Int, toIndex: Int): Boolean {
    if (fromIndex < 0 || toIndex < 0) return false
    return toIndex > fromIndex
}

/**
 * Scrolling into a neighbour does not post it, so a reader rebuilt after a rotation is first
 * handed the chapter that was [delivered] last. The [selected] one is on screen then, and its
 * pages are already known.
 */
fun isChapterLeftByScrolling(delivered: String, selected: String, selectedHasPages: Boolean): Boolean =
    delivered != selected && selectedHasPages

/** What to do with tracker progress after a chapter is finished. */
enum class ChapterProgressSync { NONE, ASK, UPDATE }

/**
 * The tracker progress gate shared by the chapter buttons and the
 * continuous-mode chapter boundary. Logged-out users get nothing (no request,
 * no toast); users who chose to be asked get the dialog; otherwise progress
 * is sent when saving is allowed for this title.
 */
fun chapterProgressSync(
    loggedIn: Boolean,
    askIndividually: Boolean,
    incognito: Boolean,
    saveProgress: Boolean,
    isAdult: Boolean,
    updateForAdult: Boolean,
): ChapterProgressSync = when {
    !loggedIn -> ChapterProgressSync.NONE
    askIndividually && !incognito -> ChapterProgressSync.ASK
    !incognito && saveProgress && (!isAdult || updateForAdult) -> ChapterProgressSync.UPDATE
    else -> ChapterProgressSync.NONE
}
