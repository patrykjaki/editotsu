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

    private fun signIn(payload: String) = "head." +
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".sign"

    @Test
    fun `only the same user counts as the same account`() {
        val me = signIn("""{"sub":"7","exp":4102444800}""")
        assertTrue(Anilist.sameAccount(me, signIn("""{"sub":"7","exp":4102440000}""")))
        assertFalse(Anilist.sameAccount(me, signIn("""{"sub":"8"}""")))
        assertFalse(Anilist.sameAccount(signIn("{}"), signIn("{}")))
        assertFalse(Anilist.sameAccount("broken", "broken"))
        assertFalse(Anilist.sameAccount(null, me))
        Anilist.token = me
        assertTrue(Anilist.getTokenExpiryDays()!! > 0)
    }

    @Test
    fun `signing in again keeps what waits to be sent, signing out does not`() {
        val waiting = ani.dantotsu.connections.PendingProgressUpdate(
            mediaId = 1, idMAL = null, isAnime = true, progress = 5, status = "CURRENT",
        )
        PrefManager.setVal(PrefName.PendingProgressUpdates, listOf(waiting))
        Anilist.removeSavedToken(keepQueuedEdits = true)
        assertEquals(1, PrefManager.getVal<List<Any>>(PrefName.PendingProgressUpdates).size)
        Anilist.removeSavedToken()
        assertEquals(0, PrefManager.getVal<List<Any>>(PrefName.PendingProgressUpdates).size)
    }
}
