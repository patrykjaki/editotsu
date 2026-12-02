package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class FoldingChoiceTest {

    private val options = listOf(0 to "All", 1 to "My list", 2 to "Dubbed")

    @Test
    fun `default selection shows all options`() {
        assertEquals(options, foldingVisibleOptions(options, selected = 0, defaultValue = 0))
    }

    @Test
    fun `non-default selection folds down to the active choice`() {
        assertEquals(listOf(1 to "My list"), foldingVisibleOptions(options, selected = 1, defaultValue = 0))
    }

    @Test
    fun `tapping while folded returns to default, while unfolded selects tapped`() {
        assertEquals(1, foldingNextValue(tapped = 1, selected = 0, defaultValue = 0))
        assertEquals(0, foldingNextValue(tapped = 0, selected = 0, defaultValue = 0))
        assertEquals(0, foldingNextValue(tapped = 1, selected = 1, defaultValue = 0))
    }
}
