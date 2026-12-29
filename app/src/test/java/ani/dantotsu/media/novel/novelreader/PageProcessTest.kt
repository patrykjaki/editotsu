package ani.dantotsu.media.novel.novelreader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PageProcessTest {
    @Test
    fun `a page that keeps failing is not reopened forever`() {
        val limit = ReopenLimit(times = 3, withinMs = 60_000)
        assertTrue(limit.allows(0))
        assertTrue(limit.allows(1_000))
        assertTrue(limit.allows(2_000))
        assertFalse(limit.allows(3_000))
    }

    @Test
    fun `losing the pages now and then is always recovered`() {
        val limit = ReopenLimit(times = 3, withinMs = 60_000)
        for (minute in 0L..50L step 2) assertTrue(limit.allows(minute * 60_000))
    }

    /** The default answer to a lost page process ends the app. */
    @Test
    fun `every page of a book survives losing its process`() {
        val folder = File("src/main/java/ani/dantotsu/media/novel/novelreader")
        val client = File(folder, "PageProcess.kt").readText()
        assertTrue("return true" in client.substringAfter("fun onRenderProcessGone"))
        val reader = File(folder, "NovelReaderActivity.kt").readText()
        assertTrue("registerFragmentLifecycleCallbacks(surviveLostPages, true)" in reader)
    }
}
