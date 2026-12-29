package ani.dantotsu.parsers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A download that was cut off leaves its folder behind; it must not be offered as an episode. */
class FinishedDownloadTest {

    @Test
    fun `a folder the index does not know is not an episode`() {
        assertTrue(isFinishedDownload("1", listOf("1", "2")))
        assertFalse(isFinishedDownload("3", listOf("1", "2")))
        assertFalse(isFinishedDownload("1", emptyList()))
    }

    @Test
    fun `a folder the file provider numbered still counts`() {
        assertTrue(isFinishedDownload("OVA (1)", listOf("OVA")))
        assertFalse(isFinishedDownload("Episode 11", listOf("Episode 1")))
    }

    @Test
    fun `a failed download takes its folder back only when it made it`() {
        val service = File("src/main/java/ani/dantotsu/download/anime/AnimeDownloaderService.kt").readText()
        assertTrue("queryDownload(entry) || outputDir.listFiles().isEmpty()" in service)
        assertTrue("if (!ownFolder) task.discardPartial = { outputFile.delete() }" in service)
        assertTrue("task.discardPartial?.invoke()" in service.substringAfter("Logger.log(\"Download failed: \${e.message}\")"))
    }
}
