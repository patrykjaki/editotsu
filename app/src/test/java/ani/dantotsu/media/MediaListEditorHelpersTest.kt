package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.FuzzyDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaListEditorHelpersTest {

    private val enShortMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec", ""
    )

    @Test
    fun `empty or null dates format as empty string`() {
        assertEquals("", formatListEditorDate(null, enShortMonths))
        assertEquals("", formatListEditorDate(FuzzyDate(), enShortMonths))
    }

    @Test
    fun `full and partial dates use compact short month`() {
        assertEquals("28 Sep 2026", formatListEditorDate(FuzzyDate(2026, 9, 28), enShortMonths))
        assertEquals("Feb 2026", formatListEditorDate(FuzzyDate(2026, 2, null), enShortMonths))
        assertEquals("2026", formatListEditorDate(FuzzyDate(2026, null, null), enShortMonths))
    }

    @Test
    fun `out of range month does not throw`() {
        assertEquals("28 2026", formatListEditorDate(FuzzyDate(2026, 13, 28), enShortMonths))
        assertEquals("28 2026", formatListEditorDate(FuzzyDate(2026, 0, 28), enShortMonths))
    }

    @Test
    fun `list membership detects either status or list id`() {
        assertFalse(isMediaOnUserList(null, null))
        assertTrue(isMediaOnUserList("CURRENT", null))
        assertTrue(isMediaOnUserList(null, 42))
        assertTrue(isMediaOnUserList("COMPLETED", 42))
    }

    @Test
    fun `progress stepping clamps to zero and total or fallback cap`() {
        assertEquals(0, stepProgressValue(null, -1, 12))
        assertEquals(1, stepProgressValue(null, 1, 12))
        assertEquals(12, stepProgressValue(12, 1, 12))
        assertEquals(11, stepProgressValue(12, -1, 12))
        assertEquals(DEFAULT_PROGRESS_MAX, stepProgressValue(DEFAULT_PROGRESS_MAX, 1, null))
    }

    @Test
    fun `stepper enable bounds follow zero and upper cap`() {
        assertFalse(canDecrementProgress(null))
        assertFalse(canDecrementProgress(0))
        assertTrue(canDecrementProgress(1))

        assertTrue(canIncrementProgress(null, 12))
        assertTrue(canIncrementProgress(11, 12))
        assertFalse(canIncrementProgress(12, 12))
        assertTrue(canIncrementProgress(12, null))
        assertFalse(canIncrementProgress(DEFAULT_PROGRESS_MAX, null))
    }
}
