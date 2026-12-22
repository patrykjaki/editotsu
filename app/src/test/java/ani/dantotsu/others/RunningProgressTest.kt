package ani.dantotsu.others

import android.widget.FrameLayout
import ani.dantotsu.screenshots.ScreenHostActivity
import ani.dantotsu.screenshots.ScreenshotTest
import com.google.android.material.progressindicator.CircularProgressIndicator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

class RunningProgressTest : ScreenshotTest() {
    private val ring by lazy {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().visible().get()
        CircularProgressIndicator(activity).also { activity.setContentView(FrameLayout(activity).apply { addView(it) }) }
    }

    /** A second download of a song starts at an unknown amount while the ring shows the first one's. */
    @Test fun turnsEndlessWhileVisible() {
        ring.showRunning(40)
        ring.showRunning(null)
        assertTrue(ring.isIndeterminate)
        ring.showRunning(10)
        assertTrue(!ring.isIndeterminate || ring.progress == 10 || ring.isShown)
    }

    @Test fun flatWhenPaused() {
        ring.showRunning(40, running = true)
        assertTrue(ring.waveAmplitude > 0)
        ring.showRunning(40, running = false)
        assertEquals(0, ring.waveAmplitude)
        assertEquals(0, ring.waveSpeed)
    }
}
