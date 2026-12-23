package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveNavPillTest {

    @Test
    fun `every page of the main screen has one tab that leads back to it`() {
        for (pager in 0 until NavTab.PAGES) {
            assertEquals(pager, ExpressiveNavPill.pagerForSlot(ExpressiveNavPill.slotForPager(pager)))
        }
        assertEquals(listOf(0, 2, 1, 3), NavTab.DEFAULT.map { it.page })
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
    fun `a moved tab takes the place, the others make room`() {
        assertEquals(listOf(2, 0, 1, 3), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 2, place = 0))
        assertEquals(listOf(1, 2, 3, 0), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 0, place = 3))
        assertEquals(listOf(0, 1, 2, 3), ExpressiveNavPill.moved(listOf(0, 1, 2, 3), slot = 1, place = 1))
    }

    @Test
    fun `a tab is gone while the held one passes over it and fully back a place away`() {
        assertEquals(0f, ExpressiveNavPill.passedAlpha(0f))
        assertEquals(0f, ExpressiveNavPill.passedAlpha(0.5f))
        assertEquals(1f, ExpressiveNavPill.passedAlpha(1f))
    }
}
