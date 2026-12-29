package ani.dantotsu.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** "Clear queue" and "delete all" against downloads that are being started at the same moment. */
class ClearQueueTest {
    private fun source(path: String) = File("src/main/java/ani/dantotsu/$path").readText()
    private val services = listOf("download/anime/AnimeDownloaderService.kt", "download/novel/NovelDownloaderService.kt")

    @Test
    fun `the page leaves clearing to the services`() {
        val clear = source("settings/DownloadQueueActivity.kt")
            .substringAfter("private fun clearAllQueues()").substringBefore("\n    }")
        assertFalse("downloadQueue.clear()" in clear)
        assertTrue("AnimeDownloaderService.ACTION_CANCEL_ALL_DOWNLOADS" in clear)
        assertTrue("NovelDownloaderService.ACTION_CANCEL_ALL_DOWNLOADS" in clear)
    }

    @Test
    fun `a task taken from the queue before a cancel does not start after it`() {
        services.map(::source).forEach { service ->
            assertTrue("polledAt = cancelCount" in service)
            assertTrue("if (polledAt != cancelCount)" in service)
            assertTrue("cancelCount++" in service.substringAfter("fun snapshotPurgeScope()").substringBefore("PurgeSnapshot(jobs"))
            assertTrue("cancelCount++" in service.substringAfter("fun cancelAllUnderLock()").substringBefore("override fun onTimeout"))
        }
    }

    @Test
    fun `a download queued during a purge does not make it fail`() {
        services.map(::source).forEach { service ->
            val settle = service.substringAfter("fun settlePurgeScope(").substringBefore("\n    }")
            assertFalse("downloadQueue.isEmpty()" in settle)
        }
    }

    /** On a scope of its own it still wrote into the folder that "delete all" was deleting. */
    @Test
    fun `a novel download saves its details inside its own job`() {
        val novel = source("download/novel/NovelDownloaderService.kt")
        assertTrue("private fun CoroutineScope.saveMediaInfo(" in novel)
        assertFalse("launchIO" in novel)
    }
}
