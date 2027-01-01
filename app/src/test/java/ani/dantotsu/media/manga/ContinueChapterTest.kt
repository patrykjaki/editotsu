package ani.dantotsu.media.manga

import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueChapterTest {
    private fun chapter(name: String, group: String? = null) = MangaChapter(name, "/$name/$group", sChapter = SChapter.create(), scanlator = group)
    private val five = (1..5).map { chapter("Chapter $it") }

    private fun next(chapters: List<MangaChapter> = five, progress: Int? = null, last: String? = null, number: String? = null, read: Map<String, Float> = emptyMap()) =
        ContinueChapter.find(chapters, progress, last, number, read::get)?.let { it.number + (it.scanlator?.let { group -> "/$group" } ?: "") }

    @Test
    fun `it begins with the first and goes on after the list's`() {
        assertEquals("Chapter 1", next())
        assertEquals("Chapter 4", next(progress = 3))
        assertNull(next(progress = 5))
    }

    @Test
    fun `what was opened here counts when it is further`() {
        assertEquals("Chapter 4", next(progress = 1, last = "Chapter 4"))
        assertEquals("Chapter 4", next(progress = 1, last = null, number = "4"))
        assertEquals("Chapter 3", next(progress = 2, last = "Chapter 2"))
    }

    @Test
    fun `one that is nearly over counts as read`() {
        assertEquals("Chapter 2", next(last = "Chapter 2", read = mapOf("Chapter 2" to 0.5f)))
        assertEquals("Chapter 3", next(last = "Chapter 2", read = mapOf("Chapter 2" to 0.95f)))
        assertNull(next(last = "Chapter 5", read = mapOf("Chapter 5" to 1f)))
    }

    @Test
    fun `it stays with the group that was read`() {
        val two = (1..3).flatMap { listOf(chapter("Chapter $it", "A"), chapter("Chapter $it", "B")) }
        assertEquals("Chapter 1/A", next(two))
        assertNull(next(two, progress = 3))
        // The name alone doesn't tell the group, so it is the first one with it.
        assertEquals("Chapter 2/A", next(two, progress = 1, last = "Chapter 1"))
    }
}
