package ani.dantotsu.settings.extensionprefs

import org.junit.Assert.assertEquals
import org.junit.Test

class SliderStepTest {
    @Test
    fun `a step that misses the maximum is not used`() {
        assertEquals(5f, sliderStep(0, 100, 5), 0f)
        assertEquals(1f, sliderStep(1, 100, 5), 0f)
        assertEquals(1f, sliderStep(0, 100, 0), 0f)
    }
}
