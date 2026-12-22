package ani.dantotsu.settings

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.extension.InstallStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import rx.Observable
import rx.schedulers.Schedulers
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class InstalledNovelExtensionsFragment : InstalledExtensionsFragment<NovelExtension>(MediaType.NOVEL) {
    private val manager: NovelExtensionManager = Injekt.get()

    override val installed get() = manager.allInstalledExtensionsFlow

    override val meta = InstalledExtensionMeta<NovelExtension>(
        pkgName = { it.pkgName },
        name = { it.name },
        lang = { (it as? NovelExtension.JsPlugin)?.plugin?.lang ?: (it as? NovelExtension.Installed)?.lang ?: "all" },
        repository = { (it as? NovelExtension.Installed)?.repository },
        repoName = { (it as? NovelExtension.Installed)?.repoName },
        isNsfw = { false },
        hasUpdate = ExtensionUpdateAll::novelHasUpdate,
        icon = { (it as? NovelExtension.Installed)?.icon },
        iconUrl = { (it as? NovelExtension.JsPlugin)?.iconUrl },
        displayVersion = { it.versionName },
    )

    override var order: List<String>
        get() = NovelSources.pinnedNovelSources
        set(value) {
            PrefManager.setVal(PrefName.NovelSourcesOrder, value)
            NovelSources.pinnedNovelSources = value
            NovelSources.performReorderNovelSources()
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { findAvailable() }
    }

    override suspend fun findAvailable() = manager.findAvailableExtensions()

    override fun updateItem(ext: NovelExtension): ExtensionUpdateAll.Item {
        val failed = (context ?: ani.dantotsu.currContext())
            ?.getString(R.string.extension_update_unknown_error)
            ?: "Update failed"
        return ExtensionUpdateAll.Item(ext.pkgName, ext.name) {
            when (ext) {
                is NovelExtension.Installed -> manager.updateExtension(ext)
                is NovelExtension.JsPlugin -> Observable.fromCallable {
                    runBlocking { manager.updateLnReaderPlugin(ext.pkgName) }
                }.subscribeOn(Schedulers.io()).flatMap { ok ->
                    if (ok) Observable.just(InstallStep.Installed)
                    else Observable.error<InstallStep>(IllegalStateException(failed))
                }
                else -> Observable.empty()
            }
        }
    }

    override fun sourceSettings(ext: NovelExtension) = ext.settings()

    override fun onNoSettings(ext: NovelExtension) = showExtensionInfo(ext)

    override fun uninstall(ext: NovelExtension) {
        val plugin = ext is NovelExtension.JsPlugin
        ExtensionRowMenu.uninstall(requireContext(), ext.name, ext.pkgName, privateOnly = plugin) {
            if (plugin) manager.uninstallLnReaderPlugin(ext.pkgName) else manager.uninstallExtension(ext.pkgName)
        }
    }
}
