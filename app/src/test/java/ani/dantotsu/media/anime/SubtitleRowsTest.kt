package ani.dantotsu.media.anime

import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.parsers.Subtitle
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two subtitles were eight rows, two of them marked as playing. */
class SubtitleRowsTest {
    private val full = Subtitle("English (US)", "file:///full.ass")
    private val captions = Subtitle("English (US) (CC)", "file:///captions.ass")
    private val source = listOf(full, captions)
    private fun track(id: Int, name: String, external: Boolean, selected: Boolean = false) =
        PlayerTrack(id, TrackType.SUBTITLE, name = name, external = external, selected = selected)

    @Test
    fun `attached files of the source are not listed again`() {
        val inVideo = track(3, "English (US)", external = false)
        val tracks = listOf(track(1, "English (US)", true, selected = true), track(2, "English (US) (CC)", true), inVideo)
        assertEquals(listOf(inVideo), SubtitleRows.ownTracks(tracks, source))
        assertEquals(full, SubtitleRows.playing(tracks, source))
        assertEquals(tracks, SubtitleRows.ownTracks(tracks, emptyList()))
        assertEquals(null, SubtitleRows.playing(listOf(inVideo.copy(selected = true)), source))
    }

    @Test
    fun `the same file on another server is shown once`() {
        val german = Subtitle("German", "file:///german.ass")
        val others = listOf("720p" to full, "720p" to german, "360p" to german, "360p" to captions)
        assertEquals(listOf("720p" to german), SubtitleRows.onlyElsewhere(others, source))
    }
}
