package ani.dantotsu.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * Removing one title only ever deletes the folder of that title. A sweep of "folders the index
 * doesn't know" once ran when that folder was already gone, and took downloads of another
 * install or from before a reinstall with it.
 */
class DownloadMaintenanceFenceTest {
    private val code = generateSequence(File(System.getProperty("user.dir")!!)) { it.parentFile }
        .map { File(it, "app/src/main/java/ani/dantotsu/download/DownloadsManager.kt") }
        .first { it.exists() }.readText()

    @Test
    fun `removing a title deletes its own folder and looks at no other`() {
        val body = code.substringAfter("fun removeMedia(").substringBefore("\n    }\n")
        assertEquals(1, Regex("deleteRecursively\\(").findAll(body).count())
        assertFalse(body.contains("listFiles"))
        assertFalse("no clean-up of unknown folders", code.contains("cleanDownload"))
    }
}
