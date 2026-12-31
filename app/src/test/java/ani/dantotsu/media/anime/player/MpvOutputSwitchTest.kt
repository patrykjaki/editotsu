package ani.dantotsu.media.anime.player

import android.graphics.SurfaceTexture
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The video track must be off whenever the output is, or mpv waits on a decoder nobody reads from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MpvOutputSwitchTest {

    private val calls = mutableListOf<String>()
    private val fake = FakeMpvClient()
    private val engine = MpvPlaybackEngine(null, object : MpvClient by fake {
        override fun setPropertyString(name: String, value: String) {
            fake.setPropertyString(name, value)
            if (name in setOf("vo", "vid", "hwdec", "vd-lavc-skipframe")) calls.add("$name=$value")
        }

        override fun attachSurface(surface: Surface) = Unit.also { calls.add("attach") }
        override fun detachSurface() = Unit.also { calls.add("detach") }
    })

    @Test
    fun `losing the window turns the track off before the output`() {
        engine.setVideoSurface(null)
        assertEquals(listOf("vid=no", "vo=null", "detach"), calls)
    }

    @Test
    fun `a new window gets its output first and the track last`() {
        engine.setVideoSurface(null)
        calls.clear()
        engine.setVideoSurface(Surface(SurfaceTexture(0)))
        assertEquals("attach", calls.first())
        assertEquals("vid=auto", calls.last())
        assertTrue("$calls", calls[calls.size - 2].startsWith("vo=") && calls[calls.size - 2] != "vo=null")
    }

    @Test
    fun `closing the player turns the track off before the output`() {
        engine.setVideoSurface(Surface(SurfaceTexture(0)))
        calls.clear()
        engine.release()
        assertEquals(listOf("vid=no", "vo=null", "detach"), calls)
    }

    @Test
    fun `a song keeps its picture loaded while the screen is off`() {
        engine.keepVideoWhenHidden = true
        engine.setVideoSurface(Surface(SurfaceTexture(0)))
        calls.clear()
        engine.setVideoSurface(null)
        // the software decoder first: a hardware one can't live without the window
        assertEquals(listOf("vd-lavc-skipframe=nokey", "hwdec=no", "vo=null", "detach"), calls)

        calls.clear()
        engine.setVideoSurface(Surface(SurfaceTexture(0)))
        assertTrue("$calls", "vid=no" !in calls)
        assertEquals(listOf("vid=auto", "vd-lavc-skipframe=default", "hwdec=auto"), calls.takeLast(3))
    }
}
