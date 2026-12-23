package ani.dantotsu.connections.anilist

import ani.dantotsu.media.Media
import ani.dantotsu.screenshots.ScreenshotTestApp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Android can restart the app on any page; the account must be known there, not only after Home loaded. */
@RunWith(RobolectricTestRunner::class)
@Config(application = ScreenshotTestApp::class)
class SavedSignInTest {
    @Before
    @After
    fun forget() = with(Anilist) { token = null; username = null; userid = null; avatar = null; episodesWatched = null; chapterRead = null }

    @Test
    fun `the saved name and id come back with the sign-in`() {
        PrefManager.setVal(PrefName.AnilistToken, "saved")
        PrefManager.setVal(PrefName.AnilistUserName, "someone")
        PrefManager.setVal(PrefName.AnilistUserId, "7")
        assertTrue(Anilist.getSavedToken())
        assertEquals("someone", Anilist.username)
        assertEquals(7, Anilist.userid)
    }

    @Test
    fun `the saved counts come back with the sign-in and go with it`() {
        PrefManager.setVal(PrefName.AnilistToken, "saved")
        PrefManager.setVal(PrefName.AnilistEpisodesWatched, 1200)
        assertTrue(Anilist.getSavedToken())
        assertEquals(1200, Anilist.episodesWatched)
        assertNull("never loaded is not zero", Anilist.chapterRead)
        Anilist.removeSavedToken()
        assertEquals(-1, PrefManager.getVal<Int>(PrefName.AnilistEpisodesWatched))
    }

    @Test
    fun `an edited list keeps the saved home, signing out removes it`() {
        val home = mapOf("currentAnime" to arrayListOf<Media>())
        Anilist.query.saveHomePageCache(home)
        Anilist.query.markHomePageCacheOld()
        assertNull("too old to be used as fresh", Anilist.query.loadHomePageCache())
        assertEquals(home, Anilist.query.loadHomePageCacheStale())
        Anilist.query.invalidateHomePageCache()
        assertNull(Anilist.query.loadHomePageCacheStale())
    }

    @Test
    fun `the list pictures come from the user's own rows`() {
        val source = File("src/main/java/ani/dantotsu/connections/anilist/AnilistQueries.kt").readText()
            .substringAfter("fun seedBannerImagesFromHome").substringBefore("private suspend fun rescueBannerImage")
        assertFalse("recommendations" in source.substringAfter("trySeed(\"ANIME\""))
        assertFalse("watchNext" in source)
    }

    @Test
    fun `signed out has no name`() {
        PrefManager.setVal(PrefName.AnilistUserName, "someone")
        assertFalse(Anilist.getSavedToken())
        assertNull(Anilist.username)
    }

    @Test
    fun `both sign-ins are loaded when the app starts`() {
        val start = File("src/main/java/ani/dantotsu/App.kt").readText().substringAfter("override fun onCreate()")
        assertTrue("Anilist.getSavedToken()" in start)
        assertTrue("MAL.getSavedToken()" in start)
    }
}
