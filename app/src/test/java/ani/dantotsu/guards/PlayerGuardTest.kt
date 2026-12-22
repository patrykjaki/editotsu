package ani.dantotsu.guards

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class PlayerGuardTest {
    /** mpv reports its own 960x540 window there before a file loads: "Quality: 540p" on a 1080p episode. */
    @Test
    fun `video size never comes from the mpv window`() {
        val engine = File("src/main/java/ani/dantotsu/media/anime/player/MpvPlaybackEngine.kt").readText()
        listOf("\"dwidth\"", "\"dheight\"").forEach { assertFalse(it, engine.contains(it)) }
    }
}
