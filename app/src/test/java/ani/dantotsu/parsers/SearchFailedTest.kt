package ani.dantotsu.parsers

import ani.dantotsu.FileUrl
import ani.dantotsu.Lazier
import ani.dantotsu.media.Media
import ani.dantotsu.screenshots.ScreenshotTestApp
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A source that answers with an error is not one that doesn't have the title. */
@RunWith(RobolectricTestRunner::class)
@Config(application = ScreenshotTestApp::class)
class SearchFailedTest {
    private class Site(private val answer: (String) -> List<ShowResponse>) : AnimeParser() {
        override val name = "Site"
        override val saveName = "failing-site"
        override val hostUrl = "https://example.org"
        override suspend fun search(query: String) = answer(query)
        override suspend fun loadEpisodes(animeLink: String, extra: Map<String, String>?, sAnime: SAnime) =
            listOf(Episode("1", animeLink))
        override suspend fun loadVideoServers(episodeLink: String, extra: Map<String, String>?, sEpisode: eu.kanade.tachiyomi.animesource.model.SEpisode) =
            emptyList<VideoServer>()
        override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? = null
    }

    /** What the page gets: the episodes, and whether the search failed. */
    private fun load(id: Int, answer: (String) -> List<ShowResponse>): Pair<List<String>, Boolean> = runBlocking {
        val site = Site(answer)
        val sources = object : WatchSources() {
            override val list: List<Lazier<BaseParser>> = listOf(Lazier({ site }, "Site"))
        }
        val media = Media(id = id, name = "Show", nameRomaji = "Shou", userPreferredName = "Show", isAdult = false)
        sources.loadEpisodesFromMedia(0, media).values.mapNotNull { it.link } to site.searchFailed
    }

    @Test
    fun `an error is remembered as one`() {
        val (episodes, failed) = load(61) { error("HTTP 500") }
        assertTrue(episodes.isEmpty())
        assertTrue(failed)
    }

    @Test
    fun `no result is not an error`() {
        val (episodes, failed) = load(62) { emptyList() }
        assertTrue(episodes.isEmpty())
        assertFalse(failed)
    }

    @Test
    fun `another name that is found makes up for the failed one`() {
        val (episodes, failed) = load(63) { query ->
            if (query == "Show") error("HTTP 500") else listOf(ShowResponse("Shou", "found", FileUrl("")))
        }
        assertEquals(listOf("found"), episodes)
        assertFalse(failed)
    }
}
