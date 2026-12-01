package ani.dantotsu.profile.activity

import ani.dantotsu.profile.notification.NotificationScrim
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ActivityItemBuilderTest {

    @Test
    fun `planning strips zero progress`() {
        assertEquals("Plans to watch", ActivityItemBuilder.formatListActivityStatus("plans to watch", "0"))
        assertEquals("Plans to read", ActivityItemBuilder.formatListActivityStatus("plans to read", " 0 "))
        assertEquals("Plans to watch", ActivityItemBuilder.formatListActivityStatus("plans to watch", null))
        assertEquals("Plans to watch", ActivityItemBuilder.formatListActivityStatus("plans to watch", ""))
    }

    @Test
    fun `non-planning keeps progress`() {
        assertEquals("Watched episode 12", ActivityItemBuilder.formatListActivityStatus("watched episode", "12"))
        assertEquals("Read chapter 1 - 5", ActivityItemBuilder.formatListActivityStatus("read chapter", "1 - 5"))
        assertEquals("Completed", ActivityItemBuilder.formatListActivityStatus("completed", null))
        assertEquals("Paused", ActivityItemBuilder.formatListActivityStatus("paused", "  "))
    }

    @Test
    fun `relative time formats seconds minutes hours days and older dates`() {
        val nowMs = 1_760_000_000_000L // Oct 9 2025
        val nowSec = (nowMs / 1000L).toInt()
        fun fmt(ts: Int) = ActivityItemBuilder.formatRelativeTime(
            timestampSeconds = ts,
            nowMillis = nowMs,
            locale = Locale.US,
            justNow = "Just now",
            minutesAgo = { if (it == 1) "1 minute ago" else "$it minutes ago" },
            hoursAgo = { if (it == 1) "1 hour ago" else "$it hours ago" },
            daysAgo = { if (it == 1) "1 day ago" else "$it days ago" },
        )

        assertEquals("", fmt(0))
        assertEquals("Just now", fmt(nowSec - 15))
        assertEquals("Just now", fmt(nowSec + 60))
        assertEquals("1 minute ago", fmt(nowSec - 60))
        assertEquals("5 minutes ago", fmt(nowSec - 300))
        assertEquals("1 hour ago", fmt(nowSec - 3600))
        assertEquals("3 hours ago", fmt(nowSec - 3 * 3600))
        assertEquals("1 day ago", fmt(nowSec - 86_400))
        assertEquals("6 days ago", fmt(nowSec - 6 * 86_400))
        assertEquals("02 Oct 2025", fmt(nowSec - 7 * 86_400))
    }

    @Test
    fun `notification scrim preserves rgb and applies alpha stops`() {
        val lightSurface = 0xFFEEF0F4.toInt()
        val oledSurface = 0xFF111415.toInt()

        val lightColors = NotificationScrim.colorsFor(lightSurface)
        assertEquals(3, lightColors.size)
        assertEquals(0xF5EEF0F4.toInt(), lightColors[0])
        assertEquals(0xE6EEF0F4.toInt(), lightColors[1])
        assertEquals(0xADEEF0F4.toInt(), lightColors[2])

        val oledColors = NotificationScrim.colorsFor(oledSurface)
        assertEquals(0xF5111415.toInt(), oledColors[0])
        assertEquals(0xE6111415.toInt(), oledColors[1])
        assertEquals(0xAD111415.toInt(), oledColors[2])
    }
}
