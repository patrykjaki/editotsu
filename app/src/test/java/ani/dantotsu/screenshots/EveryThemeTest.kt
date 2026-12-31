package ani.dantotsu.screenshots

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewThemeMiniPlayerBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.messageAccent
import ani.dantotsu.others.COUNT_ALPHA
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager.Companion.Theme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import com.google.android.material.R as M3

/** Every colour theme, light, dark and black: its text is readable and no colour is left to the library. */
class EveryThemeTest : ScreenshotTest() {
    private enum class Look(val qualifier: String, val oled: Boolean) {
        LIGHT("+notnight", false), DARK("+night", false), BLACK("+night", true)
    }

    @After fun reset() {
        PrefManager.setVal(PrefName.Theme, Theme.OCEAN.theme)
        PrefManager.setVal(PrefName.UseOLED, false)
        RuntimeEnvironment.setQualifiers("+notnight")
    }

    private fun inEach(block: (String, ScreenHostActivity) -> Unit) {
        for (look in Look.entries) {
            RuntimeEnvironment.setQualifiers(look.qualifier)
            PrefManager.setVal(PrefName.UseOLED, look.oled)
            for (theme in Theme.entries) {
                PrefManager.setVal(PrefName.Theme, theme.theme)
                val controller = Robolectric.buildActivity(ScreenHostActivity::class.java).setup()
                block("${theme.name.lowercase()}_${look.name.lowercase()}", controller.get())
                controller.pause().stop().destroy()
            }
        }
    }

    @Test fun textIsReadable() {
        // text or icon colour, the colour under it, the contrast it needs (icons and large text 3, text 4.5)
        val pairs = listOf(
            Triple(M3.attr.colorOnSurface, M3.attr.colorSurface, 4.5),
            Triple(M3.attr.colorOnSurface, M3.attr.colorSurfaceContainerHighest, 4.5),
            Triple(M3.attr.colorOnSurfaceVariant, M3.attr.colorSurface, 4.5),
            Triple(M3.attr.colorOnSurfaceVariant, M3.attr.colorSurfaceContainerHigh, 4.5),
            Triple(androidx.appcompat.R.attr.colorPrimary, M3.attr.colorSurface, 4.5),
            Triple(androidx.appcompat.R.attr.colorPrimary, M3.attr.colorSurfaceContainerHigh, 3.0),
            Triple(M3.attr.colorOnPrimary, androidx.appcompat.R.attr.colorPrimary, 4.5),
            Triple(M3.attr.colorOnSecondaryContainer, M3.attr.colorSecondaryContainer, 4.5),
            Triple(M3.attr.colorOnTertiaryContainer, M3.attr.colorTertiaryContainer, 4.5),
            Triple(androidx.appcompat.R.attr.colorError, M3.attr.colorSurface, 4.5),
            Triple(M3.attr.colorOnPrimaryContainer, M3.attr.colorPrimaryContainer, 4.5),
            Triple(M3.attr.colorOnErrorContainer, M3.attr.colorErrorContainer, 4.5),
            Triple(M3.attr.colorOnSecondary, M3.attr.colorSecondary, 3.0),
            Triple(M3.attr.colorOnTertiary, M3.attr.colorTertiary, 3.0),
            Triple(M3.attr.colorOnSurfaceInverse, M3.attr.colorSurfaceInverse, 4.5),
            Triple(M3.attr.colorPrimaryInverse, M3.attr.colorSurfaceInverse, 4.5),
        )
        val bad = mutableListOf<String>()
        inEach { name, activity ->
            for ((front, back, needed) in pairs) {
                val a = ColorUtils.setAlphaComponent(activity.getThemeColor(front), 255)
                val b = ColorUtils.setAlphaComponent(activity.getThemeColor(back), 255)
                val contrast = ColorUtils.calculateContrast(a, b)
                if (contrast < needed) bad += "$name ${activity.resources.getResourceEntryName(front)} on " +
                    "${activity.resources.getResourceEntryName(back)}: %.2f, needs $needed".format(contrast)
            }
        }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    /** "Subs 12": the number is drawn lighter than its word and still has to be readable. */
    @Test fun countsAreReadable() {
        val pairs = listOf(
            M3.attr.colorOnSurface to M3.attr.colorSurface,
            M3.attr.colorOnSurfaceVariant to M3.attr.colorSurface,
            M3.attr.colorOnSurfaceVariant to M3.attr.colorSurfaceContainerHigh,
            M3.attr.colorOnSecondaryContainer to M3.attr.colorSecondaryContainer,
        )
        val bad = mutableListOf<String>()
        inEach { name, activity ->
            for ((front, back) in pairs) {
                val under = ColorUtils.setAlphaComponent(activity.getThemeColor(back), 255)
                val number = ColorUtils.setAlphaComponent(activity.getThemeColor(front), (255 * COUNT_ALPHA).toInt())
                val contrast = ColorUtils.calculateContrast(number, under)
                if (contrast < 4.5) bad += "$name ${activity.resources.getResourceEntryName(front)} on " +
                    "${activity.resources.getResourceEntryName(back)}: %.2f".format(contrast)
            }
        }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    /** "Go offline" in a message (snackString). */
    @Test fun messageButtonsAreReadable() {
        val bad = mutableListOf<String>()
        inEach { name, activity ->
            val contrast = ColorUtils.calculateContrast(
                activity.messageAccent(), activity.getThemeColor(M3.attr.colorSurfaceContainerHighest)
            )
            if (contrast < 4.5) bad += "$name: %.2f".format(contrast)
        }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }

    @Test fun outlineVariantIsNotTheLibraryDefault() {
        val lilac = setOf(0xFFCAC4D0.toInt(), 0xFF49454F.toInt())
        val bad = mutableListOf<String>()
        inEach { name, activity ->
            if (activity.getThemeColor(M3.attr.colorOutlineVariant) in lilac) bad += name
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** One board per theme with the parts that use the most colours. */
    @Test fun board() = inEach { name, activity ->
        val board = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(activity.getThemeColor(M3.attr.colorSurface))
        }
        for (layout in listOf(R.layout.item_episode_list, R.layout.item_comments)) {
            LayoutInflater.from(activity).inflate(layout, board, true)
        }
        for ((progress, wave) in listOf(400 to true, 650 to false)) {
            val mini = ViewThemeMiniPlayerBinding.inflate(LayoutInflater.from(activity), board, true)
            mini.root.visibility = View.VISIBLE
            mini.themeMiniTitle.text = "Song title"
            mini.themeMiniSubtitle.text = "OP 1 · Show title"
            mini.themeMiniProgress.progress = progress
            if (!wave) mini.themeMiniProgress.waveAmplitude = 0
        }
        activity.setContentView(board)
        shot(board, "every_theme/$name")
    }

    /** Every sheet and dialog layout inflates; the pictures are for looking over the rarely opened ones. */
    @Test fun sheetsAndDialogs() {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val prefixes = listOf("bottom_sheet_", "sheet_", "dialog_", "item_tracking_question")
        val layouts = R.layout::class.java.fields.filter { f -> prefixes.any(f.name::startsWith) }
        assertTrue(layouts.size > 30)
        for (field in layouts) {
            val frame = FrameLayout(activity).apply {
                setBackgroundColor(activity.getThemeColor(M3.attr.colorSurfaceContainerLow))
            }
            val view = LayoutInflater.from(activity).inflate(field.getInt(null), frame, false)
            frame.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            view.visibility = View.VISIBLE
            activity.setContentView(frame)
            shot(frame, "sheets/${field.name}")
        }
    }
}
