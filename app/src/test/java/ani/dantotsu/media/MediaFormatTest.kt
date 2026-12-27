package ani.dantotsu.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFormatTest {
    /** Everything that is read and is no novel belongs to the manga sources, also without a format (MyAnimeList). */
    @Test
    fun `only novels are novels`() {
        for (format in listOf("NOVEL", "LIGHT_NOVEL", "LOCAL_NOVEL")) assertTrue(emptyMedia().also { it.format = format }.isNovel())
        for (format in listOf("MANGA", "ONE_SHOT", "ONE SHOT", "MANHWA", "MANHUA", "DOUJINSHI", null)) {
            assertFalse(emptyMedia().also { it.format = format }.isNovel())
        }
    }
}
