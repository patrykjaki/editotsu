package ani.dantotsu.media.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeTitlesTest {
    @Test
    fun stripsEpisodeNumberPrefixes() {
        assertEquals("Final Atonement", EpisodeTitles.sourceTitle("Episode 237 - Final Atonement"))
        assertEquals("Meal Time", EpisodeTitles.sourceTitle("Ep. 235: Meal Time"))
        assertEquals("The Return", EpisodeTitles.sourceTitle("EP12 | The Return"))
        assertEquals("Part 2", EpisodeTitles.sourceTitle("Episode 5.5 – Part 2"))
    }

    @Test
    fun keepsTitlesWithoutAPrefix() {
        assertEquals("Meal Time", EpisodeTitles.sourceTitle("Meal Time"))
        assertEquals("Eighty-Six", EpisodeTitles.sourceTitle("Eighty-Six"))
    }

    @Test
    fun nullWhenOnlyTheNumberIsLeft() {
        assertNull(EpisodeTitles.sourceTitle("Episode 237"))
        assertNull(EpisodeTitles.sourceTitle("237"))
        assertNull(EpisodeTitles.sourceTitle("null"))
        assertNull(EpisodeTitles.sourceTitle("  "))
    }
}
