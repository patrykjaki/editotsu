package ani.dantotsu.media.anime.selector

import ani.dantotsu.FileUrl
import ani.dantotsu.parsers.ListCache
import ani.dantotsu.parsers.VideoServer
import eu.kanade.tachiyomi.animesource.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LastReleaseTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"
    private fun store() = LastReleaseStore(ListCache { tmp.root })
    private fun release(name: String = "A") = LastRelease(name, "title", magnet, "data")

    @Test
    fun comesBackForTheSameEpisodeSourceAndRelease() {
        store().remember("S", 1, "3", release())
        assertEquals(release(), store().find("S", 1, "3", "A"))
        assertNull(store().find("S", 1, "3", "another release"))
        assertNull(store().find("S", 1, "4", "A"))
        assertNull(store().find("other", 1, "3", "A"))
        assertNull(store().find("S", 2, "3", "A"))
    }

    @Test
    fun keepsOnlyTheLastFewEpisodes() {
        val store = store()
        (1..LastReleaseStore.EPISODES + 1).forEach { store.remember("S", 1, "$it", release()) }
        assertNull(store.find("S", 1, "1", "A"))
        assertEquals(release(), store.find("S", 1, "2", "A"))
    }

    @Test
    fun aDeadReleaseIsForgottenEvenWhenItIsTheOnlyOne() {
        val store = store()
        store.remember("S", 1, "3", release())
        store.forget("S", 1, "3")
        assertNull(store.find("S", 1, "3", "A"))
    }

    @Test
    fun onlyMagnetsAreRemembered() {
        val server = VideoServer("A", FileUrl(magnet), video = Video(videoUrl = magnet, videoTitle = "title", internalData = "data"))
        assertEquals(release(), LastRelease.of(server, magnet))
        assertNull(LastRelease.of(server, "https://example.com/video.mkv"))
        assertNull(LastRelease.of(VideoServer("A", magnet), magnet))
    }
}
