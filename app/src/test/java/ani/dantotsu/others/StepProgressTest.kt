package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class StepProgressTest {

    @Test
    fun currentStepIsFullAndTheNextFillsWithTheSwipe() {
        assertEquals(1f, stepFill(0f, 0), 0f)
        assertEquals(0f, stepFill(0f, 1), 0f)
        assertEquals(0.25f, stepFill(2.25f, 3), 0.001f)
        assertEquals(1f, stepFill(6f, 6), 0f)
    }
}
