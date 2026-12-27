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
    fun backticksBecomeApostrophes() {
        assertEquals("The Journey's End", EpisodeTitles.clean("The Journey`s End"))
        assertEquals("It Didn't Have to Be Magic...", EpisodeTitles.sourceTitle("Episode 2 - It Didn`t Have to Be Magic..."))
    }

    @Test
    fun nullWhenOnlyTheNumberIsLeft() {
        assertNull(EpisodeTitles.sourceTitle("Episode 237"))
        assertNull(EpisodeTitles.sourceTitle("237"))
        assertNull(EpisodeTitles.sourceTitle("null"))
        assertNull(EpisodeTitles.sourceTitle("  "))
    }

    /** The row said Downloaded but kept the turning icon when both changes arrived together. */
    @Test
    fun finishedDownloadUpdatesTheWholeRow() {
        val progress = EpisodeAdapter.PAYLOAD_PROGRESS
        val state = EpisodeAdapter.PAYLOAD_DOWNLOAD_STATE
        assertEquals(state, EpisodeAdapter.partToUpdate(listOf(progress, progress, state)))
        assertEquals(progress, EpisodeAdapter.partToUpdate(listOf(progress)))
        assertEquals(null, EpisodeAdapter.partToUpdate(listOf("other")))
    }
}
