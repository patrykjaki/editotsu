package ani.dantotsu.settings.screens

import ani.dantotsu.settings.rows.SettingsScreen

/** The lists of settings that are there on a computer; the search goes through them. */
object SettingsScreens {
    var all: List<SettingsScreen> = listOf(PlayerScreen, ReaderScreen)
}
