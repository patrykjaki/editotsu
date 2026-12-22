package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactCountTest {
    @Test
    fun readsLikeLikeCounts() {
        assertEquals("0", compactCount(0))
        assertEquals("950", compactCount(950))
        assertEquals("1k", compactCount(1_000))
        assertEquals("1.2k", compactCount(1_234))
        assertEquals("38k", compactCount(38_412))
        assertEquals("1.4M", compactCount(1_400_000))
        assertEquals("2M", compactCount(2_000_000))
    }

    @Test
    fun relationEnumsReadAsSentenceCase() {
        assertEquals("Side story", relationLabel("SIDE_STORY"))
        assertEquals("Cancelled", relationLabel("CANCELLED"))
        assertEquals("Painting Assistance (ep 3)", relationLabel("Painting Assistance (ep 3)"))
    }

    @Test
    fun scoresReadWithOneDecimal() {
        assertEquals("8.2", oneDecimal("8.19"))
        assertEquals("8.0", oneDecimal("8"))
        assertEquals("N/A", oneDecimal("N/A"))
    }
}
