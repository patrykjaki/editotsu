package ani.dantotsu.others

import android.view.LayoutInflater
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.themes.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real text widths
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w412dp-h915dp-420dpi")
class NavTabLabelTest {
    @Test
    fun `every tab's name fits in the bar`() {
        // an activity, for its text views are the ones that shrink a long word
        val context = Robolectric.buildActivity(AppCompatActivity::class.java).apply {
            get().setTheme(ThemeManager.styleResFor("OCEAN", useOLED = false))
        }.create().get()
        NavTab.entries.forEach { tab ->
            val view = LayoutInflater.from(context).inflate(R.layout.item_nav_tab, FrameLayout(context), false)
            val label = view.findViewById<TextView>(R.id.navTabLabel).apply { setText(tab.label) }
            repeat(2) { // the size is chosen in the first pass
                view.measure(
                    MeasureSpec.makeMeasureSpec(view.layoutParams.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(view.layoutParams.height, MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }
            val sp = label.textSize / context.resources.displayMetrics.scaledDensity
            assertEquals("${label.text} is cut", 1, label.layout.lineCount)
            assertTrue("${label.text} is only $sp sp", sp >= 10f)
        }
    }
}
