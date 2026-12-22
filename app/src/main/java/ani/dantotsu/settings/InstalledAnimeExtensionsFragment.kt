package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledAnimeExtensionsFragment : InstalledExtensionsFragment<AnimeExtension.Installed>(MediaType.ANIME) {
    private val manager: AnimeExtensionManager = Injekt.get()

    override val installed get() = manager.installedExtensionsFlow

    override val meta = InstalledExtensionMeta<AnimeExtension.Installed>(
        pkgName = { it.pkgName },
        name = { it.name },
        lang = { it.lang },
        repository = { it.repository },
        repoName = { it.repoName },
        isNsfw = { it.isNsfw },
        hasUpdate = { it.hasUpdate },
        icon = { it.icon },
        displayVersion = { ExtensionRowText.version(it.libVersion, it.versionName) },
    )

    override var order: List<String>
        get() = AnimeSources.pinnedAnimeSources
        set(value) {
            PrefManager.setVal(PrefName.AnimeSourcesOrder, value)
            AnimeSources.pinnedAnimeSources = value
            AnimeSources.performReorderAnimeSources()
        }

    override suspend fun findAvailable() = manager.findAvailableExtensions()

    override fun updateItem(ext: AnimeExtension.Installed) =
        ExtensionUpdateAll.Item(ext.pkgName, ext.name) { manager.updateExtension(ext) }

    override fun sourceSettings(ext: AnimeExtension.Installed) = ext.settings()

    override fun uninstall(ext: AnimeExtension.Installed) =
        ExtensionRowMenu.uninstall(requireContext(), ext.name, ext.pkgName) { manager.uninstallExtension(ext.pkgName) }
}
