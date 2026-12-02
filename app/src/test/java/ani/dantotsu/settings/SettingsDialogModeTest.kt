package ani.dantotsu.settings

import ani.dantotsu.settings.SettingsDialogFragment.Companion.Mode
import ani.dantotsu.settings.SettingsDialogFragment.Companion.ModeState
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDialogModeTest {

    @Test
    fun `turning offline on clears rescue and incognito`() {
        val allOnline = ModeState(incognito = true, rescue = true, offline = false)
        assertEquals(
            ModeState(incognito = false, rescue = false, offline = true),
            SettingsDialogFragment.nextModeState(allOnline, Mode.OFFLINE),
        )
    }

    @Test
    fun `turning rescue or incognito on clears offline`() {
        val offline = ModeState(incognito = false, rescue = false, offline = true)
        assertEquals(
            ModeState(incognito = false, rescue = true, offline = false),
            SettingsDialogFragment.nextModeState(offline, Mode.RESCUE),
        )
        assertEquals(
            ModeState(incognito = true, rescue = false, offline = false),
            SettingsDialogFragment.nextModeState(offline, Mode.INCOGNITO),
        )
    }

    @Test
    fun `incognito and rescue can coexist without offline`() {
        val rescue = ModeState(incognito = false, rescue = true, offline = false)
        assertEquals(
            ModeState(incognito = true, rescue = true, offline = false),
            SettingsDialogFragment.nextModeState(rescue, Mode.INCOGNITO),
        )
    }

    @Test
    fun `toggling any active mode off leaves others untouched`() {
        assertEquals(
            ModeState(incognito = false, rescue = false, offline = false),
            SettingsDialogFragment.nextModeState(ModeState(false, false, true), Mode.OFFLINE),
        )
        assertEquals(
            ModeState(incognito = true, rescue = false, offline = false),
            SettingsDialogFragment.nextModeState(ModeState(true, true, false), Mode.RESCUE),
        )
    }
}
