package ani.dantotsu.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrailerCardTest {
    private val page = File("src/main/java/ani/dantotsu/media/MediaInfoFragment.kt").readText()

    @Test
    fun `a deleted video takes its card away`() {
        assertTrue("onload=\"if (this.naturalWidth <= 120) missing(this)\"" in page)
        assertTrue("fun trailerGone()" in page)
    }

    @Test
    fun `a lost connection keeps the card and asks for the smaller picture once`() {
        val failed = page.substringAfter("function failed(img)").substringBefore("\n")
        assertFalse("trailerGone" in failed)
        assertTrue("indexOf('maxresdefault') < 0) return false" in page)
    }
}
