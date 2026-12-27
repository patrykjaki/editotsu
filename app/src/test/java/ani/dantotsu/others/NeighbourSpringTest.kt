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

    @Test
    fun `a tap that also changes the widths still bounces, and settles on the new ones`() {
        val pressed = group.getChildAt(2)
        group.shareBy(listOf(2f, 1f, 1f), animate = false)
        idle(100)
        pressed.isPressed = true
        idle(300)
        val held = pressed.width
        // the row is shared anew while the finger is still down
        group.shareBy(listOf(2f, 1f, 1f), animate = false)
        idle(32)
        assertEquals(held.toFloat(), pressed.width.toFloat(), 2f)

        group.shareBy(listOf(1f, 1f, 2f), animate = false)
        pressed.isPressed = false
        idle(2_000)
        val after = widths()
        assertEquals(after[0].toFloat(), after[1].toFloat(), 2f)
        assertEquals(after[0] * 2f, after[2].toFloat(), 4f)
    }

    @Test
    fun `a pressed tile takes space from those beside it, not from the row under it`() {
        val grid = tileGrid(header.context, columns = 4)
        repeat(8) { IconTile.into(grid, R.drawable.ic_incognito_24, R.string.tile_incognito, R.string.tile_incognito) }
        list.addView(grid)
        idle(100)
        fun bounds() = (0 until grid.childCount).map { grid.getChildAt(it).run { left to right } }
        val before = bounds()

        grid.getChildAt(1).isPressed = true
        idle(600)
        val held = bounds()
        assertTrue("$before -> $held", held[1].first < before[1].first && held[1].second > before[1].second)
        assertTrue("$before -> $held", held[0].second < before[0].second && held[2].first > before[2].first)
        assertEquals("the far edges stay", before[0].first to before[2].second, held[0].first to held[2].second)
        assertEquals(before.drop(3), held.drop(3))

        grid.getChildAt(1).isPressed = false
        idle(2_000)
        assertEquals(before, bounds())
    }
}
