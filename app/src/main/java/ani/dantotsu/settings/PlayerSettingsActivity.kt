package ani.dantotsu.settings

import ani.dantotsu.settings.rows.ColorPickerSheet
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.screens.PlayerScreen

/**
 * Settings > Player ([PlayerScreen]). The player opens it for a result and re-reads the
 * subtitle and playback prefs when it closes.
 */
class PlayerSettingsActivity : SettingsScreenActivity() {
    override val screen get() = PlayerScreen
}

/** Opens the shared M3E color picker sheet for an Int color pref. */
internal fun SettingsHost.pickColor(key: PrefName, title: Int) {
    ColorPickerSheet.show(
        context = activity,
        title = activity.getString(title),
        initialColor = PrefManager.getVal(key),
        allowAlpha = true,
    ) { color ->
        PrefManager.setVal(key, color)
        refresh()
    }
}
