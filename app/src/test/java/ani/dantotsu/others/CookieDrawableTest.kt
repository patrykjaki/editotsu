package ani.dantotsu.others

import android.graphics.Color
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CookieDrawableTest {
    @Test
    fun `a view keeps one cookie, which follows the chosen and playing state`() {
        val view = View(RuntimeEnvironment.getApplication())
        view.showCookie(on = true, active = Color.RED, turns = true)
        val cookie = view.background as CookieDrawable
        assertTrue(cookie.on)
        assertTrue(cookie.turns)
        view.showCookie(on = true, active = Color.RED)
        assertSame(cookie, view.background)
        assertTrue("paused: still chosen", cookie.on)
        assertFalse("paused: no longer turning", cookie.turns)
        view.showCookie(on = false, active = Color.RED)
        assertFalse(cookie.on)
        assertEquals(android.graphics.PixelFormat.TRANSLUCENT, cookie.opacity)
    }
}
