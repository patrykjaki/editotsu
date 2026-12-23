package ani.dantotsu.connections.anilist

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
    fun forget() = with(Anilist) { token = null; username = null; userid = null; avatar = null }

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
