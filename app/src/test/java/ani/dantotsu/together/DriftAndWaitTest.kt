package ani.dantotsu.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftAndWaitTest {
    private fun DriftControl.at(ahead: Long, now: Long, playing: Boolean = true, buffering: Boolean = false) =
        decide(100_000 + ahead, 100_000, playing, buffering, now)

    private fun DriftControl.speedAt(ahead: Long, now: Long): Float {
        assertFalse(at(ahead, now))
        return speed
    }

    @Test
    fun `lengths of one episode may differ a little`() {
        assertEquals(LengthMatch.UNKNOWN, compareLengths(0, 5))
        assertEquals(LengthMatch.CLOSE, compareLengths(1_440_000, 1_485_000))
        assertEquals(LengthMatch.DIFFERENT, compareLengths(1_440_000, 1_485_001))
    }

    @Test
    fun `a small gap closes by speed and doesn't flicker`() {
        val d = DriftControl()
        assertEquals(1f, d.speedAt(600, 0))
        assertEquals(0.95f, d.speedAt(700, 1))
        assertEquals(0.95f, d.speedAt(400, 2))
        assertEquals(1f, d.speedAt(250, 3))
        assertEquals(1f, d.speedAt(500, 4))
        assertEquals(1.05f, d.speedAt(-700, 5))
        assertEquals(1f, d.speedAt(300, 6)) // overshot
        assertEquals(0.95f, d.speedAt(4_000, 7))
    }

    @Test
    fun `a large gap is one seek, then a quiet moment`() {
        val d = DriftControl()
        d.at(700, 0)
        assertTrue(d.at(4_001, 1))
        assertEquals(1f, d.speed)
        assertFalse(d.at(4_001, 1_500))
        assertTrue(d.at(-5_001, 1_501))
    }

    @Test
    fun `paused and loading players go back to normal speed`() {
        for ((playing, buffering) in listOf(false to false, true to true)) {
            val d = DriftControl()
            d.at(700, 0)
            assertFalse(d.at(700, 1, playing, buffering))
            assertEquals(1f, d.speed)
        }
        assertTrue(DriftControl().at(9_000, 0, playing = false))
        assertFalse(DriftControl().at(9_000, 0, buffering = true))
    }

    @Test
    fun `a source that can't keep up is left alone until asked`() {
        val d = DriftControl()
        for (t in listOf(0L, 2_000L, 4_000L)) assertTrue(d.at(-9_000, t))
        assertFalse(d.at(-9_000, 6_000))
        assertTrue(d.gaveUp)
        assertFalse(d.at(-9_000, 60_000))
        d.retry()
        assertTrue(d.at(-9_000, 61_000))
        assertFalse(d.at(0, 63_000))
        assertFalse(d.gaveUp)
    }

    @Test
    fun `the gate waits for who isn't ready, with a limit`() {
        val g = WaitGate()
        assertFalse(g.holds(listOf("a"), 0))
        g.arm(0)
        assertTrue(g.holds(listOf("a"), 29_999))
        assertFalse(g.holds(listOf("a"), 30_000))
        assertFalse(g.holds(listOf("a"), 30_001))
        g.arm(40_000)
        assertFalse(g.holds(emptyList(), 40_000))
    }

    @Test
    fun `after a seek the gate gives others time to say they load`() {
        val g = WaitGate()
        g.arm(0, settleMs = 800, ignore = setOf("away"))
        assertTrue(g.holds(emptyList(), 799))
        assertEquals(1, g.nextCheckMs(799))
        assertTrue(g.holds(listOf("a", "away"), 800))
        assertEquals(29_200, g.nextCheckMs(800))
        assertFalse(g.holds(listOf("away"), 900))
    }
}
