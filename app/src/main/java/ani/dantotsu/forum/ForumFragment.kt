package ani.dantotsu.forum

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.ForumThread
import ani.dantotsu.databinding.ActivityForumBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.hide
import ani.dantotsu.others.showEmpty
import ani.dantotsu.others.showError
import ani.dantotsu.others.smoothScrollToTop
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.px
import ani.dantotsu.statusBarHeight
import ani.dantotsu.util.ActivityMarkdownCreator
import ani.dantotsu.util.customAlertDialog
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loaded threads and paging, kept while the fragment/activity is recreated. */
class ForumListViewModel : ViewModel() {
    val threads = mutableListOf<ForumThread>()
    val gate = ForumPagedGate()
    var generation = 0
    var loaded = false
}

/**
 * AniList forum browser, usable both standalone in [ForumActivity] and embedded as the
 * Forum tab inside [ani.dantotsu.profile.activity.FeedActivity].
 */
class ForumFragment : Fragment(), TabScrollable {

    private var _binding: ActivityForumBinding? = null
    private val binding get() = _binding!!
    private val adapter = GroupieAdapter()
    private val list: ForumListViewModel by viewModels()
    private val gate get() = list.gate

    private var restoringChips = false
    private var selectedCategoryId: Int? = null
    private var currentSearch: String? = null
    private var loadDeferred = false

    private val embedded: Boolean get() = arguments?.getBoolean(ARG_EMBEDDED, false) == true

    override fun scrollToTop() {
        _binding?.forumRecyclerView?.smoothScrollToTop()
    }

    fun openSearch() {
        if (!isAdded) return
        val ctx = requireContext()
        val input = EditText(ctx).apply {
            hint = "Search threads..."
            setText(currentSearch ?: "")
        }
        ctx.customAlertDialog().apply {
            setTitle(R.string.search)
            setCustomView(input)
            setPosButton(R.string.search) {
                currentSearch = input.text.toString().trim().ifBlank { null }
                loadThreads(true)
            }
            setNeutralButton("Clear") {
                currentSearch = null
                loadThreads(true)
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    fun openCreateThread() {
        if (!isAdded) return
        startActivity(
            Intent(requireContext(), ActivityMarkdownCreator::class.java).apply {
                putExtra("type", "thread")
                putIntegerArrayListExtra(
                    "categories",
                    arrayListOf(selectedCategoryId ?: ForumCategories.DEFAULT_CREATE_ID)
                )
            }
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ActivityForumBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        restoringChips = savedInstanceState != null
        savedInstanceState?.let {
            selectedCategoryId = it.getInt(STATE_CATEGORY, -1).takeIf { id -> id != -1 }
            currentSearch = it.getString(STATE_SEARCH)
        }

        if (embedded) {
            binding.forumTopBar.isVisible = false
            binding.forumCreateThreadFab.isVisible = false
            binding.forumEmbeddedSearch.isVisible = false
            binding.forumEmbeddedCreate.isVisible = false
            binding.forumChipScroll.updatePaddingRelative(end = 16f.px)
            binding.forumChipScroll.isHorizontalFadingEdgeEnabled = false
            binding.forumRecyclerView.updatePaddingRelative(bottom = navBarHeight + 104f.px)
        } else {
            binding.forumAppBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin += statusBarHeight
            }
            binding.forumRecyclerView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin += navBarHeight
            }
            binding.forumCreateThreadFab.isVisible = Anilist.token != null
        }

        binding.forumBack.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        binding.forumRecyclerView.adapter = adapter
        binding.forumRecyclerView.layoutManager = LinearLayoutManager(requireContext())

        binding.forumRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val layoutManager = recyclerView.layoutManager as LinearLayoutManager
                if (layoutManager.findLastVisibleItemPosition() >= adapter.itemCount - 4) {
                    loadThreads(false)
                }
            }
        })

        binding.forumSwipeRefresh.setOnRefreshListener {
            loadThreads(true)
        }

