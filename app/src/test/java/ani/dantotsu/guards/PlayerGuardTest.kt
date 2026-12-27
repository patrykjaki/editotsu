package ani.dantotsu.guards

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerGuardTest {
    /** mpv reports its own 960x540 window there before a file loads: "Quality: 540p" on a 1080p episode. */
    @Test
    fun `video size never comes from the mpv window`() {
        val engine = File("src/main/java/ani/dantotsu/media/anime/player/MpvPlaybackEngine.kt").readText()
        listOf("\"dwidth\"", "\"dheight\"").forEach { assertFalse(it, engine.contains(it)) }
    }

    /** App start, the switch and the player asked together: the second server found its port taken. */
    @Test
    fun `the torrent server starts and stops one at a time`() {
        val manager = File("src/main/java/ani/dantotsu/torrent/TorrentServerManager.kt").readText()
        listOf("start", "stop").forEach {
            assertTrue(it, manager.contains(Regex("@Synchronized\\s+fun $it\\(\\)")))
        }
    }
}
