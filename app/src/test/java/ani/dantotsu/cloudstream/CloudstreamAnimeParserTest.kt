package ani.dantotsu.cloudstream

import androidx.test.ext.junit.runners.AndroidJUnit4
import ani.dantotsu.screenshots.ScreenshotTestApp
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = ScreenshotTestApp::class, sdk = [36])
class CloudstreamAnimeParserTest {

    private open class Site : MainAPI() {
        override var name = "Site"
        override var mainUrl = "https://site.example"
        protected fun hit(title: String): SearchResponse = newAnimeSearchResponse(title, "$mainUrl/$title", TvType.Anime)
        protected fun episode(number: Int, link: String, inSeason: Int? = null): Episode =
            newEpisode("$mainUrl/$link", { episode = number; season = inSeason }, false)
    }

    private fun episodesOf(site: MainAPI, dub: Boolean = false) = runBlocking {
        CloudstreamAnimeParser(site).apply { selectDub = dub }.let { it to it.loadEpisodes("x", null, SAnime.create()) }
    }

    @Test
    fun `plugins with the paged search and with the older one are both searched`() = runBlocking {
        val paged = object : Site() {
            override suspend fun search(query: String, page: Int) = newSearchResponseList(listOf(hit("$query $page")), true)
        }
        val older = object : Site() {
            override suspend fun search(query: String): List<SearchResponse> = listOf(hit(query))
        }
        assertEquals(listOf("Title 1"), CloudstreamAnimeParser(paged).search("Title").map { it.name })
        assertEquals(listOf("Title"), CloudstreamAnimeParser(older).search("Title").map { it.name })
    }

    @Test
    fun `a movie plays its data, not its page`() {
        val (_, episodes) = episodesOf(object : Site() {
            override suspend fun load(url: String): LoadResponse =
                newMovieLoadResponse("Film", "$mainUrl/page", TvType.Movie, "$mainUrl/play")
        })
        assertEquals(listOf("https://site.example/play"), episodes.map { it.link })
    }

    @Test
    fun `sub and dub of one title can be switched`() {
        val both = object : Site() {
            override suspend fun load(url: String): LoadResponse = newAnimeLoadResponse("Show", url, TvType.Anime) {
                episodes = mutableMapOf(
                    DubStatus.Subbed to listOf(episode(1, "sub1"), episode(2, "sub2")),
                    DubStatus.Dubbed to listOf(episode(1, "dub1")),
                )
            }
        }
        val (parser, sub) = episodesOf(both)
        assertTrue(parser.isDubAvailableSeparately())
        assertEquals(listOf("sub1", "sub2"), sub.map { it.link.substringAfterLast('/') })
        assertEquals(listOf("dub1"), episodesOf(both, dub = true).second.map { it.link.substringAfterLast('/') })

        val onlySub = object : Site() {
            override suspend fun load(url: String): LoadResponse = newAnimeLoadResponse("Show", url, TvType.Anime) {
                episodes = mutableMapOf(DubStatus.Subbed to listOf(episode(1, "sub1")))
            }
        }
        val (single, episodes) = episodesOf(onlySub, dub = true)
        assertFalse(single.isDubAvailableSeparately())
        assertEquals(1, episodes.size)
    }

    @Test
    fun `seasons that count from one again keep all their episodes`() {
        fun series(vararg list: Pair<Int, Int>) = object : Site() {
            override suspend fun load(url: String): LoadResponse = newTvSeriesLoadResponse(
                "Show", url, TvType.TvSeries, list.map { (season, number) -> episode(number, "s$season-$number", season) },
            )
        }
        assertEquals(listOf("1", "2", "3", "4"), episodesOf(series(1 to 1, 1 to 2, 2 to 1, 2 to 2)).second.map { it.number })
        assertEquals(listOf("13", "14"), episodesOf(series(2 to 13, 2 to 14)).second.map { it.number })
    }

    @Test
    fun `each episode keeps its own links and subtitles, and an unknown quality stays unknown`() = runBlocking {
        val parser = CloudstreamAnimeParser(object : Site() {
            override suspend fun loadLinks(
                data: String, isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit,
            ): Boolean {
                subtitleCallback(newSubtitleFile("English", "$data.vtt"))
                callback(newExtractorLink(name, "Server", "$data.mp4") {
                    quality = if (data.endsWith("1")) Qualities.Unknown.value else Qualities.P720.value
                })
                return true
            }
        })
        val first = parser.loadVideoServers("https://site.example/1", null, SEpisode.create()).single()
        val next = parser.loadVideoServers("https://site.example/2", null, SEpisode.create()).single()
        val playing = parser.getVideoExtractor(first)!!.extract()
        assertEquals(null, playing.videos.single().quality)
        assertEquals("https://site.example/1.vtt", playing.subtitles.single().file.url)
        assertEquals(720, parser.getVideoExtractor(next)!!.extract().videos.single().quality)
    }

    @Test
    fun `a dead host does not hold back the servers that answered, and a late subtitle still arrives`() = runBlocking {
        val lateSubtitle = CompletableDeferred<Unit>()
        val sent = CompletableDeferred<Unit>()
        val parser = CloudstreamAnimeParser(object : Site() {
            override suspend fun loadLinks(
                data: String, isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit,
            ): Boolean {
                subtitleCallback(newSubtitleFile("English", "$data.vtt"))
                callback(newExtractorLink(name, "Server", "$data.mp4"))
                lateSubtitle.await()
                subtitleCallback(newSubtitleFile("Polish", "$data.pl.vtt"))
                sent.complete(Unit)
                awaitCancellation()
            }
        })
        val server = withTimeout(20_000) {
            parser.loadVideoServers("https://site.example/1", null, SEpisode.create()).single()
        }
        lateSubtitle.complete(Unit)
        withTimeout(20_000) { sent.await() }
        assertEquals(listOf("English", "Polish"), parser.getVideoExtractor(server)!!.extract().subtitles.map { it.language })
    }

    @Test
    fun `an episode without a number is counted after the others and keeps its name`() {
        val episodes = episodesOf(object : Site() {
            override suspend fun load(url: String): LoadResponse = newTvSeriesLoadResponse(
                "Show", url, TvType.TvSeries,
                listOf(episode(1, "1"), newEpisode("$mainUrl/special", { name = "Episode Special" }, false)),
            )
        }).second
        assertEquals(listOf("1", "2"), episodes.map { it.number })
        assertEquals("Episode Special", episodes.last().title)
    }
}
