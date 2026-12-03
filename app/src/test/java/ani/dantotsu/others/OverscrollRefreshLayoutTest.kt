package ani.dantotsu.others

import org.junit.Assert.assertEquals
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
        assertTrue(OverscrollRefreshLayout.nextArmedState(true, 239f, trigger))
        assertTrue(OverscrollRefreshLayout.nextArmedState(true, 170f, trigger))
        assertFalse(OverscrollRefreshLayout.nextArmedState(true, 160f, trigger))
        assertFalse(OverscrollRefreshLayout.nextArmedState(true, 0f, trigger))
    }

    @Test
    fun dampedDropIsMonotonicAndBounded() {
        val max = 240f
        assertEquals(0f, OverscrollRefreshLayout.dampedDrop(0f, max), 0.001f)
        val a = OverscrollRefreshLayout.dampedDrop(100f, max)
        val b = OverscrollRefreshLayout.dampedDrop(300f, max)
        val c = OverscrollRefreshLayout.dampedDrop(2000f, max)
        assertTrue(a > 0f && a < b && b < c && c <= max)
    }

    @Test
    fun badgeScaleExpandsFromMinToFullAtThreshold() {
        assertEquals(0.25f, OverscrollRefreshLayout.badgeScale(0f), 0.001f)
        assertEquals(0.625f, OverscrollRefreshLayout.badgeScale(0.5f), 0.001f)
        assertEquals(1.0f, OverscrollRefreshLayout.badgeScale(1.0f), 0.001f)
        assertEquals(1.0f, OverscrollRefreshLayout.badgeScale(1.3f), 0.001f)
    }
}
