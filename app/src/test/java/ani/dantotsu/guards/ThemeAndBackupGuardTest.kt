package ani.dantotsu.guards

import ani.dantotsu.settings.ThemeSwatchPicker
import ani.dantotsu.settings.data.plaintextBackupAllowlist
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.BackupSections
import ani.dantotsu.settings.saving.internal.Location
import ani.dantotsu.themes.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shift-left guardrails ensuring theme presets stay in parity with ThemeSwatchPicker
 * and secrets/tokens never leak into plaintext backups.
 */
class ThemeAndBackupGuardTest {

    @Test
    fun defaultThemeIsOcean() {
        assertEquals("OCEAN", PrefName.Theme.data.default)
    }

    @Test
    fun everyThemeEntryHasDistinctLightAndOledStylesAndSwatch() {
        val lightIds = mutableSetOf<Int>()
        val oledIds = mutableSetOf<Int>()
        ThemeManager.Companion.Theme.entries.forEach { entry ->
            val light = ThemeManager.styleResFor(entry.theme, useOLED = false)
            val oled = ThemeManager.styleResFor(entry.theme, useOLED = true)
            assertTrue("Duplicate light style for $entry", lightIds.add(light))
            assertTrue("Duplicate OLED style for $entry", oledIds.add(oled))
        }

        val swatchPresets = ThemeSwatchPicker.orderedOptions(supportsDynamic = true)
            .filterIsInstance<ThemeSwatchPicker.Option.Preset>()
            .map { it.theme }
        assertEquals(ThemeManager.Companion.Theme.entries.size, swatchPresets.size)
        assertEquals(ThemeManager.Companion.Theme.entries.toSet(), swatchPresets.toSet())
    }

    @Test
    fun protectedAndSecretPrefsNeverEnterPlaintextBackup() {
        val allowlist = plaintextBackupAllowlist()
        assertFalse("Location.Protected must never be in plaintext backup allowlist", Location.Protected in allowlist)
        assertFalse("Location.ExtensionSettings must never be in plaintext backup allowlist", Location.ExtensionSettings in allowlist)

        listOf("CommentAuthResponse", "CommentTokenExpiry").forEach { key ->
            assertFalse("$key must be rejected by keepHistoryKey", BackupSections.keepHistoryKey(key))
        }

        val secretPattern = Regex("(?i)(token|password|secret)")
        PrefName.entries
            .filter { secretPattern.containsMatchIn(it.name) }
            .forEach { pref ->
                val loc = pref.data.prefLocation
                assertTrue(
                    "Secret-like pref ${pref.name} is in $loc instead of Protected/Irrelevant",
                    loc == Location.Protected || loc == Location.Irrelevant,
                )
            }
    }
}
