package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The chapter list is in reading order. Every reading direction appends the
 * same next chapter and marks the same chapter read; only the on-screen side
 * (reversed layout) changes.
 */
class ChapterTransitionPolicyTest {

    // Chapters 1, 2, 3 in reading order; the reader is in chapter 2.
    private val chapterCount = 3
    private val current = 1

    /** What the continuous reader does when the user reads forward out of [current]. */
    private data class ForwardRead(val appended: Int?, val prepended: Int?, val markedRead: Int?)

    private fun readForward(from: Int): ForwardRead {
        val appended = nextChapterIndex(from, chapterCount)
        val prepended = previousChapterIndex(from, chapterCount)
        // Scrolling forward lands in the appended chapter.
        val markedRead = appended?.takeIf { isForwardChapterTransition(from, it) }?.let { from }
        return ForwardRead(appended, prepended, markedRead)
    }

    private fun assertForwardRead(direction: Directions) {
        val result = readForward(current)
        assertEquals("$direction appends the next chapter", 2, result.appended)
        assertEquals("$direction prepends the previous chapter", 0, result.prepended)
        assertEquals("$direction marks the outgoing chapter read", 1, result.markedRead)
        // Scrolling back into the prepended chapter marks nothing.
        assertFalse("$direction backward", isForwardChapterTransition(current, result.prepended!!))
    }

    @Test
    fun `left to right appends next chapter and marks the outgoing chapter read`() {
        assertFalse(isReversedReadingDirection(Directions.LEFT_TO_RIGHT))
        assertForwardRead(Directions.LEFT_TO_RIGHT)
    }

    @Test
    fun `right to left appends next chapter and marks the outgoing chapter read`() {
        assertTrue(isReversedReadingDirection(Directions.RIGHT_TO_LEFT))
        assertForwardRead(Directions.RIGHT_TO_LEFT)
    }

    @Test
    fun `top to bottom appends next chapter and marks the outgoing chapter read`() {
        assertFalse(isReversedReadingDirection(Directions.TOP_TO_BOTTOM))
        assertForwardRead(Directions.TOP_TO_BOTTOM)
    }

    @Test
    fun `bottom to top appends next chapter and marks the outgoing chapter read`() {
        assertTrue(isReversedReadingDirection(Directions.BOTTOM_TO_TOP))
        assertForwardRead(Directions.BOTTOM_TO_TOP)
    }

    @Test
    fun `ends of the list have no neighbour`() {
        assertNull(nextChapterIndex(2, chapterCount))
        assertNull(previousChapterIndex(0, chapterCount))
        assertNull(readForward(2).markedRead)
    }

    @Test
    fun `unknown index has no neighbours`() {
        assertNull(nextChapterIndex(-1, chapterCount))
        assertNull(previousChapterIndex(-1, chapterCount))
        assertNull(nextChapterIndex(3, chapterCount))
        assertNull(nextChapterIndex(0, 0))
    }

    @Test
    fun `return trip does not complete the middle chapter`() {
        // 1 -> 2 completes 1; 2 -> 1 completes nothing; 1 -> 2 completes 1 again.
        val events = listOf(0 to 1, 1 to 0, 0 to 1)
        assertEquals(2, events.count { (from, to) -> isForwardChapterTransition(from, to) })
    }

    @Test
    fun `unknown or identical indices are not forward`() {
        assertFalse(isForwardChapterTransition(-1, 1))
        assertFalse(isForwardChapterTransition(0, -1))
        assertFalse(isForwardChapterTransition(1, 1))
    }

    @Test
    fun `chapter picker jump to a later chapter is forward`() {
        assertTrue(isForwardChapterTransition(0, 2))
        assertFalse(isForwardChapterTransition(2, 0))
    }

    @Test
    fun `a rebuilt reader stays on the chapter it was scrolled to`() {
        assertTrue(isChapterLeftByScrolling("1", "2", selectedHasPages = true))
        assertFalse(isChapterLeftByScrolling("2", "2", selectedHasPages = true))
        assertFalse(isChapterLeftByScrolling("1", "2", selectedHasPages = false))
    }

    private fun chapter(name: String, group: String?) =
        MangaChapter(name, "/$name/$group", sChapter = SChapter.create(), scanlator = group)

    private fun List<MangaChapter>.names() = map { "${it.number}/${it.scanlator}" }

    /** Chapter 2 came twice, once per group, before chapter 3. */
    @Test
    fun `every chapter is read once, in the version being read`() {
        val list = (1..3).flatMap { listOf(chapter("Ch. $it", "Unofficial"), chapter("Ch. $it - (1r0n)", "Official")) }
        assertEquals(listOf("Ch. 1/Unofficial", "Ch. 2/Unofficial", "Ch. 3/Unofficial"), list.readOnce(list[0]).names())
        assertEquals(listOf("Ch. 1 - (1r0n)/Official", "Ch. 2 - (1r0n)/Official", "Ch. 3 - (1r0n)/Official"), list.readOnce(list[3]).names())
        assertEquals(list.readOnce(list[0]), list.readOnce(null))
    }

    @Test
    fun `a chapter only the other group has is not skipped`() {
        val list = listOf(chapter("Ch. 1", "A"), chapter("Ch. 2", "B"), chapter("Ch. 3", "A"), chapter("Ch. 3", "B"))
        assertEquals(listOf("Ch. 1/A", "Ch. 2/B", "Ch. 3/A"), list.readOnce(list[0]).names())
    }

    @Test
    fun `different chapters with the same number all stay`() {
        val list = listOf(
            chapter("Ch. 1", "A"), chapter("Ch. 1 - Extra", "A"),
            chapter("Ch. 2 Part 1", "A"), chapter("Ch. 2 Part 2", "B"),
            chapter("Vol. 1 Ch. 3", "A"), chapter("Vol. 2 Ch. 3", "B"),
            chapter("Ch. 4", "A"), chapter("Ch. 4.5", "B"),
            chapter("Oneshot", "A"), chapter("Afterword", "B"),
        )
        assertEquals(list, list.readOnce(list[0]))
    }
}
