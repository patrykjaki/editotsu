package ani.dantotsu.settings.saving

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutDefaultsTest {

    @Test
    fun `legacy 9-slot visibility turns Watch next on and keeps the old Planned Anime toggle`() {
        // pre-0.9: slot 2 Planned Anime (on), slot 8 Missed Sequels (off)
        val legacy = listOf(true, true, true, true, false, true, false, true, false)

        val migrated = HomeLayoutDefaults.migrateLegacyVisibility(legacy)

        assertEquals(HomeLayoutDefaults.SECTION_COUNT, migrated.size)
        assertEquals(listOf(true, true, true, true, false, true, false, true, true), migrated)
    }

    @Test
    fun `legacy migration with Planned Anime off leaves the restored row off`() {
        val legacy = listOf(true, false, false, true, false, false, true, false, true)

        val migrated = HomeLayoutDefaults.migrateLegacyVisibility(legacy)

        assertTrue(migrated[HomeLayoutDefaults.WATCH_NEXT])
        assertFalse(migrated[HomeLayoutDefaults.PLANNED_ANIME])
        assertFalse(migrated[HomeLayoutDefaults.SOCIAL_FEEDS])
    }

    @Test
    fun `0_9 8-slot visibility keeps every toggle and adds Planned Anime off`() {
        val saved = listOf(true, false, false, true, false, false, true, true)

        val normalized = HomeLayoutDefaults.normalizeVisibility(saved)

        assertEquals(saved + false, normalized)
    }

    @Test
    fun `current 9-slot visibility is kept as saved`() {
        val saved = listOf(true, false, true, true, false, false, true, true, true)

        assertEquals(saved, HomeLayoutDefaults.normalizeVisibility(saved))
    }

    @Test
    fun `legacy order keeps Watch next in Planned Anime's slot and puts Planned Anime after it`() {
        val legacyOrder = listOf(0, 6, 2, 3, 1, 4, 5, 8)

        assertEquals(listOf(0, 6, 2, 8, 3, 1, 4, 5), HomeLayoutDefaults.migrateLegacyOrder(legacyOrder))
    }

    @Test
    fun `legacy order missing slot 2 places Watch next where Missed Sequels was`() {
        val legacyOrder = listOf(0, 3, 8, 6, 1, 4, 5)

        assertEquals(listOf(0, 3, 2, 8, 6, 1, 4, 5), HomeLayoutDefaults.migrateLegacyOrder(legacyOrder))
    }

    @Test
    fun `0_9 order gets Planned Anime right after Watch next`() {
        val saved = listOf(3, 0, 2, 1, 4, 5, 6)

        assertEquals(listOf(3, 0, 2, 8, 1, 4, 5, 6), HomeLayoutDefaults.normalizeOrder(saved))
    }

    @Test
    fun `current order with Planned Anime moved is kept`() {
        val saved = listOf(8, 0, 1, 2, 3, 4, 5, 6)

        assertEquals(saved, HomeLayoutDefaults.normalizeOrder(saved))
    }

    @Test
    fun `empty order returns default order without the fixed Social Feeds slot`() {
        assertEquals(listOf(0, 1, 2, 8, 3, 4, 5, 6), HomeLayoutDefaults.normalizeOrder(emptyList()))
    }
}
