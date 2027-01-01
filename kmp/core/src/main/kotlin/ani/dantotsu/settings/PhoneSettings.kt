package ani.dantotsu.settings

import android.app.Activity
import android.view.ViewGroup
import ani.dantotsu.media.anime.player.PlayerLook
import ani.dantotsu.media.anime.player.PlayerSwipes
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.saving.PrefName

// Named by the lists of settings; here the settings page shows them in its own way.

class PlayerSettingsActivity : Activity()

class ReaderSettingsActivity : Activity()

object ThemeSwatchPicker {
    @Suppress("UNUSED_PARAMETER")
    fun bindColorDot(container: ViewGroup, color: Int) = Unit
}

/** The settings page shows colours with their own field. */
@Suppress("UNUSED_PARAMETER", "UnusedReceiverParameter")
fun SettingsHost.pickColor(key: PrefName, title: Int) = Unit
