package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledMangaExtensionsFragment : InstalledExtensionsFragment<MangaExtension.Installed>(MediaType.MANGA) {
    private val manager: MangaExtensionManager = Injekt.get()

    override val installed get() = manager.installedExtensionsFlow

    override val meta = InstalledExtensionMeta<MangaExtension.Installed>(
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
        get() = MangaSources.pinnedMangaSources
        set(value) {
            PrefManager.setVal(PrefName.MangaSourcesOrder, value)
            MangaSources.pinnedMangaSources = value
            MangaSources.performReorderMangaSources()
        }

    override suspend fun findAvailable() = manager.findAvailableExtensions()

    override fun updateItem(ext: MangaExtension.Installed) =
        ExtensionUpdateAll.Item(ext.pkgName, ext.name) { manager.updateExtension(ext) }

    override fun sourceSettings(ext: MangaExtension.Installed) = ext.settings()

    override fun uninstall(ext: MangaExtension.Installed) =
        ExtensionRowMenu.uninstall(requireContext(), ext.name, ext.pkgName) { manager.uninstallExtension(ext.pkgName) }
}
