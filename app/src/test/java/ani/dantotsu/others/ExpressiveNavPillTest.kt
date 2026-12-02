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
}
