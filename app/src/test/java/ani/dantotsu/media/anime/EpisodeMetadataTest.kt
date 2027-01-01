package ani.dantotsu.media.anime

import ani.dantotsu.FileUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeMetadataTest {
    private fun anime() = Anime().apply {
        fillerEpisodes = mapOf("1" to Episode("1", title = "MAL title", filler = true, date = "2020-01-01"))
        kitsuEpisodes = mapOf("1" to Episode("1", title = "Kitsu title", desc = "Kitsu story", thumb = FileUrl("kitsu")))
        anifyEpisodes = mapOf("1" to Episode("1", title = "AniZip title", desc = "AniZip story", thumb = FileUrl("anizip"), extra = mapOf("airDate" to "2020-01-02T10:00", "rating" to "8.1")))
    }

    @Test
    fun theChosenOneGoesLastAndTitlesAlwaysStartWithAniZip() {
        val episode = Episode("1", title = "Episode 1 - own")
        EpisodeMetadata.addTo(mapOf("1" to episode), anime(), kitsuWins = true)
        assertEquals("Kitsu story", episode.desc)
        assertEquals("kitsu", episode.thumb?.url)
        assertEquals("AniZip title", episode.title)
        assertTrue(episode.filler)
        assertEquals("2020-01-02", episode.date)
        assertEquals("8.1", episode.rating)
        EpisodeMetadata.addTo(mapOf("1" to episode), anime(), kitsuWins = false)
        assertEquals("AniZip story", episode.desc)
        assertEquals("anizip", episode.thumb?.url)
    }

    @Test
    fun withoutAnyItKeepsWhatTheSourceHas() {
        val episode = Episode("2", desc = "own", thumb = FileUrl("own"))
        EpisodeMetadata.addTo(mapOf("2" to episode), null, kitsuWins = true)
        assertEquals("own", episode.desc)
        assertEquals("own", episode.thumb?.url)
        assertEquals("Episode 2", episode.title)
    }
}
