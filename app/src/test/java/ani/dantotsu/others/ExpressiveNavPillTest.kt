package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveNavPillTest {

    @Test
    fun `home is centered at slot 2 with anime and manga left and search right`() {
        assertEquals(ExpressiveNavPill.SLOT_ANIME, ExpressiveNavPill.slotForPager(0))
        assertEquals(ExpressiveNavPill.SLOT_HOME, ExpressiveNavPill.slotForPager(1))
        assertEquals(ExpressiveNavPill.SLOT_MANGA, ExpressiveNavPill.slotForPager(2))
        assertEquals(ExpressiveNavPill.SLOT_SEARCH, ExpressiveNavPill.slotForPager(3))
    }

    @Test
    fun `slot to pager mapping round-trips cleanly across all four tabs`() {
        for (pager in 0..3) {
            assertEquals(pager, ExpressiveNavPill.pagerForSlot(ExpressiveNavPill.slotForPager(pager)))
        }
    }

    @Test
    fun `horizontal scrub picks nearest slot across all five equal-width items`() {
        val bounds = listOf(0f to 58f, 60f to 118f, 120f to 178f, 180f to 238f, 240f to 298f)
        assertEquals(0, ExpressiveNavPill.slotIndexForX(-20f, bounds))
        assertEquals(0, ExpressiveNavPill.slotIndexForX(28f, bounds))
        assertEquals(1, ExpressiveNavPill.slotIndexForX(90f, bounds))
        assertEquals(2, ExpressiveNavPill.slotIndexForX(150f, bounds))
        assertEquals(3, ExpressiveNavPill.slotIndexForX(210f, bounds))
        assertEquals(4, ExpressiveNavPill.slotIndexForX(400f, bounds))
    }

    @Test
    fun `only the anime or the manga tab can be hidden`() {
        fun shown(setting: Int) = (0..3).filter { ExpressiveNavPill.isTabShown(it, setting) }
        assertEquals(listOf(0, 1, 2, 3), shown(0))
        assertEquals(listOf(0, 1, 3), shown(1))
        assertEquals(listOf(1, 2, 3), shown(2))
    }

    @Test
    fun `a saved tab order always has every tab once`() {
        assertEquals(listOf(0, 1, 2, 3), ExpressiveNavPill.tabOrderOf(emptyList()))
        assertEquals(listOf(2, 0, 1, 3), ExpressiveNavPill.tabOrderOf(listOf(2, 0, 1, 3)))
        assertEquals(listOf(3, 2, 0, 1), ExpressiveNavPill.tabOrderOf(listOf(3, 3, 9, 2, -1)))
    }

    @Test
    fun `a moved tab takes the place, the others make room`() {
        assertEquals(listOf(2, 0, 1, 3), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 2, place = 0))
        assertEquals(listOf(1, 2, 3, 0), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 0, place = 3))
        assertEquals(listOf(0, 1, 2, 3), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 1, place = 1))
    }

    @Test
    fun `a hidden tab keeps its place when the others are moved`() {
        assertEquals(listOf(3, 1, 0, 2), ExpressiveNavPill.withShown(listOf(0, 1, 2, 3), shown = listOf(3, 0, 2)))
    }

    @Test
    fun `a tab is gone while the held one passes over it and fully back a place away`() {
        assertEquals(0f, ExpressiveNavPill.passedAlpha(0f))
        assertEquals(0f, ExpressiveNavPill.passedAlpha(0.5f))
        assertEquals(1f, ExpressiveNavPill.passedAlpha(1f))
    }
}
