package ani.dantotsu.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtensionCardDetachTest {

    @Test
    fun `only immediate neighbours detach their facing corners`() {
        assertEquals(0f to 0f, neighbourDetachFractions(position = 0, draggedPosition = 2, detachFraction = 1f))
        assertEquals(0f to 1f, neighbourDetachFractions(position = 1, draggedPosition = 2, detachFraction = 1f))
        assertEquals(0f to 0f, neighbourDetachFractions(position = 2, draggedPosition = 2, detachFraction = 1f))
        assertEquals(1f to 0f, neighbourDetachFractions(position = 3, draggedPosition = 2, detachFraction = 1f))
        assertEquals(0f to 0f, neighbourDetachFractions(position = 4, draggedPosition = 2, detachFraction = 1f))
    }

    @Test
    fun `idle or zero detach leaves all corners merged`() {
        assertEquals(0f to 0f, neighbourDetachFractions(position = 1, draggedPosition = -1, detachFraction = 1f))
        assertEquals(0f to 0f, neighbourDetachFractions(position = 1, draggedPosition = 2, detachFraction = 0f))
    }

    @Test
    fun `detach fraction clamps to unit range`() {
        assertEquals(0f to 0.5f, neighbourDetachFractions(position = 0, draggedPosition = 1, detachFraction = 0.5f))
        assertEquals(1f to 0f, neighbourDetachFractions(position = 2, draggedPosition = 1, detachFraction = 1.4f))
    }
}
