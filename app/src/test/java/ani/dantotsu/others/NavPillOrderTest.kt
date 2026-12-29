package ani.dantotsu.others

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.others.NavTab.ANIME
import ani.dantotsu.others.NavTab.HOME
import ani.dantotsu.others.NavTab.SEARCH
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class NavPillOrderTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() = PrefManager.init(app)

    @Test
    fun `a tab taken out halfway through a slide comes back on its own place`() {
        NavTab.save(listOf(ANIME, SEARCH, HOME))
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        val name = app.getString(SEARCH.label)
        fun search(): View = (0 until row.childCount).map(row::getChildAt).first { it.contentDescription == name }

        val tab = search()
        tab.translationX = 58f
        tab.translationY = 20f
        NavTab.save(listOf(ANIME, HOME))
        pill.applyTabs()
        NavTab.save(listOf(SEARCH, ANIME, HOME))
        pill.applyTabs()

        assertEquals(tab, search())
        assertEquals(0f, tab.translationX)
        assertEquals(0f, tab.translationY)
    }

    @Test
    fun `keyboard focus has the shape of the tab, not the system's box`() {
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        (0 until row.childCount).map(row::getChildAt).forEach {
            assertEquals(false, it.defaultFocusHighlightEnabled)
            assertTrue(it.background.isStateful)
        }
    }

    @Test
    fun `a tab the account doesn't have is dimmed and does nothing until it works again`() {
        PrefManager.setVal(PrefName.RescueMode, true)
        NavTab.save(listOf(NavTab.HOME, NavTab.FEED))
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        val opened = mutableListOf<Int>()
        pill.onTabSelected = { opened += it }
        pill.refreshAccount()
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        val feed = (0 until row.childCount).map(row::getChildAt).first { it.contentDescription == app.getString(NavTab.FEED.label) }
        assertEquals(0.38f, feed.alpha, 0.01f)
        feed.performClick()
        assertEquals(emptyList<Int>(), opened)
        assertTrue("it can still be held and moved", feed.isEnabled && feed.performLongClick())
        val info = feed.createAccessibilityNodeInfo()
        assertEquals("a screen reader hears that it is off", false, info.isEnabled)

        PrefManager.setVal(PrefName.RescueMode, false)
        pill.refreshAccount()
        assertEquals(1f, feed.alpha, 0.01f)
        feed.performClick()
        assertEquals(listOf(NavTab.FEED.page), opened)
    }

    /** They were fully visible at once, through the icon that was still on top of them. */
    @Test
    fun `tabs under the one let go stay faded until it has left them`() {
        NavTab.save(listOf(ANIME, SEARCH, HOME))
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        pill.onArranged = {}
        pill.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY))
        pill.layout(0, 0, 800, 200)
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        fun tab(of: NavTab) = (0 until row.childCount).map(row::getChildAt).first { it.contentDescription == app.getString(of.label) }
        val held = tab(ANIME)
        val passed = tab(SEARCH)
        val start = row.left + held.left + held.width / 2f
        val middle = row.top + held.top + held.height / 2f
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, middle, 0).let { pill.dispatchTouchEvent(it); it.recycle() }

        touch(MotionEvent.ACTION_DOWN, start)
        touch(MotionEvent.ACTION_MOVE, start + 30f)
        touch(MotionEvent.ACTION_MOVE, start + (passed.left - held.left) * 0.45f)
        assertTrue("the drag has not started", held.translationX > 0f)
        // where the neighbour stands when the held one is right over it
        held.translationX = (passed.left - held.left).toFloat()
        touch(MotionEvent.ACTION_CANCEL, start)
        assertEquals(0f, passed.alpha)
    }

    /** Nothing is open in the picker of Settings: every tab is an icon, none stands out as chosen. */
    @Test
    fun `no tab looks chosen while arranging`() {
        NavTab.save(listOf(ANIME, SEARCH, HOME))
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        fun names() = (0 until row.childCount).map(row::getChildAt)
            .mapNotNull { it.findViewById<View>(R.id.navTabLabel) }.count { it.visibility == View.VISIBLE && it.alpha > 0f }

        assertEquals(1, names())
        pill.onArranged = {}
        assertEquals(0, names())
    }

    /** The allowed range was built from first to last, which is upside down when the row runs right to left. */
    @Test
    fun `a tab can be moved in a right to left language`() {
        NavTab.save(listOf(ANIME, SEARCH, HOME))
        val pill = ExpressiveNavPill(ContextThemeWrapper(app, R.style.Theme_Dantotsu_Ocean))
        pill.layoutDirection = View.LAYOUT_DIRECTION_RTL
        pill.onArranged = {}
        pill.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY))
        pill.layout(0, 0, 800, 200)
        val row = pill.findViewById<ViewGroup>(R.id.navPillRow)
        val held = (0 until row.childCount).map(row::getChildAt).first { it.contentDescription == app.getString(ANIME.label) }
        val start = row.left + held.left + held.width / 2f
        val middle = row.top + held.top + held.height / 2f
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, middle, 0).let { pill.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, start)
        touch(MotionEvent.ACTION_MOVE, start - 30f)
        touch(MotionEvent.ACTION_MOVE, start - 200f)
        assertTrue("the drag has not started", held.translationX < 0f)
        touch(MotionEvent.ACTION_UP, start - 200f)
    }
}
