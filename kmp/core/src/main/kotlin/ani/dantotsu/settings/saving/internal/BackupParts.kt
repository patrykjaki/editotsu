package ani.dantotsu.settings.saving.internal

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import ani.dantotsu.extensions.Extensions
import java.io.File
import xyz.nulldev.ts.config.ApplicationRootDir

/** What a backup takes from places that are different on a computer. The Android app has its own version. */
object BackupParts {
    /** The app says here which logins the system keeps for it. They only go into a backup with a password. */
    var logins: () -> Map<String, String> = { emptyMap() }

    fun appPrefs(context: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    @Suppress("UNUSED_PARAMETER")
    fun settingsFolder(context: Context) = File(ApplicationRootDir, "settings")

    fun loginsKeptElsewhere(): Map<String, String> = logins()

    fun installedExtensions(): Map<String, String> =
        (Extensions.anime.value.map { it.pkgName to BackupSections.extensionEntry("anime", it.name, it.versionName) } +
            Extensions.manga.value.map { it.pkgName to BackupSections.extensionEntry("manga", it.name, it.versionName) }).toMap().toSortedMap()
}
