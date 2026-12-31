package ani.dantotsu.settings.saving.internal

import android.content.SharedPreferences

/** Backups also hold the settings of installed extensions, which this app doesn't keep yet. Until then there are none here. */
@Suppress("UNUSED_PARAMETER")
object PreferencePackager {
    fun pack(map: Map<Location, SharedPreferences>, includeExtensionSettings: Boolean): String =
        throw UnsupportedOperationException("Backups aren't there on a computer yet")

    fun restoredContents(location: Location, current: Map<String, *>, restored: Map<String, *>): Map<String, Any?> =
        throw UnsupportedOperationException("Backups aren't there on a computer yet")
}
