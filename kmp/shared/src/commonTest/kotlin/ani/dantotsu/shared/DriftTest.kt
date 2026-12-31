package ani.dantotsu.shared

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DriftTest {
    @Test
    fun startsWithTheWholePictureInTheMiddle() = assertEquals(Drift.Part(1f, 0.5f, 0.5f), Drift(25_000, Random(1)).on(0))

    @Test
    fun staysInsideThePictureAndNeverJumps() {
        val drift = Drift(25_000, Random(7))
        var last = drift.on(0)
        repeat(20_000) {
            val part = drift.on(33)
            assertTrue(part.size in Drift.CLOSEST..1f && part.x in 0f..1f && part.y in 0f..1f, "$part")
            assertTrue(abs(part.size - last.size) < 0.01f && abs(part.x - last.x) < 0.01f && abs(part.y - last.y) < 0.01f, "$last to $part")
            last = part
        }
    }

    @Test
    fun takesAsLongAsOnAndroid() = assertEquals(25_000, Drift.turnMs(1f))
}
