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
    fun dampedOffsetIsMonotonicAndBounded() {
        val max = 132f
        assertEquals(0f, OverscrollRefreshLayout.dampedOffset(0f, max), 0.001f)
        val a = OverscrollRefreshLayout.dampedOffset(100f, max)
        val b = OverscrollRefreshLayout.dampedOffset(300f, max)
        val c = OverscrollRefreshLayout.dampedOffset(2000f, max)
        assertTrue(a > 0f && a < b && b < c && c <= max)
    }

    @Test
    fun pillExtendsAndStretchScaleStaysSubtle() {
        val minW = 72f
        val armedW = 384f
        val maxW = 900f
        assertEquals(minW, OverscrollRefreshLayout.pillWidthPx(0f, minW, armedW, maxW), 0.001f)
        assertEquals(armedW, OverscrollRefreshLayout.pillWidthPx(1f, minW, armedW, maxW), 0.001f)
        assertTrue(OverscrollRefreshLayout.pillWidthPx(2f, minW, armedW, maxW) > armedW)
        assertEquals(1f, OverscrollRefreshLayout.stretchScaleY(0f), 0.0001f)
        assertEquals(1.055f, OverscrollRefreshLayout.stretchScaleY(1f), 0.0001f)
    }
}
