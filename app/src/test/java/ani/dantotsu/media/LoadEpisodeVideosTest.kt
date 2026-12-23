package ani.dantotsu.media

import ani.dantotsu.media.anime.Episode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LoadEpisodeVideosTest {

    /** The player restarts on every episode it is told about; opening the server list must not do that. */
    @Test
    fun loadingTheServerListDoesNotRestartThePlayer() {
        val model = MediaDetailsViewModel()
        val told = mutableListOf<String>()
        model.getEpisode().observeForever { ep -> ep?.let { told += it.number } }
        val episode = Episode("1", link = "/1")

        runBlocking { model.loadEpisodeVideos(episode, 0) }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), told)

        model.setEpisode(episode, "test")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf("1"), told)
    }
}
