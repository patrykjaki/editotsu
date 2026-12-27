package ani.dantotsu.settings

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.media.MediaType
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.parsers.novel.isSameNovelExtension
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import ani.dantotsu.settings.paging.withoutInstalled
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class NovelExtensionsFragment : AvailableExtensionsFragment<NovelExtension.Available>(MediaType.NOVEL) {
    private val manager: NovelExtensionManager = Injekt.get()

    override val meta = AvailableExtensionMeta<NovelExtension.Available>(
        pkgName = { it.pkgName },
        name = { it.name },
        lang = { it.lang },
        repository = { it.repository },
        repoName = { it.repoName },
        isNsfw = { false },
        iconUrl = { it.iconUrl },
        displayVersion = { it.versionName },
        // Plugins name their language ("English"), packages give its code.
        isLanguage = { ext, code ->
            ext.lang.equals(code, ignoreCase = true) ||
                LanguageMapper.getLanguageCode(ext.lang).equals(code, ignoreCase = true)
        },
    )

    override val available: Flow<List<NovelExtension.Available>>
        get() {
            val packages = manager.availableExtensionsFlow
                .map { all -> all.filterNot { it.pkgName.isBlank() || it.versionName.isBlank() } }
                .withoutInstalled(manager.installedExtensionsFlow) { new, old ->
                    isSameNovelExtension(new.pkgName, new.name, old.pkgName, old.name)
                }
            val plugins = manager.lnReaderManager.availablePluginsFlow
                .withoutInstalled(manager.lnReaderManager.installedPluginsFlow) { new, old -> new.id == old.id }
            return packages.combine(plugins) { apks, js ->
                apks + js.map { plugin ->
                    NovelExtension.Available(
                        name = plugin.name,
                        pkgName = PLUGIN_PREFIX + plugin.id,
                        versionName = plugin.version,
                        versionCode = 0L,
                        repository = "lnreader",
                        sources = emptyList(),
                        iconUrl = plugin.iconUrl,
                        lang = plugin.lang,
                    )
                }
            }
        }

    override val hasOffers
        get() = manager.availableExtensionsFlow.value.isNotEmpty() ||
            manager.lnReaderManager.availablePluginsFlow.value.isNotEmpty()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { manager.findAvailableExtensions() }
    }

    override fun notifyDataChanged() {
        manager.danNovelManager.refreshInstalledExtensions()
        super.notifyDataChanged()
    }

    override fun install(ext: NovelExtension.Available) = manager.installExtension(ext)

    override fun onInstalled() = manager.danNovelManager.refreshInstalledExtensions()

    override fun installOther(ext: NovelExtension.Available): Boolean {
        if (!ext.pkgName.startsWith(PLUGIN_PREFIX)) return false
        val id = ext.pkgName.removePrefix(PLUGIN_PREFIX)
        val plugin = manager.lnReaderManager.availablePluginsFlow.value.find { it.id == id }
        lifecycleScope.launch {
            val installed = plugin != null && manager.installLnReaderPlugin(plugin)
            installEnded(ext, installed)
            snackString(getString(if (installed) R.string.extension_installed else R.string.extension_install_failed))
        }
        return true
    }

    private companion object {
        const val PLUGIN_PREFIX = "lnreader-"
    }
}
