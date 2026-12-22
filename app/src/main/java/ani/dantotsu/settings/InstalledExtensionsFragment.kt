package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.scrollUnderNavBar
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The installed extensions of one type: reorder, update, settings, uninstall. */
abstract class InstalledExtensionsFragment<T : Any>(private val type: MediaType) : Fragment(), SearchQueryHandler {

    protected abstract val meta: InstalledExtensionMeta<T>
    protected abstract val installed: Flow<List<T>>
    protected abstract suspend fun findAvailable()
    protected abstract fun updateItem(ext: T): ExtensionUpdateAll.Item
    protected abstract fun sourceSettings(ext: T): List<SourceSettings>
    protected abstract fun uninstall(ext: T)

    /** Names of the sources in the order the user gave them. */
    protected abstract var order: List<String>

    /** Shown when an extension has nothing to set up. */
    protected open fun onNoSettings(ext: T) {
        Toast.makeText(requireContext(), getString(R.string.extensions_not_configurable), Toast.LENGTH_SHORT).show()
    }

    private var bindingOrNull: FragmentExtensionsBinding? = null
    private var searchQuery = ""
    private var latest: List<T> = emptyList()

    private val listAdapter by lazy {
        InstalledExtensionListAdapter(
            meta = meta,
            onSettingsClicked = ::openSettings,
            onUninstallClicked = { if (isAdded) uninstall(it) },
            onUpdateClicked = ::update,
            onPersistOrder = { order = it },
            skipIcons = PrefManager.getVal(PrefName.SkipExtensionIcons),
        )
    }

    private fun update(ext: T) {
        val app = context?.applicationContext ?: return
        val pkg = meta.pkgName(ext)
        ExtensionUpdateAll.runOne(
            context = app,
            pkg = pkg,
            refresh = {
                findAvailable()
                latest = installed.first()
            },
            resolve = {
                val fresh = latest.firstOrNull { meta.pkgName(it) == pkg } ?: ext
                if (meta.hasUpdate(fresh)) updateItem(fresh) else null
            },
            onNoUpdate = { snackString(app.getString(R.string.extension_update_no_update)) },
        )
    }

    private fun openSettings(ext: T) {
        val name = meta.name(ext)
        val sources = sourceSettings(ext)
        if (sources.isEmpty()) return onNoSettings(ext)
        openSourceSettings(
            sources,
            prompt = getString(R.string.extension_settings_pick_source, name),
            onShown = { (activity as? ExtensionsActivity)?.showSourcePreferences(it, name) },
        )
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        bindingOrNull = binding
        val list = binding.allExtensionsRecyclerView
        list.scrollUnderNavBar()
        list.layoutManager = SafeLinearLayoutManager(requireContext())
        list.addItemDecoration(ExtensionCardDecoration())
        list.adapter = listAdapter
        ExtensionReorder.attach(
            InstalledExtensionListAdapter.createReorderCallback(listAdapter), list, binding.extensionsSwipeRefresh,
        )

        viewLifecycleOwner.lifecycleScope.launch {
            installed.collect { extensions ->
                latest = extensions
                showLatest()
                (activity as? ExtensionsActivity)?.showInstalled(
                    type,
                    extensions.size,
                    ExtensionUpdateAll.pending(extensions, meta.hasUpdate),
                    refresh = ::findAvailable,
                    toItem = ::updateItem,
                )
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            ExtensionUpdateAll.activePackages.collect { listAdapter.setUpdatingPackages(it) }
        }
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, type)
        listAdapter.onListChanged = { count ->
            bindingOrNull?.let { ExtensionEmptyState.onInstalledList(it.toEmptyViews(), count, type, searchQuery) }
        }
        // The installed list can load before this hook is set; show its state now too.
        listAdapter.onListChanged?.invoke(listAdapter.currentList.size)
        return binding.root
    }

    private fun showLatest() =
        listAdapter.filter(searchQuery, InstalledExtensionListAdapter.sortByPinned(latest, order, meta.name))

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        showLatest()
    }

    override fun notifyDataChanged() {}

    override fun onDestroyView() {
        listAdapter.onListChanged = null
        super.onDestroyView()
        bindingOrNull = null
    }
}
