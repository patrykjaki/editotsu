package ani.dantotsu.media.manga

import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterNameTest {
    private fun name(number: String, title: String?) =
        MangaChapter(number, "", title, sChapter = SChapter.create()).displayName()

    @Test
    fun `a name given twice is shown once`() {
        assertEquals("Vol.1 Ch.1 - The Start", name("Vol.1 Ch.1 - The Start", "Vol.1 Ch.1 - The Start"))
    }

    @Test
    fun `a bare number reads as a chapter`() {
        assertEquals("Chapter 12", name("12", null))
        assertEquals("Chapter 12", name("12", "null"))
        assertEquals("Chapter 12.5: Extra", name("12.5", "Extra"))
    }
}
