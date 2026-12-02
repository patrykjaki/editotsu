package ani.dantotsu.settings.saving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whatever was saved, home gets a complete layout: no row lost, none twice, no index out of range. */
class HomeLayoutNormalisationTest {

    private val movable = (0 until HomeLayoutDefaults.SECTION_COUNT).filter { it != HomeLayoutDefaults.FIXED_INDEX }

    private val savedOrders = listOf<List<Int>>(
        emptyList(),
        listOf(5),
        listOf(6, 5, 4, 3, 2, 1, 0),
        listOf(0, 0, 3, 3, 2),
        listOf(99, -1, 7, 8, 2),
        listOf(7),
        listOf(0, 1, 2, 3, 4, 5, 6, 7, 8),
    )

    @Test
    fun `the defaults cover every section`() {
        assertEquals(HomeLayoutDefaults.SECTION_COUNT, HomeLayoutDefaults.DEFAULT_VISIBILITY.size)
        assertEquals(movable, HomeLayoutDefaults.DEFAULT_ORDER.sorted())
    }

    @Test
    fun `any saved order lists each movable section exactly once`() {
        savedOrders.forEach { saved ->
            assertEquals("saved $saved", movable, HomeLayoutDefaults.normalizeOrder(saved).sorted())
            assertEquals("legacy $saved", movable, HomeLayoutDefaults.migrateLegacyOrder(saved).sorted())
        }
    }

    @Test
    fun `an order that was already normalised does not change on the next start`() {
        savedOrders.forEach { saved ->
            val once = HomeLayoutDefaults.normalizeOrder(saved)
            assertEquals("saved $saved", once, HomeLayoutDefaults.normalizeOrder(once))
        }
    }

    @Test
    fun `the user's relative order survives repair`() {
        val saved = listOf(6, 99, 3, 6, 7, 0)
        val repaired = HomeLayoutDefaults.normalizeOrder(saved)
        assertEquals(listOf(6, 3, 0), repaired.filter { it in saved })
        assertEquals("what the user ordered stays first", listOf(6, 3, 0), repaired.take(3))
    }

    @Test
    fun `an order with nothing usable left still shows every section`() {
        assertEquals(movable, HomeLayoutDefaults.normalizeOrder(listOf(7, 42, -3)).sorted())
    }

    @Test
    fun `the fixed section is never reorderable`() {
        savedOrders.forEach { saved ->
            assertFalse(HomeLayoutDefaults.FIXED_INDEX in HomeLayoutDefaults.normalizeOrder(saved))
            assertFalse(HomeLayoutDefaults.FIXED_INDEX in HomeLayoutDefaults.migrateLegacyOrder(saved))
        }
    }

    @Test
    fun `an empty saved visibility gives the defaults`() {
        assertEquals(HomeLayoutDefaults.DEFAULT_VISIBILITY, HomeLayoutDefaults.normalizeVisibility(emptyList()))
    }

    @Test
    fun `a longer visibility list from a newer version keeps the known toggles`() {
        val known = listOf(false, true, false, true, true, false, false, true, true)
        assertEquals(known, HomeLayoutDefaults.normalizeVisibility(known + listOf(true, false)))
    }

    @Test
    fun `a section the user hid stays hidden after either repair`() {
        val hidden = List(8) { false }
        val normalised = HomeLayoutDefaults.normalizeVisibility(hidden)
        assertEquals(hidden, normalised.take(8))

        val migrated = HomeLayoutDefaults.migrateLegacyVisibility(List(9) { false })
        assertEquals("only Watch next is new, so only it turns on", listOf(HomeLayoutDefaults.WATCH_NEXT), migrated.indices.filter { migrated[it] })
    }

    @Test
    fun `a short legacy visibility list migrates to a full one`() {
        val migrated = HomeLayoutDefaults.migrateLegacyVisibility(listOf(false))
        assertEquals(HomeLayoutDefaults.SECTION_COUNT, migrated.size)
        assertFalse(migrated[HomeLayoutDefaults.CONTINUE_WATCHING])
        assertTrue(migrated[HomeLayoutDefaults.WATCH_NEXT])
    }
}
