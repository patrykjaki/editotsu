package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.FuzzyDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaInfoFormatterTest {

    @Test
    fun formatsScoreAndCounts() {
        assertEquals("8.6", MediaInfoFormatter.formatScore(86))
        assertNull(MediaInfoFormatter.formatScore(null))
        assertNull(MediaInfoFormatter.formatScore(0))

        assertEquals("24m", MediaInfoFormatter.formatCompactDuration(24))
        assertEquals("1h", MediaInfoFormatter.formatCompactDuration(60))
        assertEquals("2h 5m", MediaInfoFormatter.formatCompactDuration(125))
        assertNull(MediaInfoFormatter.formatCompactDuration(null))

        assertEquals("25 · 24m", MediaInfoFormatter.formatEpisodeStat(25, null, 24))
        assertEquals("6 | 12 · 24m", MediaInfoFormatter.formatEpisodeStat(12, 6, 24))
        assertEquals("6 | ~ · 24m", MediaInfoFormatter.formatEpisodeStat(null, 6, 24))
        assertEquals("1 · 1h 55m", MediaInfoFormatter.formatEpisodeStat(1, null, 115))
        assertEquals("24m", MediaInfoFormatter.formatEpisodeStat(null, null, 24))
        assertNull(MediaInfoFormatter.formatEpisodeStat(null, null, null))

        assertEquals("120", MediaInfoFormatter.formatChapterStat(120))
        assertNull(MediaInfoFormatter.formatChapterStat(0))
        assertNull(MediaInfoFormatter.formatChapterStat(null))
    }

    @Test
    fun formatsPopularityBySourceAndHidesNullFavourites() {
        assertEquals("412k", MediaInfoFormatter.formatPopularity(412_890, isMalRank = false))
        assertEquals("#12", MediaInfoFormatter.formatPopularity(12, isMalRank = true))
        assertNull(MediaInfoFormatter.formatPopularity(null, isMalRank = false))
        assertNull(MediaInfoFormatter.formatPopularity(0, isMalRank = true))

        assertEquals("19k", MediaInfoFormatter.formatFavourites(19_400))
        assertNull(MediaInfoFormatter.formatFavourites(null))
    }

    @Test
    fun formatsEnumsSeasonAndAiredLine() {
        assertEquals("TV", MediaInfoFormatter.formatMediaLabel("TV"))
        assertEquals("OVA", MediaInfoFormatter.formatMediaLabel("OVA"))
        assertEquals("ONA", MediaInfoFormatter.formatMediaLabel("ONA"))
        assertEquals("TV short", MediaInfoFormatter.formatMediaLabel("TV_SHORT"))
        assertEquals("Finished", MediaInfoFormatter.formatMediaLabel("FINISHED"))
        assertEquals("Light novel", MediaInfoFormatter.formatMediaLabel("LIGHT_NOVEL"))
        assertEquals("Manga", MediaInfoFormatter.formatMediaLabel("manga"))
        assertNull(MediaInfoFormatter.formatMediaLabel(" "))

        assertEquals("Fall 2016", MediaInfoFormatter.formatSeason("FALL", 2016))
        assertEquals("Winter 2025", MediaInfoFormatter.formatSeason("winter", 2025))
        assertEquals("2020", MediaInfoFormatter.formatSeason(null, 2020))

        val start = FuzzyDate(year = 2016, month = 10, day = 8)
        val end = FuzzyDate(year = 2017, month = 3, day = 18)
        assertEquals(
            "Fall 2016 · Oct 8 2016 – Mar 18 2017",
            MediaInfoFormatter.formatAiredLine("FALL", 2016, start, end),
        )
        val movieDate = FuzzyDate(year = 2016, month = 8, day = 26)
        assertEquals(
            "Aug 26 2016",
            MediaInfoFormatter.formatAiredLine(null, null, movieDate, movieDate),
        )
        assertEquals(
            "Oct 8 2016",
            MediaInfoFormatter.formatAiredLine(null, null, start, null),
        )
    }
}
