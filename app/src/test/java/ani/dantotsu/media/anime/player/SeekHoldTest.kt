package ani.dantotsu.media.anime.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekHoldTest {
    private val hold = SeekHold()

    @Test
    fun `playback is shown as it comes`() {
        assertTrue(hold.shows(1_000, 0))
        assertTrue(hold.shows(1_250, 250))
    }

    @Test
    fun `nothing moves the bar under the finger`() {
        hold.shows(23_000, 0)
        hold.grab()
        assertFalse(hold.shows(23_250, 250))
        assertFalse(hold.shows(23_500, 10_000))
    }

    @Test
    fun `the old place is not shown again after letting go`() {
        hold.shows(23_000, 0)
        hold.grab()
        hold.release(54_000, 100)
        assertFalse(hold.shows(23_250, 200))
        assertFalse(hold.shows(23_500, 400))
        assertTrue(hold.shows(50_000, 600)) // the key frame before the target
        assertTrue(hold.shows(50_250, 850))
    }

    @Test
    fun `seeking back a little counts as arrived`() {
        hold.shows(23_000, 0)
        hold.grab()
        hold.release(21_000, 100)
        assertTrue(hold.shows(20_000, 300))
    }

    @Test
    fun `a clock that slips back a little is not a landed seek`() {
        hold.shows(23_000, 0)
        hold.grab()
        hold.release(54_000, 100)
        assertFalse(hold.shows(22_990, 200))
        assertTrue(hold.shows(54_000, 400))
    }

    @Test
    fun `a seek that never lands lets the bar go`() {
        hold.shows(23_000, 0)
        hold.grab()
        hold.release(54_000, 0)
        assertFalse(hold.shows(23_250, 2_900))
        assertTrue(hold.shows(23_500, 3_000))
    }

    @Test
    fun `a cancelled drag shows playback again`() {
        hold.shows(23_000, 0)
        hold.grab()
        hold.release(null, 100)
        assertTrue(hold.shows(23_250, 200))
    }
}
