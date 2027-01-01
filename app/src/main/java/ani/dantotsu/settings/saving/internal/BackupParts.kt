package ani.dantotsu.settings.saving.internal

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import ani.dantotsu.cloudstream.CloudstreamInstalledPlugin
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import java.io.File
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What a backup takes from places that only a phone has; the desktop app has its own version. */
object BackupParts {
    fun appPrefs(context: Context): SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context)

    fun settingsFolder(context: Context) = File(context.filesDir.parent, "shared_prefs")

    /** Logins that don't lie with the settings. */
    fun loginsKeptElsewhere(): Map<String, String> = emptyMap()

    fun installedExtensions(): Map<String, String> {
        val result = sortedMapOf<String, String>()
        runCatching {
            Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.value.forEach {
                result[it.pkgName] = BackupSections.extensionEntry("anime", it.name, it.versionName)
            }
        }
        runCatching {
            Injekt.get<MangaExtensionManager>().installedExtensionsFlow.value.forEach {
                result[it.pkgName] = BackupSections.extensionEntry("manga", it.name, it.versionName)
            }
        }
        runCatching {
            Injekt.get<NovelExtensionManager>().installedExtensionsFlow.value.forEach {
                result[it.pkgName] = BackupSections.extensionEntry("novel", it.name, it.versionName)
            }
        }
        // Novel plugins are files of the app, not packages; their id takes the package's place.
        runCatching {
            Injekt.get<NovelExtensionManager>().lnReaderManager.installedPluginsFlow.value.forEach {
                result[it.id] = BackupSections.extensionEntry("novel", it.name, it.version)
            }
        }
        CloudstreamInstalledPlugin.parseList(PrefManager.getVal(PrefName.CloudstreamInstalledPlugins)).forEach {
            result[it.key] = BackupSections.extensionEntry("cloudstream", it.name, it.version.toString())
        }
        return result
    }
}
