package ani.dantotsu.media.anime.player

import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class PlayerInfoDotTest {
    /** Hiding the quality in the player's settings left the dot behind the title. */
    @Test
    fun `the dot goes with the video info`() {
        val controls = FrameLayout(ApplicationProvider.getApplicationContext())
        fun text(id: Int, value: String) = TextView(controls.context).also { it.id = id; it.text = value; controls.addView(it) }
        val title = text(R.id.exo_anime_title, "Title")
        val dot = text(R.id.exo_video_info_sep, " · ")
        val info = text(R.id.exo_video_info, "1080p")
        fun shown(): Boolean { PlayerButtons.showInfoDot(controls); return dot.isVisible }

        assertEquals(true, shown())
        info.isVisible = false
        assertEquals(false, shown())
        info.isVisible = true
        assertEquals(true, shown())
        info.text = ""
        assertEquals(false, shown())
        info.text = "720p"
        title.text = ""
        assertEquals(false, shown())
    }
}
