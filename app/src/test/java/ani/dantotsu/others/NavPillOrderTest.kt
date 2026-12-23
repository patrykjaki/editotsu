package ani.dantotsu.others

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.others.NavTab.ANIME
import ani.dantotsu.others.NavTab.HOME
import ani.dantotsu.others.NavTab.SEARCH
import ani.dantotsu.settings.saving.PrefManager
import org.junit.Assert.assertEquals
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
}
