package ani.dantotsu.settings

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.paging.CombinedLoadStates
import ani.dantotsu.scrollUnderNavBar
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.paging.AvailableExtensionAdapter
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import ani.dantotsu.settings.paging.AvailableExtensionsViewModel
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveStringSet
import eu.kanade.tachiyomi.extension.InstallStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import rx.Observable
import rx.android.schedulers.AndroidSchedulers

/** The extensions of one type that can be installed. */
abstract class AvailableExtensionsFragment<T : Any>(private val type: MediaType) : Fragment(), SearchQueryHandler {

    protected abstract val meta: AvailableExtensionMeta<T>

    /** What the repositories offer, without what is installed already. */
    protected abstract val available: Flow<List<T>>

    /** True if the repositories offer anything at all, installed or not. */
    protected abstract val hasOffers: Boolean
    protected abstract fun install(ext: T): Observable<InstallStep>
    protected open fun onInstalled() {}

    /** True if [ext] was installed another way than as an app package. */
    protected open fun installOther(ext: T): Boolean = false

    private var bindingOrNull: FragmentExtensionsBinding? = null
    private var searchQuery = ""

    private val viewModel: AvailableExtensionsViewModel<T> by viewModels { modelFactory() }
    private val adapter by lazy { AvailableExtensionAdapter(meta, ::onInstallClick) }

    private fun modelFactory(): ViewModelProvider.Factory {
        // Kept by the view model, so they must not hold on to this fragment.
        val available = available
        val meta = meta
        return viewModelFactory { initializer { AvailableExtensionsViewModel(available, meta) } }
    }

    private val loadStateListener: (CombinedLoadStates) -> Unit = { states ->
        bindingOrNull?.let {
            ExtensionEmptyState.onLoadStates(it.toEmptyViews(), states, adapter.itemCount, type, searchQuery,
                allInstalled = hasOffers && viewModel.notInstalled == 0)
            (activity as? ExtensionsActivity)?.showLanguageChip()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        bindingOrNull = binding
        val list = binding.allExtensionsRecyclerView
        list.scrollUnderNavBar()
        list.isNestedScrollingEnabled = false
        list.adapter = adapter
        list.layoutManager = SafeLinearLayoutManager(context).apply { isItemPrefetchEnabled = true }
        list.addItemDecoration(ExtensionCardDecoration())

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.pagerFlow.collectLatest { adapter.submitData(it) }
        }
        viewModel.invalidatePager()
        ExtensionRefresh.loadIfMissing(type)
        ExtensionRefresh.bind(binding.extensionsSwipeRefresh, viewLifecycleOwner, type)
        adapter.addLoadStateListener(loadStateListener)
        // A repository that offers nothing leaves the list as it was, so the empty page is drawn again here.
        PrefManager.getLiveVal(AddRepositoryBottomSheet.prefFor(type), emptySet<String>()).asLiveStringSet()
            .observe(viewLifecycleOwner) { viewModel.invalidatePager() }
        return binding.root
    }

    override fun updateContentBasedOnQuery(query: String?) {
        searchQuery = query?.trim().orEmpty()
        viewModel.setSearchQuery(searchQuery)
    }

    override fun notifyDataChanged() = viewModel.invalidatePager()

    /** Stops the row's spinner; [installed] also takes the row off the list. */
    protected fun installEnded(ext: T, installed: Boolean) {
        adapter.clearInstalling(meta.pkgName(ext), meta.repository(ext))
        if (!installed) return
        onInstalled()
        viewModel.invalidatePager()
    }

    private fun onInstallClick(ext: T) {
        val app = context?.applicationContext ?: return
        if (!isAdded || installOther(ext)) return
        val steps = InstallerSteps(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager, app)
        install(ext)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { step -> steps.onInstallStep(step) {} },
                { error ->
                    installEnded(ext, installed = false)
                    steps.onError(error) {}
                },
                { steps.onComplete { installed -> installEnded(ext, installed) } },
            )
    }

    override fun onDestroyView() {
        adapter.removeLoadStateListener(loadStateListener)
        super.onDestroyView()
        bindingOrNull = null
    }
}
