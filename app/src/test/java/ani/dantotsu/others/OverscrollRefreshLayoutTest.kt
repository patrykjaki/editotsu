package ani.dantotsu.others

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverscrollRefreshLayoutTest {

    @Test
    fun armsOnlyOncePullReachesTriggerDistance() {
        val trigger = 240f
        assertFalse(OverscrollRefreshLayout.nextArmedState(false, 0f, trigger))
        assertFalse(OverscrollRefreshLayout.nextArmedState(false, 239f, trigger))
        assertTrue(OverscrollRefreshLayout.nextArmedState(false, 240f, trigger))
        assertTrue(OverscrollRefreshLayout.nextArmedState(false, 320f, trigger))
    }

    @Test
    fun disarmsOnlyAfterPullingBackPastHysteresis() {
        val trigger = 240f
        // Stays armed near the threshold to avoid jittery re-triggers.
        assertTrue(OverscrollRefreshLayout.nextArmedState(true, 239f, trigger))
        assertTrue(OverscrollRefreshLayout.nextArmedState(true, 170f, trigger))
        // Cancels cleanly once the user drags back up past 70%.
        assertFalse(OverscrollRefreshLayout.nextArmedState(true, 160f, trigger))
        assertFalse(OverscrollRefreshLayout.nextArmedState(true, 0f, trigger))
    }
}
