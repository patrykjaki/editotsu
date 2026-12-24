package ani.dantotsu.media

import ani.dantotsu.connections.anilist.api.MediaFormat
import ani.dantotsu.connections.anilist.api.MediaRank
import ani.dantotsu.connections.anilist.api.MediaSeason
import org.junit.Assert.assertEquals
import org.junit.Test

class RankingSearchTest {
    @Test
    fun `a season's ranking searches that season`() {
        val rank = MediaRank(rank = 3, type = "POPULAR", format = MediaFormat.TV_SHORT, year = 2023, season = MediaSeason.FALL, allTime = false)
        assertEquals(
            mapOf("type" to "ANIME", "sortBy" to "POPULARITY_DESC", "format" to "TV SHORT", "seasonYear" to "2023", "season" to "FALL"),
            RankingSearch.extras(rank, "ANIME"),
        )
    }

    @Test
    fun `an all time ranking has no year`() {
        val rank = MediaRank(rank = 1, type = "RATED", format = MediaFormat.MANGA, year = 2020, allTime = true)
        assertEquals(mapOf("type" to "MANGA", "sortBy" to "SCORE_DESC", "format" to "MANGA"), RankingSearch.extras(rank, "MANGA"))
    }
}
