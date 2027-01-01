package ani.dantotsu.media.manga.mangareader

import org.junit.Assert.assertEquals
import org.junit.Test

class PageBordersTest {
    private val white = 0xFFFFFF
    private val black = 0

    /** A page of [paper] with a drawing of [ink] from 10,20 to 29,49. */
    private fun find(paper: Int, ink: Int, isWhite: Boolean, threshold: Int = 10) =
        PageBorders.find(60, 80, isWhite, threshold) { x, y -> if (x in 10..29 && y in 20..49) ink else paper }

    @Test
    fun `plain paper around the drawing goes`() {
        assertEquals(PageBorders.Edges(10, 20, 29, 49), find(white, black, isWhite = true))
        assertEquals(PageBorders.Edges(10, 20, 29, 49), find(black, white, isWhite = false))
    }

    @Test
    fun `a light drawing is no paper`() {
        assertEquals(PageBorders.Edges(10, 20, 29, 49), find(white, 0xC0C0C0, isWhite = true))
    }

    @Test
    fun `paper that isn't quite white still goes`() {
        assertEquals(PageBorders.Edges(10, 20, 29, 49), find(0xF8F8F8, black, isWhite = true))
        assertEquals(PageBorders.Edges(10, 20, 29, 49), find(0x080808, white, isWhite = false))
    }

    @Test
    fun `an empty page stays whole`() {
        assertEquals(PageBorders.Edges(0, 0, 59, 79), find(white, white, isWhite = true))
    }
}
