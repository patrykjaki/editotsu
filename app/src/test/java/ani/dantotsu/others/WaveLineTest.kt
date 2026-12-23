package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WaveLineTest {
    @Test
    fun `flat when still and never higher than its height`() {
        for (x in 0..500) {
            assertEquals(0f, WaveLine.offset(x.toFloat(), 0.4f, 0f, 2.75f), 0f)
            assertTrue(abs(WaveLine.offset(x.toFloat(), 0.4f, 1f, 2.75f)) <= WaveLine.HEIGHT_DP * 2.75f + 0.001f)
        }
    }

    @Test
    fun `repeats without a jump`() {
        assertEquals(WaveLine.offset(70f, 0f, 1f, 2.75f), WaveLine.offset(70f, 1f, 1f, 2.75f), 0.01f)
    }
}
