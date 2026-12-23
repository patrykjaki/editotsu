package ani.dantotsu.media

import ani.dantotsu.media.CoverSize.Companion.after
import ani.dantotsu.media.CoverSize.LARGE
import ani.dantotsu.media.CoverSize.NORMAL
import ani.dantotsu.media.CoverSize.SMALL
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSizeTest {

    @Test
    fun `normal is the default and what the grids always had`() {
        assertEquals(NORMAL.ordinal, PrefName.CoverSize.data.default)
        for (width in listOf(320f, 360f, 411f, 800f)) {
            assertEquals((width / 120f).toInt().coerceAtLeast(2), NORMAL.columns(width))
            assertEquals(1f, NORMAL.scale(width))
        }
    }

    @Test
    fun `the other sizes fit their column`() {
        for (width in listOf(320f, 360f, 393f, 411f, 600f, 840f, 1280f)) for (size in listOf(SMALL, LARGE)) {
            val cell = (width - 20) / size.columns(width)
            // the card's own 6dp on both sides
            assertTrue("$size at $width", size.scale(width) * CoverSize.COVER_DP + 12 <= cell)
        }
    }

    @Test
    fun `a phone shows four, three and two columns`() {
        for (width in listOf(360f, 393f, 411f)) assertEquals(listOf(4, 3, 2), CoverSize.entries.map { it.columns(width) })
    }

    @Test
    fun `a pinch moves one size at a time and stops at the ends`() {
        assertEquals(LARGE, NORMAL.after(1.3f))
        assertEquals(SMALL, NORMAL.after(0.75f))
        assertNull(NORMAL.after(1.1f))
        assertNull(LARGE.after(2f))
        assertNull(SMALL.after(0.5f))
    }
}
