package ani.dantotsu.media

import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CoverShapeTest {
    private fun corner(theme: Int, overlay: Int?, attr: Int = R.attr.coverCorner): Float {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), theme)
        overlay?.let { context.theme.applyStyle(it, true) }
        val value = TypedValue()
        check(context.theme.resolveAttribute(attr, value, true))
        val metrics = context.resources.displayMetrics
        return value.getDimension(metrics) / metrics.density
    }

    private val themes = listOf("BLUE", "GREEN", "PURPLE", "PINK", "ORIAX", "SAIKOU", "RED", "LAVENDER", "OCEAN", "MONOCHROME (BETA)")

    @Test
    fun `soft is the default and what the themes have`() {
        assertEquals(CoverShape.SOFT.ordinal, PrefName.CoverShape.data.default)
        themes.forEach { assertEquals(it, CoverShape.SOFT.cornerDp, corner(ThemeManager.styleResFor(it, useOLED = false), null)) }
    }

    @Test
    @Config(qualifiers = "night") // the OLED themes exist only there
    fun `soft is what the dark and OLED themes have`() {
        listOf(false, true).forEach { oled ->
            themes.forEach { assertEquals("$it, OLED $oled", CoverShape.SOFT.cornerDp, corner(ThemeManager.styleResFor(it, oled), null)) }
        }
    }

    @Test
    fun `the preview has the corners the screens get`() {
        CoverShape.entries.forEach { assertEquals(it.name, it.cornerDp, corner(R.style.Theme_Dantotsu, it.overlay)) }
    }

    @Test
    fun `the count badge drawn on a round cover keeps clear of the corner`() {
        fun start(shape: CoverShape): Float {
            val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_Dantotsu)
            context.theme.applyStyle(shape.overlay, true)
            val badge = TextView(context).also { styleCoverCount(it, floating = false) }
            return badge.paddingStart / context.resources.displayMetrics.density
        }
        assertEquals(8f, start(CoverShape.SOFT))
        assertEquals(14f, start(CoverShape.ROUND))
    }

    @Test
    fun `round corners keep the badge text away from the edge`() {
        listOf(R.attr.coverCountInset, R.attr.coverScoreInset).forEach { attr ->
            fun inset(shape: CoverShape?) = corner(R.style.Theme_Dantotsu, shape?.overlay, attr)
            assertEquals(inset(null), inset(CoverShape.SOFT))
            assertEquals(inset(CoverShape.SOFT), inset(CoverShape.SQUARE))
            assertTrue(inset(CoverShape.ROUND) >= CoverShape.ROUND.cornerDp / 2)
        }
    }
}
