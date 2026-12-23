package ani.dantotsu.home

import ani.dantotsu.settings.saving.HomeLayoutDefaults
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeRowDragTest {
    private val others = listOf(40, 40, 40)

    @Test
    fun `a row in its own place stays there`() {
        (0..3).forEach { assertEquals(it, HomeRowDrag.slot(it * 40f, others)) }
    }

    @Test
    fun `a row changes places halfway over its neighbour`() {
        assertEquals(1, HomeRowDrag.slot(59f, others))
        assertEquals(2, HomeRowDrag.slot(61f, others))
        assertEquals(0, HomeRowDrag.slot(19f, others))
    }

    @Test
    fun `dragging past the ends stops at the first and last place`() {
        assertEquals(0, HomeRowDrag.slot(-500f, others))
        assertEquals(3, HomeRowDrag.slot(5000f, others))
    }

    @Test
    fun `a page saved before a row was turned on is loaded again`() {
        val saved = setOf("currentAnime", "watchNext", "currentManga", "recommendations", "hidden")
        val shown = HomeLayoutDefaults.DEFAULT_VISIBILITY
        assertEquals(true, HomeLayoutDefaults.hasEveryRow(saved, shown))
        (shown.indices - HomeLayoutDefaults.SOCIAL_FEEDS).filterNot { shown[it] }.forEach { row ->
            val withRow = shown.toMutableList().also { it[row] = true }
            assertEquals("row $row", false, HomeLayoutDefaults.hasEveryRow(saved, withRow))
        }
    }

    @Test
    fun `the editor lists the rows on Home first`() {
        val (shown, hidden) = HomeLayoutDefaults.shownAndHidden(HomeLayoutDefaults.DEFAULT_ORDER, HomeLayoutDefaults.DEFAULT_VISIBILITY)
        assertEquals(listOf(0, 2, 3, 6), shown)
        assertEquals(listOf(1, 8, 4, 5), hidden)
    }

    @Test
    fun `hidden rows keep their places when the visible ones move`() {
        assertEquals(
            listOf(6, 1, 0, 8, 2, 4, 5, 3),
            HomeLayoutDefaults.reorderVisible(listOf(0, 1, 2, 8, 3, 4, 5, 6), listOf(6, 0, 2, 3)),
        )
    }
}
