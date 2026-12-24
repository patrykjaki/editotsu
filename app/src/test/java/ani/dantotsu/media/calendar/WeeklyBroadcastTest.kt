package ani.dantotsu.media.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class WeeklyBroadcastTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val thursday = LocalDate.of(2026, 12, 24)

    private fun airings(day: DayOfWeek, time: String?, zone: String? = "Asia/Tokyo", viewer: ZoneId = warsaw) =
        WeeklyBroadcast.airings(day, time, zone, thursday.minusDays(1), thursday.plusDays(6), viewer)

    @Test
    fun `a broadcast after midnight in Tokyo is on the day before in Europe`() {
        val airing = airings(DayOfWeek.FRIDAY, "00:30").single()
        assertEquals(thursday, airing.date)
        assertEquals(ZonedDateTime.of(2026, 12, 24, 16, 30, 0, 0, warsaw).toInstant().toEpochMilli(), airing.airsAt)
    }

    @Test
    fun `it stays on its own day for a viewer in Japan`() {
        assertEquals(thursday.plusDays(1), airings(DayOfWeek.FRIDAY, "00:30", viewer = tokyo).single().date)
    }

    @Test
    fun `the weekday at both ends of the week shows twice`() {
        assertEquals(listOf(thursday.minusDays(1), thursday.plusDays(6)), airings(DayOfWeek.WEDNESDAY, "22:00").map { it.date })
    }

    @Test
    fun `a broadcast just outside the week still counts when it is inside for the viewer`() {
        assertEquals(listOf(thursday.plusDays(6)), airings(DayOfWeek.THURSDAY, "01:00").map { it.date }.filter { it > thursday })
        val american = airings(DayOfWeek.THURSDAY, "01:00", viewer = ZoneId.of("America/New_York")).map { it.date }
        assertEquals(listOf(thursday.minusDays(1), thursday.plusDays(6)), american)
    }

    @Test
    fun `without a time the show keeps its weekday and claims no moment`() {
        for (airing in airings(DayOfWeek.SATURDAY, null) + airings(DayOfWeek.SATURDAY, "20:00", null) + airings(DayOfWeek.SATURDAY, "late")) {
            assertEquals(thursday.plusDays(2), airing.date)
            assertNull(airing.airsAt)
        }
    }

    @Test
    fun `episodes are counted from the start and stop at the last one`() {
        val week = 7L * 24 * 60 * 60 * 1000
        assertEquals(1, WeeklyBroadcast.episodeAt(1000, 0, 12))
        assertEquals(3, WeeklyBroadcast.episodeAt(2 * week + 1000, 0, null))
        assertEquals(12, WeeklyBroadcast.episodeAt(30 * week, 0, 12))
        assertNull(WeeklyBroadcast.episodeAt(0, week, 12))
    }
}
