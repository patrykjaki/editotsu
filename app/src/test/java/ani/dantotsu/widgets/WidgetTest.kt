package ani.dantotsu.widgets

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.media.CalendarActivity
import ani.dantotsu.others.AppShortcuts
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.widgets.WidgetStyle.Role
import ani.dantotsu.widgets.continue_widget.ContinueWidget
import ani.dantotsu.widgets.continue_widget.StackWidget
import ani.dantotsu.widgets.statistics.ProfileStatsWidget
import ani.dantotsu.widgets.upcoming.UpcomingRemoteViewsFactory.Companion.countdown
import ani.dantotsu.widgets.upcoming.UpcomingWidget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], application = Application::class)
class WidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(context)

    @Before
    fun setUp() = PrefManager.init(context)

    private fun View.texts(): List<String> = when (this) {
        is TextView -> if (isVisible) listOf(text.toString()) else emptyList()
        is ViewGroup -> if (isVisible) children.flatMap { it.texts() }.toList() else emptyList()
        else -> emptyList()
    }

    /** With a provider that does nothing: the real one would update it too, on its own thread and from the internet. */
    private fun statsWidget() = shadowOf(manager).createWidget(AppWidgetProvider::class.java, R.layout.statistics_widget)

    private fun stats(id: Int): List<String> {
        runBlocking { ProfileStatsWidget.update(context, manager, id) }
        return shadowOf(manager).getViewFor(id).texts()
    }

    @Test
    fun `stats ask to sign in, and never show the numbers of another account`() {
        val id = statsWidget()
        assertEquals("Sign in", stats(id).last())
        assertFalse("Anime" in stats(id))
        assertTrue(shadowOf(manager).getViewFor(id).findViewById<View>(R.id.widgetContainer).hasOnClickListeners())

        WidgetKind.STATS.prefs(context, id).edit()
            .putLong("last_update", System.currentTimeMillis()).putInt("user_id", 1)
            .putString("user_name", "Someone").putInt("episodes_watched", 1234).putInt("minutes_watched", 59_040).commit()
        PrefManager.setVal(PrefName.AnilistUserId, "1")
        // How much more is shown depends on the size, which differs between the two Android versions.
        val shown = stats(id).dropWhile { it != "41" }
        assertEquals("Episodes", shown[shown.indexOf("1,234") + 1])
        PrefManager.setVal(PrefName.AnilistUserId, "")
        assertFalse("1,234" in stats(id))
    }

    @Test
    fun `stats stop asking to sign in before anything is loaded, and when loading fails`() {
        val id = statsWidget()
        assertTrue("Sign in" in stats(id))
        PrefManager.setVal(PrefName.AnilistUserId, "7")
        fun asksToSignIn() = "Sign in" in shadowOf(manager).getViewFor(id).texts()
        var whileLoading: Boolean? = null
        runBlocking { ProfileStatsWidget.update(context, manager, id) { whileLoading = asksToSignIn(); error("offline") } }
        assertEquals(false, whileLoading)
        assertFalse(asksToSignIn())
        PrefManager.setVal(PrefName.AnilistUserId, "")
    }

    @Test
    fun `continue shows whatever was opened last, watched or read`() {
        assertNull(ContinueWidget.last(context))
        ContinueWidget.watching(context, "Show", null, "Episode 7", 1)
        ContinueWidget.reading(context, "Book", null, "Chapter 3 (4/20)", 2)
        val last = ContinueWidget.last(context)!!
        assertEquals("Book", last.title)
        assertFalse(last.anime)
        assertEquals("MANGA", last.intent(context).getStringExtra("mediaType"))

        ContinueWidget.watching(context, "Show", null, "Episode 8", 1)
        assertEquals(listOf("Show" to "Episode 8", "Book" to "Chapter 3 (4/20)"), ContinueWidget.recent(context).map { it.title to it.detail })
        ContinueWidget.reading(context, "Book", null, "Chapter 4 (1/20)", 2)

        PrefManager.setVal(PrefName.Incognito, true)
        ContinueWidget.watching(context, "Secret", null, "Episode 1", 3)
        assertEquals("Book", ContinueWidget.last(context)!!.title)
    }

    /** Before Android 12 the size is picked here, so the layouts can be asked for by size. */
    @Test
    @Config(sdk = [30])
    fun `the play button continues, the cover opens the page`() {
        ContinueWidget.watching(context, "Frieren", null, "Episode 3", 7)
        val last = ContinueWidget.last(context)!!
        val cover = Bitmap.createBitmap(90, 130, Bitmap.Config.ARGB_8888)
        val id = shadowOf(manager).createWidget(AppWidgetProvider::class.java, R.layout.widget_continue)
        fun resumes(size: SizeF, target: Int): Boolean {
            manager.updateAppWidgetOptions(id, Bundle().apply {
                listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).forEach { putInt(it, size.width.toInt()) }
                listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).forEach { putInt(it, size.height.toInt()) }
            })
            val view = ContinueWidget.views(context, id, last, cover).apply(context, FrameLayout(context))
            view.findViewById<View>(target).performClick()
            val opened = shadowOf(context).nextStartedActivity
            val resume = opened.getBooleanExtra(MediaDetailsActivity.EXTRA_RESUME, false)
            assertEquals(opened.getBooleanExtra("continue", false), resume)
            return resume
        }
        SizeF(300f, 90f).let {
            assertTrue(resumes(it, R.id.widgetButton))
            assertFalse(resumes(it, R.id.widgetContainer))
        }
        SizeF(160f, 160f).let {
            assertTrue(resumes(it, R.id.widgetButtonShape))
            assertFalse(resumes(it, R.id.widgetContainer))
        }
        assertTrue("no room for the button", resumes(SizeF(160f, 60f), R.id.widgetContainer))
    }

    /** Reloading the list alone brought the previous colours back over the new ones. */
    @Test
    fun `upcoming sends its rows with the widget`() {
        val manager = AppWidgetManager.getInstance(context)
        val id = shadowOf(manager).createWidget(UpcomingWidget::class.java, R.layout.upcoming_widget)
        val code = java.io.File("src/main/java/ani/dantotsu/widgets/upcoming/UpcomingWidget.kt").readText()
        assertEquals(1, code.split("notifyAppWidgetViewDataChanged(").size - 1)
        assertTrue(code.indexOf("} else {") in 0 until code.indexOf("notifyAppWidgetViewDataChanged("))
        assertNotNull(shadowOf(manager).getViewFor(id))
    }

    @Test
    fun `widgets follow the app until that is switched off`() {
        val prefs = WidgetKind.UPCOMING.prefs(context, 5)
        assertTrue(WidgetKind.usesAppTheme(prefs))
        prefs.edit().putInt(WidgetKind.BACKGROUND, Color.RED).commit()
        assertTrue(WidgetKind.usesAppTheme(prefs))
        WidgetKind.setUsesAppTheme(prefs, false)
        assertFalse(WidgetKind.usesAppTheme(prefs))
    }

    @Test
    fun `the app theme gives a widget colours that can be read`() {
        listOf("OCEAN", "SAIKOU", "MONOCHROME (BETA)").forEach { theme ->
            PrefManager.setVal(PrefName.Theme, theme)
            listOf(false, true).forEach { dark ->
                val themed = ThemeManager.themedContext(context, dark)
                listOf(
                    Role.TITLE to Role.BACKGROUND, Role.TITLE to Role.ROW, Role.TEXT to Role.ROW,
                    Role.ON_ACCENT to Role.ACCENT, Role.ON_SECONDARY_TILE to Role.SECONDARY_TILE, Role.ON_TERTIARY_TILE to Role.TERTIARY_TILE,
                ).forEach { (text, back) ->
                    val contrast = androidx.core.graphics.ColorUtils.calculateContrast(themed.color(text), themed.color(back))
                    assertTrue("$theme dark=$dark $text on $back: $contrast", contrast >= 4.5)
                }
            }
        }
        PrefManager.setVal(PrefName.DarkMode, 1)
        val light = WidgetStyle.appTheme(context)
        PrefManager.setVal(PrefName.DarkMode, 2)
        assertNotEquals(light, WidgetStyle.appTheme(context))
    }

    private fun Context.color(role: Role) = android.util.TypedValue().also { theme.resolveAttribute(role.themeAttr, it, true) }.data

    @Test
    fun `countdowns are short`() {
        val hour = 3_600_000L
        assertEquals("1d 4h", countdown(28 * hour + 5))
        assertEquals("2d", countdown(48 * hour))
        assertEquals("16h", countdown(16 * hour + 1_740_000))
        assertEquals("45m", countdown(2_700_000))
        assertEquals("1m", countdown(10))
    }

    @Test
    fun `the biggest layout that fits is used`() {
        val sizes = listOf(SizeF(110f, 110f), SizeF(260f, 60f), SizeF(110f, 170f))
        assertEquals(sizes[2], WidgetStyle.bestFit(sizes, SizeF(180f, 200f)))
        assertEquals(sizes[1], WidgetStyle.bestFit(sizes, SizeF(320f, 90f)))
        assertEquals(sizes[0], WidgetStyle.bestFit(sizes, SizeF(80f, 40f)))
    }

    @Test
    @Config(sdk = [36])
    fun `the stack keeps titles whose cover can't be loaded`() {
        ContinueWidget.watching(context, "Show", null, "Episode 7", 1)
        ContinueWidget.watching(context, "Other show", "not a link", "Episode 2", 2)
        val cards = runBlocking { StackWidget.cards(context, 1, WidgetStyle.appTheme(context)) }
        assertEquals(listOf(2L, 1L), (0 until cards.itemCount).map(cards::getItemId))
    }

    /** A stack view measures its cards with an upper limit only. */
    @Test
    fun `every card of the stack has the same size`() {
        val style = WidgetStyle.appTheme(context)
        val sizes = listOf("Up", "A title that is a good deal longer than the other one").map {
            val opened = ContinueWidget.Last(it, "Episode 7", null, 1, true)
            val card = StackWidget.card(context, style, opened, style.plainArtwork).apply(context, FrameLayout(context))
            val limit = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)
            card.measure(limit, limit)
            card.measuredWidth to card.measuredHeight
        }
        assertEquals(listOf(400 to 400, 400 to 400), sizes)
    }

    @Test
    fun `every widget has its own name in the picker`() {
        val names = listOf(ContinueWidget::class.java, StackWidget::class.java, UpcomingWidget::class.java, ProfileStatsWidget::class.java).map {
            context.packageManager.getReceiverInfo(ComponentName(context, it), android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS).loadLabel(context.packageManager).toString()
        }
        assertEquals(listOf("Continue", "Continue stack", "Upcoming episodes", "Profile stats"), names)
        assertEquals(names, WidgetKind.entries.map { context.getString(it.title) })
    }

    @Test
    fun `holding the app icon offers the last title, unless the app is locked`() {
        fun labels() = AppShortcuts.build(context, ThemeManager.themedContext(context, true)).map { it.shortLabel }
        assertEquals(listOf("Search", "Calendar", "Downloads"), labels())
        ContinueWidget.watching(context, "Show", null, "Episode 7", 1)
        assertEquals(listOf("Show", "Search", "Calendar", "Downloads"), labels())
        PrefManager.setVal(PrefName.AppPassword, "1234")
        assertEquals("Continue watching", labels().first())

        assertEquals(
            CalendarActivity::class.java.name,
            AppShortcuts.page(context, AppShortcuts.intent(context, AppShortcuts.CALENDAR))!!.component!!.className,
        )
        assertNull(AppShortcuts.page(context, Intent()))
    }
}
