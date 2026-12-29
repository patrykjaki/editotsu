package ani.dantotsu.parsers

import ani.dantotsu.FileUrl
import ani.dantotsu.Lazier
import ani.dantotsu.media.Media
import ani.dantotsu.screenshots.ScreenshotTestApp
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Wrong title?" while the first search is still running, and on the next visit. */
@RunWith(RobolectricTestRunner::class)
@Config(application = ScreenshotTestApp::class)
class PickShowTest {
    private val wrong = ShowResponse("Show", "wrong", FileUrl(""))
    private val right = ShowResponse("Show 2", "right", FileUrl(""))
    private val gate = CompletableDeferred<Unit>()

    private inner class Site : AnimeParser() {
        override val name = "Site"
        override val saveName = "site"
        override val hostUrl = "https://example.org"
        override suspend fun search(query: String): List<ShowResponse> { gate.await(); return listOf(wrong) }
        override suspend fun loadEpisodes(animeLink: String, extra: Map<String, String>?, sAnime: SAnime) =
            listOf(Episode("1", animeLink))
        override suspend fun loadVideoServers(episodeLink: String, extra: Map<String, String>?, sEpisode: eu.kanade.tachiyomi.animesource.model.SEpisode) =
            emptyList<VideoServer>()
        override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? = null
    }

    private val sources = object : WatchSources() {
        override val list: List<Lazier<BaseParser>> = listOf(Lazier({ Site() }, "Site"))
    }
    private val media = Media(id = 5, name = "Show", nameRomaji = "Show", userPreferredName = "Show", isAdult = false)

    @Test
    fun `a pick made during the first search is not undone by it`() = runBlocking {
        val first = async { sources.loadEpisodesFromMedia(0, media, onCached = {}) }
        repeat(20) { yield() }
        assertEquals("right", sources.pickShow(0, media.id, right).values.single().link)
        gate.complete(Unit)
        first.await()
        assertEquals("right", sources.savedLink(0, media.id))
        assertEquals("right", WatchSources.episodeCache.load("site", media.id)!!.values.single().link)
    }
}
