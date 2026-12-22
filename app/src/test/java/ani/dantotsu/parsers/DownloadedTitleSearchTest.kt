package ani.dantotsu.parsers

import ani.dantotsu.download.DownloadedType
import ani.dantotsu.media.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadedTitleSearchTest {

    private fun downloads(vararg titles: String) =
        titles.map { DownloadedType(it, "1", MediaType.ANIME) }

    @Test
    fun `closest title comes first, others stay out`() {
        val found = downloads("Mushoku Tensei II", "Mushoku Tensei", "Frieren").titlesLike("mushoku tensei")
        assertEquals("Mushoku Tensei", found.first())
        assertEquals(false, "Frieren" in found)
    }

    @Test
    fun `a title with several downloads is found once`() {
        assertEquals(listOf("Frieren"), downloads("Frieren", "Frieren").titlesLike("Frieren"))
    }

    @Test
    fun `no downloads, no results`() {
        assertEquals(emptyList<String>(), downloads().titlesLike("Frieren"))
    }
}
