package ani.dantotsu.others

import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressiveTabPillTest {

    @Test
    fun `three-tab pill with long label stays within screen width`() {
        val density = 3f
        val maxPillWidth = (360 * density).toInt() - (32 * density).toInt()
        val slotW = ExpressiveTabPill.computeSlotWidthPx(
            count = 3,
            maxLabelChars = "Following".length,
            density = density,
            maxPillWidthPx = maxPillWidth,
        )
        val totalWidth = slotW * 3 + (12 * density).toInt() + (4 * density).toInt()
        assertTrue("slot width should comfortably fit Following", slotW >= (76 * density).toInt())
        assertTrue("pill should fit inside screen margins", totalWidth <= maxPillWidth)
    }

    @Test
    fun `four-tab pill clamps cleanly on narrow 320dp screens`() {
        val density = 2f
        val maxPillWidth = (320 * density).toInt() - (32 * density).toInt()
        val slotW = ExpressiveTabPill.computeSlotWidthPx(
            count = 4,
            maxLabelChars = "Comments".length,
            density = density,
            maxPillWidthPx = maxPillWidth,
        )
        val totalWidth = slotW * 4 + (12 * density).toInt() + (6 * density).toInt()
        assertTrue("4-tab pill must not overflow 320dp screen", totalWidth <= maxPillWidth)
        assertTrue("slot stays at least 56dp wide", slotW >= (56 * density).toInt())
    }
}
