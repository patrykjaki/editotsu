package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class StepProgressTest {

    @Test
    fun `the first step counts as done and the last fills the bar`() {
        assertEquals(1f / 7, stepsDone(0f, 7), 0.001f)
        assertEquals(3.25f / 7, stepsDone(2.25f, 7), 0.001f)
        assertEquals(1f, stepsDone(6f, 7), 0f)
    }
}
