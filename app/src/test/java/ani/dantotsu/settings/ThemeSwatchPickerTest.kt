package ani.dantotsu.settings

import ani.dantotsu.themes.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSwatchPickerTest {

    @Test
    fun `dynamic options lead the carousel on Android 12+ and are omitted below`() {
        val modern = ThemeSwatchPicker.orderedOptions(supportsDynamic = true)
        assertEquals(ThemeSwatchPicker.Option.MaterialYou, modern[0])
        assertEquals(ThemeSwatchPicker.Option.Custom, modern[1])
        assertEquals(ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.OCEAN), modern[2])
        assertEquals(2 + ThemeManager.Companion.Theme.entries.size, modern.size)

        val legacy = ThemeSwatchPicker.orderedOptions(supportsDynamic = false)
        assertEquals(ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.OCEAN), legacy[0])
        assertEquals(ThemeManager.Companion.Theme.entries.size, legacy.size)
    }

    @Test
    fun `active option resolves mutually exclusively`() {
        assertEquals(
            ThemeSwatchPicker.Option.MaterialYou,
            ThemeSwatchPicker.activeOption(true, useMaterialYou = true, useCustomTheme = false, "OCEAN"),
        )
        assertEquals(
            ThemeSwatchPicker.Option.Custom,
            ThemeSwatchPicker.activeOption(true, useMaterialYou = false, useCustomTheme = true, "OCEAN"),
        )
        // Custom wins over Material You if both somehow got set, matching ThemeManager precedence.
        assertEquals(
            ThemeSwatchPicker.Option.Custom,
            ThemeSwatchPicker.activeOption(true, useMaterialYou = true, useCustomTheme = true, "OCEAN"),
        )
        assertEquals(
            ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.PURPLE),
            ThemeSwatchPicker.activeOption(true, useMaterialYou = false, useCustomTheme = false, "PURPLE"),
        )
        assertEquals(
            ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.SAIKOU),
            ThemeSwatchPicker.activeOption(false, useMaterialYou = true, useCustomTheme = true, "SAIKOU"),
        )
    }

    @Test
    fun `picking any option clears conflicting dynamic flags`() {
        val preset = ThemeSwatchPicker.selectionPrefs(
            ThemeSwatchPicker.Option.Preset(ThemeManager.Companion.Theme.PURPLE)
        )
        assertFalse(preset.useMaterialYou)
        assertFalse(preset.useCustomTheme)
        assertEquals("PURPLE", preset.presetName)

        val materialYou = ThemeSwatchPicker.selectionPrefs(ThemeSwatchPicker.Option.MaterialYou)
        assertTrue(materialYou.useMaterialYou)
        assertFalse(materialYou.useCustomTheme)
        assertNull(materialYou.presetName)

        val custom = ThemeSwatchPicker.selectionPrefs(ThemeSwatchPicker.Option.Custom)
        assertFalse(custom.useMaterialYou)
        assertTrue(custom.useCustomTheme)
        assertNull(custom.presetName)
    }
}
