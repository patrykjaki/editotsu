package ani.dantotsu.download

import ani.dantotsu.media.MediaType
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.parsers.VideoContainer
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tap on something downloaded opens the file, not the source's servers. */
class SavedCopyTest {

    private fun server(name: String, saved: Boolean = false) = object : VideoExtractor() {
        override val server = VideoServer(name, offline = saved, extraData = null)
        override suspend fun extract() = VideoContainer(emptyList())
    }

    @Test
    fun `an episode is found by its number and title`() {
        val saved = listOf(
            DownloadedType("Other", "1", MediaType.ANIME),
            DownloadedType("Show", "2", MediaType.ANIME),
        )
        assertEquals("Show", saved.savedEpisode("2") { it == "Show" }?.titleName)
        assertNull(saved.savedEpisode("1") { it == "Show" })
    }

    @Test
    fun `another version of a chapter is not the saved one`() {
        val saved = listOf(DownloadedType("Show", "Ch. 1", MediaType.MANGA, scanlator = "Official"))
        assertEquals("Ch. 1", saved.savedChapter("Ch. 1-Official") { true }?.chapterName)
        assertNull(saved.savedChapter("Ch. 1-Unofficial") { true })
    }

    @Test
    fun `a deleted copy leaves the servers and an empty list loads again`() {
        val ep = Episode("1", extractors = mutableListOf(server("A")), allStreams = true)
        ep.setSavedCopy(server("file", saved = true))
        assertEquals("file", ep.savedCopy?.server?.name)
        ep.setSavedCopy(null)
        assertEquals(listOf("A"), ep.extractors?.map { it.server.name })
        assertTrue(ep.allStreams)

        val only = Episode("2", extractors = mutableListOf(server("file", saved = true)), allStreams = true)
        only.setSavedCopy(null)
        assertTrue(only.extractors!!.isEmpty())
        assertFalse(only.allStreams)
    }
}
