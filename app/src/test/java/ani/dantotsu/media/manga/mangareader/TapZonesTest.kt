package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.settings.CurrentReaderSettings.Directions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapZonesTest {
    private fun tap(zones: TapZones, x: Int, direction: Directions = Directions.LEFT_TO_RIGHT, y: Int = 1000) =
        tapZone(zones, x, y, screenWidth = 1000, direction = direction)

    @Test
    fun `edges are a fifth of the screen on each side`() {
        assertEquals(PressPos.LEFT, tap(TapZones.EDGES, 199))
        assertEquals(PressPos.CENTER, tap(TapZones.EDGES, 200))
        assertEquals(PressPos.CENTER, tap(TapZones.EDGES, 800))
        assertEquals(PressPos.RIGHT, tap(TapZones.EDGES, 801))
        assertEquals(PressPos.CENTER, tap(TapZones.EDGES, 10, y = 200))
    }

    @Test
    fun `right to left swaps the sides`() {
        assertEquals(PressPos.RIGHT, tap(TapZones.EDGES, 10, Directions.RIGHT_TO_LEFT))
        assertEquals(PressPos.LEFT, tap(TapZones.EDGES, 990, Directions.RIGHT_TO_LEFT))
    }

    @Test
    fun `wide sides are a third`() {
        assertEquals(PressPos.LEFT, tap(TapZones.WIDE, 300))
        assertEquals(PressPos.CENTER, tap(TapZones.WIDE, 500))
        assertEquals(PressPos.RIGHT, tap(TapZones.WIDE, 700))
    }

    @Test
    fun `both sides go to the next page in every direction`() {
        for (direction in Directions.values()) for (x in listOf(10, 990)) {
            val next = if (direction == Directions.BOTTOM_TO_TOP) PressPos.LEFT else PressPos.RIGHT
            assertEquals(next, tap(TapZones.BOTH_NEXT, x, direction))
        }
    }

    @Test
    fun `turned off a tap only shows the controls`() {
        for (x in listOf(10, 500, 990)) assertEquals(PressPos.CENTER, tap(TapZones.OFF, x))
    }

    /** Saved by position: the first one is what the reader always did. */
    @Test
    fun `saved positions keep their meaning`() {
        assertEquals(listOf(TapZones.EDGES, TapZones.WIDE, TapZones.BOTH_NEXT, TapZones.OFF), TapZones.entries.toList())
        assertNull(TapZones[4])
    }
}
