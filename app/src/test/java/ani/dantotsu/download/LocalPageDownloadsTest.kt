package ani.dantotsu.download

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalPageDownloadsTest {
    /** The Local source reads the local folder, so a download opened with it showed no episodes. */
    @Test
    fun `downloads on the local page open as downloads`() {
        val click = File("src/main/java/ani/dantotsu/offline/LocalFragment.kt").readText()
            .substringAfter("override fun onItemClick(").substringBefore("\n    }")
        assertTrue("it.type == DOWNLOADED" in click)
        assertTrue("openDownload(download, asFiles)" in click)
    }
}
