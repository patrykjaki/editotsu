package ani.dantotsu

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bottom bar lives as long as the main screen, so a page above it must let go of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class BaselineFollowerTest {

    private class Bar(context: Context) : View(context) {
        val listeners = mutableListOf<OnLayoutChangeListener>()
        override fun addOnLayoutChangeListener(listener: OnLayoutChangeListener) {
            listeners += listener
            super.addOnLayoutChangeListener(listener)
        }

        override fun removeOnLayoutChangeListener(listener: OnLayoutChangeListener?) {
            listeners -= listener!!
            super.removeOnLayoutChangeListener(listener)
        }
    }

    @Test
    fun `a page follows the bar once, and only while it is shown`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity).also(activity::setContentView)
        val bar = Bar(activity).also(root::addView)
        val page = FrameLayout(activity)

        page.setBaseline(bar)
        root.addView(page)
        repeat(3) { page.setBaseline(bar) }
        assertEquals(1, bar.listeners.size)

        root.removeView(page)
        assertEquals(0, bar.listeners.size)
        root.addView(page)
        assertEquals(1, bar.listeners.size)
    }
}
