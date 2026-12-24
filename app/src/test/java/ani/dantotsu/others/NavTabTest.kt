package ani.dantotsu.others

import ani.dantotsu.others.NavTab.ANIME
import ani.dantotsu.others.NavTab.CALENDAR
import ani.dantotsu.others.NavTab.DOWNLOADS
import ani.dantotsu.others.NavTab.HOME
import ani.dantotsu.others.NavTab.MANGA
import ani.dantotsu.others.NavTab.NOTIFICATIONS
import ani.dantotsu.others.NavTab.SEARCH
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTabTest {
    private val all = { _: NavTab -> true }

    @Test
    fun `the default bar is the one there always was`() {
        assertEquals(listOf(ANIME, MANGA, HOME, SEARCH), NavTab.DEFAULT)
        assertEquals(NavTab.DEFAULT.map { it.id }, PrefName.NavTabs.data.default)
        assertEquals(NOTIFICATIONS, NavTab.topButton(PrefName.HomeTopButton.data.default as Int, NavTab.DEFAULT, all))
    }

    @Test
    fun `whatever was saved, home is there and the bar is not too full`() {
        assertEquals(NavTab.DEFAULT, NavTab.read(emptyList()))
        assertEquals(NavTab.DEFAULT, NavTab.read(listOf("from a newer version")))
        assertEquals(listOf(HOME, DOWNLOADS), NavTab.read(listOf("downloads", "downloads", "?")))
        assertEquals(listOf(HOME), NavTab.read(listOf("home")))
        assertEquals(
            listOf(ANIME, MANGA, SEARCH, HOME),
            NavTab.read(listOf("anime", "manga", "search", "calendar", "home")),
        )
        assertTrue(NavTab.read(NavTab.entries.map { it.id }).size == NavTab.MAX)
    }

    @Test
    fun `a new tab takes the place of the one taken out`() {
        val without = NavTab.toggled(NavTab.DEFAULT, ANIME)
        assertEquals(listOf(MANGA, HOME, SEARCH), without)
        assertEquals(listOf(NOTIFICATIONS, MANGA, HOME, SEARCH), NavTab.toggled(without, NOTIFICATIONS, place = 0))
        assertEquals(listOf(MANGA, HOME, SEARCH, DOWNLOADS), NavTab.toggled(without, DOWNLOADS))
        assertEquals("a full bar stays as it is", NavTab.DEFAULT, NavTab.toggled(NavTab.DEFAULT, CALENDAR))
    }

    @Test
    fun `a dropped tab lands where it is let go`() {
        assertEquals(listOf(MANGA, ANIME, HOME, SEARCH), NavTab.placed(NavTab.DEFAULT, ANIME, place = 1))
        assertEquals(listOf(HOME, CALENDAR), NavTab.placed(listOf(HOME), CALENDAR, place = 5))
        assertEquals("a full bar swaps", listOf(ANIME, CALENDAR, HOME, SEARCH), NavTab.placed(NavTab.DEFAULT, CALENDAR, place = 1))
        assertEquals("but never Home", listOf(ANIME, MANGA, HOME, CALENDAR), NavTab.placed(NavTab.DEFAULT, CALENDAR, place = 2))
        assertEquals(listOf(CALENDAR, HOME), NavTab.placed(listOf(HOME), CALENDAR, place = 0))
        assertEquals(listOf(ANIME, MANGA, CALENDAR, HOME), NavTab.placed(listOf(ANIME, MANGA, SEARCH, HOME), CALENDAR, place = 3))
    }

    @Test
    fun `every tab is one page of the main screen`() {
        assertEquals((0 until NavTab.PAGES).toList(), NavTab.entries.map { it.page }.sorted())
        assertTrue(NavTab.entries.filter { it.page > 3 }.all { it.newPage != null })
    }

    @Test
    fun `the button at the top never repeats the bar`() {
        assertEquals(CALENDAR, NavTab.topButton(2, NavTab.DEFAULT, all))
        assertEquals(CALENDAR, NavTab.topButton(0, listOf(HOME, NOTIFICATIONS, SEARCH), all))
        assertEquals(SEARCH, NavTab.topButton(0, listOf(HOME, NOTIFICATIONS), all))
        assertEquals(null, NavTab.topButton(1, listOf(HOME, NOTIFICATIONS, SEARCH, CALENDAR), all))
    }

    @Test
    fun `changing the bar never changes the button at the top`() {
        for (saved in listOf(NavTab.DEFAULT, listOf(HOME, NOTIFICATIONS), listOf(HOME, SEARCH, CALENDAR), listOf(HOME)))
            for (choice in NavTab.TOP_BUTTONS.indices) {
                val before = NavTab.topButton(choice, saved, all)
                val settled = NavTab.settledTop(choice, saved)
                assertEquals("settling changes nothing on Home", before, NavTab.topButton(settled, saved, all))
                // every tab but the locked one, taken out or put in
                (NavTab.OPTIONAL - listOfNotNull(before).toSet()).forEach { tab ->
                    assertEquals("$saved $tab", before, NavTab.topButton(settled, NavTab.toggled(saved, tab), all))
                }
            }
        assertEquals("a reset bar has the search, so it leaves the top", 0, NavTab.settledTop(1, NavTab.DEFAULT))
    }

    @Test
    fun `the top button is the settings when chosen, or when the chosen one doesn't work`() {
        val rescue = { tab: NavTab -> tab.works(signedIn = true, rescue = true) }
        assertEquals(null, NavTab.topButton(NavTab.TOP_BUTTONS.indexOf(null), NavTab.DEFAULT, all))
        assertEquals(null, NavTab.topButton(0, NavTab.DEFAULT, rescue))
        assertEquals(CALENDAR, NavTab.topButton(2, NavTab.DEFAULT, rescue))
        assertEquals("nothing that doesn't work is offered", emptyList<NavTab>(), NavTab.homeless(NavTab.DEFAULT, null, rescue))
        assertEquals("saved numbers never change", listOf(NOTIFICATIONS, SEARCH, CALENDAR, null), NavTab.TOP_BUTTONS)
    }

    @Test
    fun `everything taken out has another way in`() {
        assertEquals(emptyList<NavTab>(), NavTab.homeless(NavTab.DEFAULT, NOTIFICATIONS, all))
        val bars = listOf(listOf(HOME), listOf(HOME, NOTIFICATIONS), listOf(HOME, SEARCH, CALENDAR, DOWNLOADS))
        for (bar in bars) for (choice in NavTab.TOP_BUTTONS.indices) {
            val top = NavTab.topButton(choice, bar, all)
            val reachable = bar + listOfNotNull(top) + NavTab.homeless(bar, top, all)
            assertTrue("$bar $top", reachable.containsAll(listOf(ANIME, MANGA, SEARCH, NOTIFICATIONS)))
        }
    }

    @Test
    fun `saved names never change`() {
        assertEquals(
            listOf("anime", "manga", "home", "search", "downloads", "calendar", "themes", "feed", "notifications"),
            NavTab.entries.map { it.id },
        )
    }
}
