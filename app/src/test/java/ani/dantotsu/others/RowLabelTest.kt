package ani.dantotsu.others

import android.app.Activity
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.FrameLayout
import ani.dantotsu.databinding.ItemSourceEmptyBinding
import ani.dantotsu.themes.ThemeManager
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** "Try another source" lost its last word whenever it or the button beside it was tapped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RowLabelTest {

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun textRoom(b: MaterialButton) = b.width - b.compoundPaddingLeft - b.compoundPaddingRight

    @Test
    fun `a label keeps its line while the buttons trade width`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val context = ContextThemeWrapper(activity, ThemeManager.styleResFor("OCEAN", useOLED = false))
        val b = ItemSourceEmptyBinding.inflate(LayoutInflater.from(context))
        b.root.visibility = android.view.View.VISIBLE
        activity.setContentView(FrameLayout(context).apply { addView(b.root) })
        idle(100)
        val buttons = listOf(b.tryAnotherSourceButton, b.faqbutton)
        val widths = buttons.map { it.width }
        val rooms = buttons.map(::textRoom)
        assertEquals(listOf(1, 1), buttons.map { it.lineCount })

        for (tapped in buttons) {
            var grew = false
            tapped.isPressed = true
            repeat(80) { frame ->
                if (frame == 5) tapped.isPressed = false
                idle(16)
                grew = grew || tapped.width > widths[buttons.indexOf(tapped)]
                assertEquals("frame $frame", listOf(1, 1), buttons.map { it.lineCount })
                assertEquals("frame $frame", rooms, buttons.map(::textRoom))
            }
            assertTrue("it still bounces", grew)
            assertEquals(widths, buttons.map { it.width })
        }
    }
}
