package ani.dantotsu.media.novel.novelreader

import org.junit.Assert.assertEquals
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
}
