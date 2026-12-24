package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.media.manga.mangareader.PageOnScreen.Span
import org.junit.Assert.assertEquals
import org.junit.Test

class PageOnScreenTest {
    private val screen = 2400

    @Test
    fun aPagePeekingInDoesNotCountYet() {
        assertEquals(0, PageOnScreen.pick(listOf(Span(350, 1910), Span(1910, 3470)), screen))
    }

    @Test
    fun theNextPageCountsOnceItFillsHalfTheScreen() {
        assertEquals(1, PageOnScreen.pick(listOf(Span(-400, 1160), Span(1160, 2720)), screen))
    }

    @Test
    fun aShortLastPageCountsWhenItIsAllThere() {
        assertEquals(1, PageOnScreen.pick(listOf(Span(-500, 2000), Span(2000, 2300)), screen))
    }

    @Test
    fun oneLongStripIsAlwaysThePage() {
        assertEquals(0, PageOnScreen.pick(listOf(Span(-9000, 4000)), screen))
    }

    @Test
    fun smallSlicesFallBackToTheLargest() {
        assertEquals(0, PageOnScreen.pick(listOf(Span(-3000, 900), Span(1300, 5000)), 2100))
        assertEquals(-1, PageOnScreen.pick(emptyList(), screen))
    }
}
