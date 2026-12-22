package ani.dantotsu.others

import androidx.test.ext.junit.runners.AndroidJUnit4
import ani.dantotsu.util.ColorEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DarkOverlayTest {
    private val pill = 0xFF434345.toInt()

    @Test
    fun darkThemeColoursAreLightened() {
        // light Ocean, Blue, Red and Monochrome primaries
        for (c in listOf(0xFF006A65, 0xFF00658E, 0xFFC0000A, 0xFF000000)) {
            assertTrue(ColorEditor.getContrastRatio(DarkOverlay.accent(c.toInt()), pill) >= 4.5)
        }
    }

    @Test
    fun coloursThatAlreadyReadAreKept() {
        assertEquals(0xFF4FDBD3.toInt(), DarkOverlay.accent(0xFF4FDBD3.toInt()))
    }
}
