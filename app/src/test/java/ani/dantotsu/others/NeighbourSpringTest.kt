package ani.dantotsu.others

import android.app.Activity
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.themes.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NeighbourSpringTest {
    private lateinit var list: FrameLayout
    private lateinit var header: FrameLayout
    private lateinit var group: ExpressiveSegmentGroup

    @Before
    fun setUp() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val context = ContextThemeWrapper(activity, ThemeManager.styleResFor("OCEAN", useOLED = false))
        list = FrameLayout(context)
        header = FrameLayout(context)
        group = ExpressiveSegmentGroup(context)
        repeat(3) { group.addView(LayoutInflater.from(context).inflate(R.layout.item_segment, group, false)) }
        header.addView(group, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        list.addView(header)
        activity.setContentView(list)
        idle(100)
    }

    private fun widths() = (0 until group.childCount).map { group.getChildAt(it).width }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun assertSprings() {
        val before = widths()
        group.getChildAt(2).isPressed = true
        idle(600)
        val held = widths()
        assertTrue("$before -> $held", held[2] > before[2])
        assertTrue("$before -> $held", held[1] < before[1])
        assertEquals(before[0], held[0])

        group.getChildAt(2).isPressed = false
        idle(2_000)
        assertEquals(before, widths())
    }

    @Test
    fun `a pressed segment takes space from its neighbour and gives it back`() = assertSprings()

    @Test
    fun `it still does after its page left the screen and came back`() {
        list.removeView(header)
        idle(100)
        list.addView(header)
        idle(100)
        assertSprings()
    }
}
