package ani.dantotsu.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoInternetNoticeTest {
    private val notice = NoInternetNotice()

    @Test
    fun `said once until there is internet again`() {
        assertTrue(notice.due(asked = false, withButton = true, nowMs = 0))
        assertFalse(notice.due(asked = false, withButton = true, nowMs = 600_000))
        notice.online()
        assertTrue(notice.due(asked = false, withButton = true, nowMs = 700_000))
    }

    @Test
    fun `pulling down always gets an answer, but one`() {
        assertTrue(notice.due(asked = false, withButton = true, nowMs = 0))
        assertTrue(notice.due(asked = true, withButton = true, nowMs = 10_000))
        assertFalse(notice.due(asked = true, withButton = true, nowMs = 11_000))
        assertTrue(notice.due(asked = true, withButton = true, nowMs = 20_000))
    }

    @Test
    fun `a title page does not use up the one with the button`() {
        assertTrue(notice.due(asked = false, withButton = false, nowMs = 0))
        assertTrue(notice.due(asked = false, withButton = true, nowMs = 1_000))
        assertFalse(notice.due(asked = false, withButton = false, nowMs = 60_000))
    }

    @Test
    fun `quiet on the offline pages`() {
        notice.known()
        assertFalse(notice.due(asked = false, withButton = false, nowMs = 0))
        assertFalse(notice.due(asked = false, withButton = true, nowMs = 0))
        assertTrue(notice.due(asked = true, withButton = true, nowMs = 0))
    }
}
