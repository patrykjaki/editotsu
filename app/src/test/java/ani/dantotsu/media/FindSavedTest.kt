package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A finished show has nothing to continue, so a widget's play button opens what was opened last. */
class FindSavedTest {
    private fun episode(saved: String?, vararg keys: String) =
        MediaNameAdapter.findSaved(saved, keys.asList(), { it }, MediaNameAdapter::findEpisodeNumber)

    @Test
    fun `the saved episode is found by its key`() = assertEquals("12", episode("12", "1", "2", "12"))

    @Test
    fun `another source writes the same episode differently`() = assertEquals("Episode 3", episode("3", "Episode 2", "Episode 3"))

    @Test
    fun `nothing is opened when nothing was saved or it is gone`() {
        assertNull(episode(null, "1"))
        assertNull(episode("", "1"))
        assertNull(episode("7", "1", "2"))
    }

    @Test
    fun `chapters are found by their number`() = assertEquals(
        "Vol.2 Chapter 10",
        MediaNameAdapter.findSaved("Chapter 10", listOf("Vol.1 Chapter 9", "Vol.2 Chapter 10"), { it }, MediaNameAdapter::findChapterNumber),
    )
}
