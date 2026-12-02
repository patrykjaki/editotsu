package ani.dantotsu.themes

import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSwitchTest {

    @Test
    fun `pref dark mode maps to expected AppCompat night mode`() {
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ThemeSwitch.nightModeForPref(0))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ThemeSwitch.nightModeForPref(1))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ThemeSwitch.nightModeForPref(2))
    }

    @Test
    fun `AppCompat recreates only when night mode actually flips`() {
        assertTrue(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_NO,
                currentIsNight = true,
                systemIsNight = true,
            )
        )
        assertTrue(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_NO,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                currentIsNight = false,
                systemIsNight = false,
            )
        )
        assertTrue(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_NO,
                currentIsNight = true,
                systemIsNight = true,
            )
        )
        assertTrue(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                currentIsNight = true,
                systemIsNight = false,
            )
        )
    }

    @Test
    fun `AppCompat does not recreate when effective dark state is unchanged`() {
        // System is already dark -> tapping Dark does not flip uiMode
        assertFalse(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                currentIsNight = true,
                systemIsNight = true,
            )
        )
        // Same default mode (e.g. OLED, Theme, Material You, Device font)
        assertFalse(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = true,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                currentIsNight = true,
                systemIsNight = true,
            )
        )
        // Non-AppCompat activity
        assertFalse(
            ThemeSwitch.appCompatWillRecreate(
                isAppCompat = false,
                oldDefaultNightMode = AppCompatDelegate.MODE_NIGHT_YES,
                newDefaultNightMode = AppCompatDelegate.MODE_NIGHT_NO,
                currentIsNight = true,
                systemIsNight = true,
            )
        )
    }
}
