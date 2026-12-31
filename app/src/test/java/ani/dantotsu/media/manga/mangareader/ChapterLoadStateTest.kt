package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.media.manga.MangaChapter
import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page between two chapters stops its loader when the next one can't load. */
class ChapterLoadStateTest {

    private fun chapter(n: String) = MangaChapter(number = n, link = n, sChapter = SChapter.create())

    @Test
    fun `a failed load ends the loader and a retry starts it again`() {
        val page = ReaderItem.Transition(chapter("1"), chapter("2"), isLoading = true)

        assertTrue(page.loadChanged(nowFailed = true))
        assertFalse(page.isLoading)
        assertFalse("drawn once per change", page.loadChanged(nowFailed = true))

        assertTrue(page.loadChanged(nowFailed = false))
        assertTrue(page.isLoading)
    }
}
