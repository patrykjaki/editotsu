package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import ani.dantotsu.settings.paging.withoutInstalled
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaExtensionsFragment : AvailableExtensionsFragment<MangaExtension.Available>(MediaType.MANGA) {
    private val manager: MangaExtensionManager = Injekt.get()

    override val meta = AvailableExtensionMeta<MangaExtension.Available>(
        pkgName = { it.pkgName },
        name = { it.name },
        lang = { it.lang },
        repository = { it.repository },
        repoName = { it.repoName },
        isNsfw = { it.isNsfw },
        iconUrl = { it.iconUrl },
        displayVersion = { ExtensionRowText.version(it.libVersion, it.versionName) },
    )

    override val available
        get() = manager.availableExtensionsFlow
            .withoutInstalled(manager.installedExtensionsFlow) { new, old -> new.pkgName == old.pkgName }

    override val hasOffers get() = manager.availableExtensionsFlow.value.isNotEmpty()

    override fun install(ext: MangaExtension.Available) = manager.installExtension(ext)
}
