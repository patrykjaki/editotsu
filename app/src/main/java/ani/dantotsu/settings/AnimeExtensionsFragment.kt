package ani.dantotsu.settings

import ani.dantotsu.currContext
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import ani.dantotsu.settings.paging.withoutInstalled
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeExtensionsFragment : AvailableExtensionsFragment<AnimeExtension.Available>(MediaType.ANIME) {
    private val manager: AnimeExtensionManager = Injekt.get()

    private val appAccount by lazy { currContext()?.let(AddRepositoryBottomSheet::ownAccount).orEmpty() }

    override val meta = AvailableExtensionMeta<AnimeExtension.Available>(
        pkgName = { it.pkgName },
        name = { it.name },
        lang = { it.lang },
        repository = { it.repository },
        repoName = { it.repoName },
        isNsfw = { it.isNsfw },
        iconUrl = { it.iconUrl },
        isRecommended = { ExtensionRowText.isFromAccount(it.repository, appAccount) },
        displayVersion = { ExtensionRowText.version(it.libVersion, it.versionName) },
    )

    override val available
        get() = manager.availableExtensionsFlow
            .withoutInstalled(manager.installedExtensionsFlow) { new, old -> new.pkgName == old.pkgName }

    override val hasOffers get() = manager.availableExtensionsFlow.value.isNotEmpty()

    override fun install(ext: AnimeExtension.Available) = manager.installExtension(ext)
}
