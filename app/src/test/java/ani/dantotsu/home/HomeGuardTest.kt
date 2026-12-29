package ani.dantotsu.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Fixed bugs of the main screens that a line of code brings back. */
class HomeGuardTest {
    private fun source(path: String) = File("src/main/java/ani/dantotsu/$path").readText()

    @Test
    fun `a title asked for without internet is not dropped silently`() {
        val main = source("MainActivity.kt")
        assertTrue("putExtra(NoInternet.EXTRA_DROPPED, dropped)" in main)
        assertTrue("else if (dropped)" in main)
        val offline = source("home/NoInternet.kt").substringAfter("getBooleanExtra(EXTRA_DROPPED").substringBefore("\n    }")
        assertTrue("R.string.no_internet_connection" in offline)
    }

    @Test
    fun `no picture comes from a link shortener`() {
        val found = File("src/main/java").walkTopDown().filter { it.extension == "kt" && "//bit.ly/" in it.readText() }
        assertEquals(emptyList<String>(), found.map { it.name }.toList())
    }
}
