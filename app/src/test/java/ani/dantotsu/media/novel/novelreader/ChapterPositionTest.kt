package ani.dantotsu.media.novel.novelreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterPositionTest {
    private val order = listOf("cover.xhtml", "c1.xhtml", "c1b.xhtml", "c2.xhtml")

    @Test
    fun `the last chapter ends at the end of the book`() {
        assertEquals(listOf(0.0 to 0.4, 0.4 to 0.8, 0.8 to 1.0), chapterSpans(listOf(0.0, 0.4, 0.8)))
        assertEquals(emptyList<Pair<Double, Double>>(), chapterSpans(emptyList()))
    }

    @Test
    fun `contents that point into a file still find their chapter`() {
        val entries = listOf("c1.xhtml#start", "c2.xhtml#start")
        assertEquals(0, chapterEntryAt(entries, order, "c1.xhtml"))
        assertEquals(1, chapterEntryAt(entries, order, "c2.xhtml"))
    }

    @Test
    fun `a chapter of several files stays the same chapter`() {
        assertEquals(0, chapterEntryAt(listOf("c1.xhtml", "c2.xhtml"), order, "c1b.xhtml"))
    }

    @Test
    fun `pages before the first chapter belong to none`() {
        assertEquals(-1, chapterEntryAt(listOf("c1.xhtml", "c2.xhtml"), order, "cover.xhtml"))
        assertEquals(-1, chapterEntryAt(listOf("c1.xhtml"), order, "other.xhtml"))
    }

    @Test
    fun `of several chapters in one file the chosen one stays`() {
        val entries = listOf("c1.xhtml#a", "c1.xhtml#b", "c2.xhtml")
        assertEquals(1, chapterEntryAt(entries, order, "c1.xhtml", selected = 1))
        assertEquals(0, chapterEntryAt(entries, order, "c1.xhtml", selected = 2))
    }

    /** The slider stands at chapter / count: letting go there must not lead to another chapter. */
    @Test
    fun `every chapter finds itself again`() {
        for (count in listOf(1, 3, 100, 777)) for (chapter in 0 until count) {
            assertEquals(chapter, chapterAt((chapter.toFloat() / count).toDouble(), count))
        }
        assertEquals(99, chapterAt(1.0, 100))
    }

    @Test
    fun `the last page is the end of the book`() {
        fun paged(x: Double) = isScrolledToEnd(x, 400.0, 2000.0, 0.0, 800.0, 830.0, paged = true)
        assertTrue(paged(1600.0))
        assertTrue(paged(1598.7)) // rounded to the screen's pixels
        assertTrue(paged(-1600.0)) // right to left
        assertFalse(paged(1200.0))
    }

    @Test
    fun `a scrolled book ends at its last line`() {
        fun scrolled(y: Double) = isScrolledToEnd(0.0, 400.0, 400.0, y, 800.0, 8000.0, paged = false)
        assertTrue(scrolled(7200.0))
        assertTrue(scrolled(7198.5))
        assertFalse(scrolled(6900.0))
        assertFalse(isScrolledToEnd(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, paged = false))
    }
}