        binding.forumCategoryChips.useChoiceChips()
        binding.forumCategoryChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (restoringChips) return@setOnCheckedStateChangeListener
            selectedCategoryId = when (checkedIds.firstOrNull()) {
                R.id.chipGeneral -> ForumCategories.idForLabel("General")
                R.id.chipAnime -> ForumCategories.idForLabel("Anime")
                R.id.chipManga -> ForumCategories.idForLabel("Manga")
                R.id.chipRelease -> ForumCategories.idForLabel("Release Discussion")
                R.id.chipNews -> ForumCategories.idForLabel("News")
                else -> null
            }
            loadThreads(true)
        }

        binding.forumSearch.setOnClickListener { openSearch() }
        binding.forumEmbeddedSearch.setOnClickListener { openSearch() }

        binding.forumCreateThreadFab.setOnClickListener { openCreateThread() }
        binding.forumEmbeddedCreate.setOnClickListener { openCreateThread() }

        gate.fail(list.generation)
        if (list.loaded) {
            adapter.clear()
            adapter.addAll(list.threads.map { ForumThreadItem(it, requireActivity()) })
            binding.forumProgressBar.isVisible = false
            showEmptyOrHide()
        } else if (embedded && !isResumed) {
            loadDeferred = true
        } else {
            loadThreads(true)
        }

        binding.forumCategoryChips.post { restoringChips = false }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_CATEGORY, selectedCategoryId ?: -1)
        outState.putString(STATE_SEARCH, currentSearch)
    }

    override fun onResume() {
        super.onResume()
        if (loadDeferred || (!list.loaded && adapter.itemCount == 0)) {
            loadDeferred = false
            loadThreads(true)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun showEmptyOrHide() {
        if (adapter.itemCount == 0) binding.forumEmpty.showEmpty() else binding.forumEmpty.hide()
    }

    private fun loadThreads(refresh: Boolean) {
        if (_binding == null) return
        val generation: Int
        val page: Int
        if (refresh) {
            generation = gate.startRefresh()
            list.generation = generation
            list.loaded = false
            page = 1
            binding.forumProgressBar.isVisible = true
            binding.forumRecyclerView.visibility = View.INVISIBLE
            binding.forumEmpty.hide()
        } else {
            val next = gate.requestNext() ?: return
            generation = next.generation
            page = next.page
        }
        val category = selectedCategoryId
        val search = currentSearch

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val loaded = try {
                Anilist.query.getThreads(
                    categoryId = category,
                    search = search,
                    page = page
                )?.data?.page
            } catch (_: Exception) {
                null
            }
            if (loaded == null) {
                withContext(Dispatchers.Main) {
                    gate.fail(generation)
                    _binding?.let { b ->
                        b.forumProgressBar.isVisible = false
                        b.forumRecyclerView.isVisible = true
                        b.forumSwipeRefresh.isRefreshing = false
                        if (adapter.itemCount == 0) {
                            b.forumEmpty.showError(R.string.forum_load_failed) { loadThreads(refresh = true) }
                        }
                    }
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                val b = _binding ?: return@withContext
                val act = activity ?: return@withContext
                b.forumProgressBar.isVisible = false
                b.forumRecyclerView.isVisible = true
                b.forumSwipeRefresh.isRefreshing = false

                val threads = loaded.threads ?: emptyList()
                val hasNext = loaded.pageInfo?.hasNextPage ?: false
                if (!gate.finish(generation, page, hasNext)) return@withContext

                if (refresh) {
                    adapter.clear()
                    list.threads.clear()
                    list.loaded = true
                }

                if (threads.isNotEmpty()) {
                    val items = threads.map { ForumThreadItem(it, act) }
                    adapter.addAll(items)
                    list.threads.addAll(threads)
                }

                showEmptyOrHide()
            }
        }
    }

    companion object {
        private const val ARG_EMBEDDED = "embedded"
        private const val STATE_CATEGORY = "forumCategory"
        private const val STATE_SEARCH = "forumSearch"

        fun newInstance(embedded: Boolean = false): ForumFragment = ForumFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_EMBEDDED, embedded) }
        }
    }
}
