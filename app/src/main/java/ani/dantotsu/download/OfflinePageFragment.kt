package ani.dantotsu.download

import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.GridView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.updatePadding
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.databinding.FragmentOfflinePageBinding
import ani.dantotsu.initActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.bindLayoutToggle
import ani.dantotsu.others.fadeInContent
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.DownloadQueueActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A page of titles that are on the device: search, grid or list, pull to refresh, empty state.
 * Anime downloads, manga downloads and local files differ only in where their titles come from.
 */
abstract class OfflinePageFragment : Fragment(), TabScrollable {

    protected var bindingOrNull: FragmentOfflinePageBinding? = null
        private set
    protected val binding get() = bindingOrNull!!
    protected var items: List<OfflineItem> = listOf()
        private set
    protected var query: String = ""
        private set
    protected val shownCount get() = if (::adapter.isInitialized) adapter.count else 0
    private lateinit var gridView: GridView
    private lateinit var adapter: OfflineItemAdapter

    /** Fills in what only this page has, before its titles are shown. */
    protected abstract fun onPageCreated()

    /** Called each time the page comes back on screen. */
    protected abstract fun load()

    /** Called by pull to refresh. */
    protected open fun reload() = load()

    protected abstract fun onItemClick(item: OfflineItem)

    /** Null when a long press does nothing. */
    protected open val onItemLongClick: ((OfflineItem) -> Unit)? = null

    /** Heading and empty state for what is in the grid now. */
    protected abstract fun updateState()

    override fun scrollToTop() {
        if (::gridView.isInitialized && gridView.canScrollVertically(-1)) {
            gridView.smoothScrollToPositionFromTop(0, 0)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        bindingOrNull = FragmentOfflinePageBinding.inflate(inflater, container, false)
        fitSystemBars()

        binding.offlineSearchClear.setOnClickListener { binding.animeSearchBarText.setText("") }
        binding.animeSearchBarText.doOnTextChanged { text, _, _, _ ->
            query = text?.toString().orEmpty()
            binding.offlineSearchClear.isVisible = query.isNotEmpty()
            if (::adapter.isInitialized) {
                adapter.search(query)
                updateState()
            }
        }
        binding.offlineDownloadsQueue.setSafeOnClickListener {
            startActivity(Intent(requireContext(), DownloadQueueActivity::class.java))
        }
        onPageCreated()

        val grid = PrefManager.getVal<Int>(PrefName.OfflineView) == 1
        binding.offlineViewToggle.root.bindLayoutToggle(grid = grid) { picked ->
            PrefManager.setVal(PrefName.OfflineView, if (picked) 1 else 0)
            gridView.isVisible = false
            showGrid(picked)
            gridView.fadeInContent()
        }
        binding.localRefresh.setOnChildScrollUpCallback { _, _ -> gridView.canScrollVertically(-1) }
        binding.localRefresh.setOnRefreshListener {
            reload()
            binding.localRefresh.isRefreshing = false
        }
        showGrid(grid)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.mangaPageScrollTop.setOnClickListener { gridView.smoothScrollToPositionFromTop(0, 0) }
        binding.mangaPageScrollTop.isVisible = false
        initActivity(requireActivity())
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        bindingOrNull = null
    }

    private fun fitSystemBars() {
        val rootTop = binding.offlineRoot.paddingTop
        val gridBottom = binding.gridView.paddingBottom
        val grids = listOf(binding.gridView, binding.gridView1)
        binding.offlineRoot.updatePadding(top = rootTop + statusBarHeight)
        grids.forEach { it.updatePadding(bottom = gridBottom + navBarHeight) }
        ViewCompat.setOnApplyWindowInsetsListener(binding.offlineRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = rootTop + if (bars.top > 0) bars.top else statusBarHeight)
            val bottom = gridBottom + bars.bottom
            if (grids.first().paddingBottom < bottom) grids.forEach { it.updatePadding(bottom = bottom) }
            insets
        }
        ViewCompat.requestApplyInsets(binding.offlineRoot)
    }

    private fun showGrid(grid: Boolean) {
        gridView = if (grid) binding.gridView1 else binding.gridView
        gridView.isVisible = true
        adapter = OfflineItemAdapter(requireContext(), items)
        if (query.isNotEmpty()) adapter.search(query)
        gridView.adapter = adapter
        gridView.setOnItemClickListener { _, _, position, _ -> onItemClick(adapter.getItem(position)) }
        onItemLongClick?.let { action ->
            gridView.setOnItemLongClickListener { _, _, position, _ ->
                action(adapter.getItem(position))
                true
            }
        }
        gridView.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {}
            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                val button = bindingOrNull?.mangaPageScrollTop ?: return
                val bar = bottomBarOrNull
                button.translationY = -(navBarHeight + (bar?.height ?: 0) + (bar?.marginBottom ?: 0)).toFloat()
                button.isVisible = (view.getChildAt(0)?.top ?: 0) < 0
            }
        })
        updateState()
    }

    /** Swaps in [found]; with [fadeIn], a grid that was empty fades in once. */
    protected fun showItems(found: List<OfflineItem>, fadeIn: Boolean = true) {
        val wasEmpty = adapter.count == 0
        items = found
        adapter.setItems(found)
        if (query.isNotEmpty()) adapter.search(query)
        updateState()
        if (fadeIn && wasEmpty && adapter.count > 0) gridView.fadeInContent()
    }

    /** The page's title with a quieter [suffix] behind it, such as the number of titles. */
    protected fun showHeading(@StringRes title: Int, suffix: String?) {
        val b = bindingOrNull ?: return
        val label = getString(title)
        b.total.text = if (suffix.isNullOrEmpty()) label else SpannableString("$label  $suffix").apply {
            val quiet = MaterialColors.getColor(b.total, com.google.android.material.R.attr.colorOnSurfaceVariant)
            setSpan(ForegroundColorSpan(quiet), label.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    protected fun showGridOnly(visible: Boolean) {
        bindingOrNull?.offlineEmptyState?.isVisible = false
        gridView.isVisible = visible
    }

    protected fun showEmptyState(@DrawableRes icon: Int, @StringRes title: Int, body: String, action: Boolean = false) {
        val b = bindingOrNull ?: return
        gridView.isVisible = false
        b.offlineEmptyIcon.setImageResource(icon)
        b.offlineEmptyTitle.setText(title)
        b.offlineEmptyBody.text = body
        b.offlineEmptyAction.isVisible = action
        b.offlineEmptyState.isVisible = true
    }

    protected fun showNothingFound() = showEmptyState(
        R.drawable.ic_round_search_24,
        R.string.offline_empty_search_title,
        getString(R.string.offline_empty_search_body, query),
    )

    /** Opens a download as the title it was saved from: its list entry, progress and pictures come along. */
    protected fun openDownload(download: DownloadedType, unreadable: () -> Unit) {
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val media = withContext(Dispatchers.IO) { loadSavedMedia(context, download) }
            if (media == null) unreadable() else openMedia(media)
        }
    }

    protected fun openMedia(media: Media) {
        val act = activity ?: return
        if (!isAdded) return
        MediaDetailsActivity.mediaSingleton = media
        act.startActivity(Intent(act, MediaDetailsActivity::class.java).putExtra("download", true))
    }
}
