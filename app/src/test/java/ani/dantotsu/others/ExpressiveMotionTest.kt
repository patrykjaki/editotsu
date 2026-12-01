package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveMotionTest {

    @Test
    fun `reduced motion scale zero disables animations`() {
        assertFalse(isMotionEnabled(0f))
        assertFalse(isMotionEnabled(-1f))
        assertTrue(isMotionEnabled(0.5f))
        assertTrue(isMotionEnabled(1f))
    }

    @Test
    fun `shared axis direction reflects segment order`() {
        assertEquals(1, sharedAxisDirection(0, 1))
        assertEquals(1, sharedAxisDirection(0, 2))
        assertEquals(-1, sharedAxisDirection(2, 0))
        assertEquals(-1, sharedAxisDirection(1, 0))
        assertEquals(0, sharedAxisDirection(1, 1))
    }

    @Test
    fun `shared axis offset respects direction and rtl`() {
        assertEquals(60f, sharedAxisOffsetPx(1, 60f, isRtl = false), 0.001f)
        assertEquals(-60f, sharedAxisOffsetPx(-1, 60f, isRtl = false), 0.001f)
        assertEquals(-60f, sharedAxisOffsetPx(1, 60f, isRtl = true), 0.001f)
        assertEquals(60f, sharedAxisOffsetPx(-1, 60f, isRtl = true), 0.001f)
        assertEquals(0f, sharedAxisOffsetPx(0, 60f, isRtl = false), 0.001f)
    }
}
