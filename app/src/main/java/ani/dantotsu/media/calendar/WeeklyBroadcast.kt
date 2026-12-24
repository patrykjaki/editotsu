package ani.dantotsu.media.calendar

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * MyAnimeList's schedule only knows "Fridays at 00:30 in Tokyo". This turns it into real moments:
 * the same broadcast is on Thursday afternoon in Europe, so it belongs to Thursday there.
 */
object WeeklyBroadcast {
    /** one airing: the viewer's own date, and the moment in milliseconds when the time is known */
    data class Airing(val date: LocalDate, val airsAt: Long?)

    /**
     * Every airing whose date for the viewer lies between [from] and [to], both included. Without a
     * readable [time] or [timezone] the show stays on its own weekday, with no moment.
     */
    fun airings(day: DayOfWeek, time: String?, timezone: String?, from: LocalDate, to: LocalDate, viewer: ZoneId): List<Airing> {
        val at = runCatching { LocalTime.parse(time) }.getOrNull()
        val zone = runCatching { ZoneId.of(timezone) }.getOrNull()
        // a day of slack on both ends: the other side of the world can be a date ahead or behind
        return generateSequence(from.minusDays(1).with(TemporalAdjusters.nextOrSame(day))) { it.plusWeeks(1) }
            .takeWhile { it <= to.plusDays(1) }
            .map { date ->
                if (at == null || zone == null) return@map Airing(date, null)
                val moment = date.atTime(at).atZone(zone)
                Airing(moment.withZoneSameInstant(viewer).toLocalDate(), moment.toInstant().toEpochMilli())
            }
            .filter { it.date in from..to }
            .toList()
    }

    /** The episode of a weekly show on air at [airsAt], counted from its first one; null before it starts. */
    fun episodeAt(airsAt: Long, startedAt: Long, total: Int?): Int? {
        // half a day of slack: the start date comes without the hour
        val since = airsAt - startedAt + HALF_DAY
        if (since < 0) return null
        val episode = (since / WEEK).toInt() + 1
        return if (total != null) episode.coerceAtMost(total) else episode
    }

    private const val HALF_DAY = 12L * 60 * 60 * 1000
    private const val WEEK = 14 * HALF_DAY
}
