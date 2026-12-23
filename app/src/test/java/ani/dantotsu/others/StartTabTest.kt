package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test

class StartTabTest {
    @Test
    fun `the app opens on the chosen tab`() {
        assertEquals(NavTab.ANIME.page, start(NavTab.ANIME, NavTab.DEFAULT))
        assertEquals(NavTab.SEARCH.page, start(NavTab.SEARCH, NavTab.DEFAULT))
    }

    @Test
    fun `a tab taken out of the bar gives way to home`() {
        assertEquals(NavTab.HOME.page, start(NavTab.ANIME, listOf(NavTab.MANGA, NavTab.HOME)))
    }

    @Test
    fun `the app opens on notifications only when signed in to AniList`() {
        val bar = listOf(NavTab.HOME, NavTab.NOTIFICATIONS, NavTab.DOWNLOADS)
        assertEquals(NavTab.NOTIFICATIONS.page, start(NavTab.NOTIFICATIONS, bar))
        assertEquals(NavTab.HOME.page, start(NavTab.NOTIFICATIONS, bar, signedIn = false))
    }

    @Test
    fun `rescue mode opens on nothing that comes from AniList`() {
        val bar = listOf(NavTab.HOME, NavTab.FEED, NavTab.NOTIFICATIONS, NavTab.CALENDAR)
        assertEquals(listOf(NavTab.HOME, NavTab.CALENDAR), NavTab.startTabs(bar) { it.works(signedIn = true, rescue = true) })
        assertEquals(NavTab.HOME.page, start(NavTab.FEED, bar, rescue = true))
    }

    private fun start(chosen: NavTab, bar: List<NavTab>, signedIn: Boolean = true, rescue: Boolean = false) =
        NavTab.startPage(chosen.page, bar) { it.works(signedIn, rescue) }
}
