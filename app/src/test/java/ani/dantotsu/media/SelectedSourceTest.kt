package ani.dantotsu.media

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectedSourceTest {
    private val before = listOf("Alpha", "Beta", "Local", "Downloaded")
    private val reordered = listOf("Beta", "Gamma", "Alpha", "Local", "Downloaded")

    @Test
    fun `a saved name follows its source when the list is reordered or grows`() {
        assertEquals(2, SelectedSource.resolve("Alpha", 0, reordered))
        assertEquals(0, SelectedSource.resolve("Beta", 1, reordered))
        assertEquals(4, SelectedSource.resolve("Downloaded", 3, reordered))
    }

    @Test
    fun `without a name or with a removed source the saved position stays`() {
        assertEquals(1, SelectedSource.resolve(null, 1, reordered))
        assertEquals(1, SelectedSource.resolve("Removed", 1, reordered))
    }

    @Test
    fun `a name is only recorded from a loaded list and a valid position`() {
        assertEquals("Beta", SelectedSource.nameFor(1, before, listReady = true))
        assertEquals(null, SelectedSource.nameFor(1, before, listReady = false))
        assertEquals(null, SelectedSource.nameFor(9, before, listReady = true))
    }

    /** A title once opened from Downloads looked empty for good after its episodes were deleted. */
    @Test
    fun `downloaded episodes are only the source of a title when picked by hand`() {
        assertEquals(true, SelectedSource.isPassing("Downloaded", picked = false))
        assertEquals(false, SelectedSource.isPassing("Downloaded", picked = true))
        assertEquals(false, SelectedSource.isPassing("Alpha", picked = false))
        assertEquals(true, SelectedSource.isStale("Downloaded", before) { false })
        assertEquals(false, SelectedSource.isStale("Downloaded", before) { true })
        assertEquals("nothing else to use", false, SelectedSource.isStale("Downloaded", listOf("Local", "Downloaded")) { false })
        assertEquals(false, SelectedSource.isStale("Alpha", before) { false })
    }

    /** A title opened before the first extension was installed stayed on Local for good. */
    @Test
    fun `a title never stays on local files`() {
        assertEquals(null, SelectedSource.nameFor(0, listOf("Local", "Downloaded"), listReady = true))
        assertEquals("Downloaded", SelectedSource.nameFor(1, listOf("Local", "Downloaded"), listReady = true))
        assertEquals(0, SelectedSource.resolve("Local", 0, before))
        assertEquals("the last of three was removed", 0, SelectedSource.resolve("Gone", 2, before))
        assertEquals(3, SelectedSource.resolve("Downloaded", 0, before))
        assertEquals(listOf(true, true, false), listOf(null, "Local", "Loads later").map(SelectedSource::isUnnamed))
    }

    @Test
    fun `a source that is not loaded yet stays the choice`() {
        assertTrue(SelectedSource.isAway("Plugin", "Other"))
        assertTrue(SelectedSource.isAway("Plugin", null))
        assertFalse(SelectedSource.isAway("Plugin", "Plugin"))
        assertFalse(SelectedSource.isAway(null, "Other"))
    }
}
