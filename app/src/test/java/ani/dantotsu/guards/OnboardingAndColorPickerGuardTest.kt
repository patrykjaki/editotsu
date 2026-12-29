package ani.dantotsu.guards

import ani.dantotsu.R
import ani.dantotsu.home.onboardingStyleSection
import ani.dantotsu.home.ONBOARDING_STYLE_ROWS
import ani.dantotsu.settings.AppearanceScreen
import ani.dantotsu.settings.data.DataScreen
import ani.dantotsu.settings.rows.ColorPickerSheet
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Shift-left guardrails proving onboarding reuses real Settings rows verbatim
 * and validating M3E ColorPickerSheet hex parsing/formatting.
 */
class OnboardingAndColorPickerGuardTest {

    @Test
    fun onboardingThemeSectionStartsTheThemeSettings() {
        val onboardingIds = AppearanceScreen.onboardingThemeSection().rows.map { it.id }
        val settingsIds = AppearanceScreen.sections().first { it.title == R.string.theme }.rows.map { it.id }
        assertEquals(onboardingIds, settingsIds.take(onboardingIds.size))
    }

    @Test
    fun onboardingStorageSectionUsesRealDataScreenRows() {
        val onboardingIds = DataScreen.onboardingStorageBackupSection { }.rows.map { it.id }
        val expected = listOf("DownloadsDir", PrefName.AutoBackupInterval.name, "AutoBackupMaxCopies")
        assertEquals(expected, onboardingIds)

        val allDataIds = DataScreen.sections().flatMap { it.rows }.map { it.id }.toSet()
        expected.forEach { id ->
            assertEquals("Row '$id' must exist in DataScreen", true, id in allDataIds)
        }
    }

    @Test
    fun onboardingStyleRowsAreTheSettingsRows() {
        // fails when a row is renamed or removed in Settings
        assertEquals(ONBOARDING_STYLE_ROWS, onboardingStyleSection().rows.map { it.id })
    }

    @Test
    fun colorPickerHexParsingAndFormatting() {
        assertEquals(0xFF009688.toInt(), ColorPickerSheet.parseHex("#009688", allowAlpha = false))
        assertEquals(0xFF009688.toInt(), ColorPickerSheet.parseHex("  009688 ", allowAlpha = false))
        assertEquals(0xFF009688.toInt(), ColorPickerSheet.parseHex("80009688", allowAlpha = false))
        assertEquals(0x80009688.toInt(), ColorPickerSheet.parseHex("#80009688", allowAlpha = true))
        assertNull(ColorPickerSheet.parseHex("#ZZZZZZ", allowAlpha = true))
        assertNull(ColorPickerSheet.parseHex("#1234", allowAlpha = false))

        assertEquals("#009688", ColorPickerSheet.formatHex(0x80009688.toInt(), allowAlpha = false))
        assertEquals("#80009688", ColorPickerSheet.formatHex(0x80009688.toInt(), allowAlpha = true))
    }

    /** The subtitle background starts see-through, so a tapped colour used to stay invisible. */
    @Test
    fun tappedColorIsNeverInvisible() {
        assertEquals(0xFFE53935.toInt(), ColorPickerSheet.withOpacityOf(0x00000000, 0xFFE53935.toInt()))
        assertEquals(0x80E53935.toInt(), ColorPickerSheet.withOpacityOf(0x80FFFFFF.toInt(), 0xFFE53935.toInt()))
    }

    @Test
    fun subtitleColorsOfferWhiteAndBlack() {
        val colors = ColorPickerSheet.palette(forTheme = false)
        assertEquals(ColorPickerSheet.palette(forTheme = true).size, colors.size)
        assertEquals(listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), colors.takeLast(2))
    }
}
