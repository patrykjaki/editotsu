package ani.dantotsu.home

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMediaPageViewModel
import ani.dantotsu.connections.anilist.getUserId
import ani.dantotsu.databinding.FragmentMediaPageBinding
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.ProgressAdapter
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.smoothScrollToTop
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Anime or Manga tab: [header] on top of the endless popular list. */
abstract class MediaPageFragment<A : HomePageAdapter<*>>(
    private val tab: Int,
    private val includeListPref: PrefName,
) : Fragment(), TabScrollable {

    protected abstract val model: AnilistMediaPageViewModel
    protected abstract fun createHeader(): A

    /** Called once [header] is on screen, before its rails are filled. */
    protected open fun onHeaderCreated(scope: LifecycleCoroutineScope) {}
    protected open fun onTrending(media: MutableList<Media>, scope: LifecycleCoroutineScope) {}

    private var bindingOrNull: FragmentMediaPageBinding? = null
    protected lateinit var header: A
        private set
    private lateinit var popularAdaptor: MediaAdaptor
    private lateinit var progressAdaptor: ProgressAdapter
    private var includeList = true
    private var loadingMore = true

    override fun scrollToTop() {
        bindingOrNull?.pageRecyclerView?.smoothScrollToTop()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentMediaPageBinding.inflate(inflater, container, false).also { bindingOrNull = it }.root

    override fun onDestroyView() {
        super.onDestroyView()
        Refresh.activity.remove(this.hashCode())
        bindingOrNull = null
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = bindingOrNull ?: return
        val scope = viewLifecycleOwner.lifecycleScope

        header = createHeader()
        popularAdaptor = MediaAdaptor(1, model.popularShown.results, requireActivity())
        progressAdaptor = ProgressAdapter(searched = false)
        includeList = true
        loadingMore = true

        binding.pageRefresh.topInsetPx = activity.refreshTopInsetPx()
        binding.pageRefresh.holdWhileRefreshing = true
        binding.pageRefresh.setOnRefreshListener {
            header.showSkeletons()
            Refresh.activity[this.hashCode()]!!.postValue(true)
        }

        val layout = LinearLayoutManager(requireContext())
        binding.pageRecyclerView.updatePaddingRelative(bottom = navBarHeight + 160f.px)
        binding.pageRecyclerView.adapter = ConcatAdapter(header, popularAdaptor, progressAdaptor)
        binding.pageRecyclerView.layoutManager = layout
        binding.pageScrollTop.setOnClickListener { scrollToTop() }
        binding.pageRecyclerView.addOnScrollListener(PageScroll(binding, layout, scope))

        header.onIncludeListClick = { checked ->
            includeList = !checked
            loadingMore = true
            model.popularShown.results.clear()
            popularAdaptor.notifyDataSetChanged()
            scope.loadPopular { model.loadPopular(onList = checked) }
        }
        model.popular.observe(viewLifecycleOwner) { if (it != null) showPopular(it) }
        onHeaderCreated(scope)
        header.ready.observe(viewLifecycleOwner) { if (it) fillHeader(binding, scope) }
        observeRefresh(scope)
    }

    /** After a failed [load] scrolling on tries again. */
    private fun LifecycleCoroutineScope.loadPopular(load: suspend () -> Boolean) = launch {
        if (withContext(Dispatchers.IO) { load() }) return@launch
        loadingMore = false
        if (model.popularShown.results.isEmpty()) progressAdaptor.bar?.isVisible = false
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun showPopular(found: AniMangaSearchResults) {
        val shown = model.popularShown
        // the page was made again and gets the last answer once more
        val sameAnswer = shown.results.isNotEmpty() && shown.results.last() === found.results.lastOrNull()
        if (!sameAnswer) {
            if (found.page <= 1 || includeList != (found.onList != false)) {
                shown.results.clear()
                shown.results.addAll(found.results)
                popularAdaptor.notifyDataSetChanged()
            } else {
                val previous = shown.results.size
                shown.results.addAll(found.results)
                popularAdaptor.notifyItemRangeInserted(previous, found.results.size)
            }
        }
        includeList = found.onList ?: true
        shown.onList = found.onList
        shown.hasNextPage = found.hasNextPage
        shown.page = found.page
        progressAdaptor.bar?.isVisible = found.hasNextPage
        if (!found.hasNextPage && !PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            snackString(getString(R.string.jobless_message))
        }
        loadingMore = false
    }

    private fun fillHeader(binding: FragmentMediaPageBinding, scope: LifecycleCoroutineScope) {
        model.rails.forEach { rail ->
            model.rail(rail).observe(viewLifecycleOwner) {
                if (it != null) header.updateRail(rail, MediaAdaptor(0, it, requireActivity()), it)
            }
        }
        if (header.trendingViewPager != null) {
            header.updateHeight()
            model.trending.observe(viewLifecycleOwner) {
                if (it == null) return@observe
                onTrending(it, scope)
                header.updateTrending(
                    MediaAdaptor(
                        if (PrefManager.getVal(PrefName.SmallView)) 3 else 2,
                        it,
                        requireActivity(),
                        viewPager = header.trendingViewPager,
                    )
                )
                bottomBarOrNull?.refreshAccount()
            }
        }
        val bar = bottomBarOrNull
        binding.pageScrollTop.translationY =
            -(navBarHeight + (bar?.height ?: 0) + (bar?.marginBottom ?: 0)).toFloat()
    }

    // Starts false so that preparing this tab off screen does not load it; onResume does.
    private fun observeRefresh(scope: LifecycleCoroutineScope) {
        var running = false
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(false) }
        live.observe(viewLifecycleOwner) {
            if (!it || running) return@observe
            running = true
            scope.launch {
                try {
                    refresh(scope)
                } finally {
                    live.postValue(false)
                    bindingOrNull?.pageRefresh?.isRefreshing = false
                    running = false
                }
            }
        }
    }

    private suspend fun refresh(scope: LifecycleCoroutineScope) {
        val context = context?.applicationContext ?: return
        if (PrefManager.getVal(PrefName.RescueMode)) {
            bottomBarOrNull?.refreshAccount()
        } else withContext(Dispatchers.IO) {
            Anilist.userid = PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
            getUserId(context) { scope.launch(Dispatchers.Main) { bottomBarOrNull?.refreshAccount() } }
        }
        val pulled = bindingOrNull?.pageRefresh?.isRefreshing == true
        if (pulled) header.showSkeletons()
        val loaded = withContext(Dispatchers.IO) {
            model.loadAll(onList = PrefManager.getVal(includeListPref), forceRefresh = pulled)
        }
        if (pulled) header.restoreLoadedSkeletons()
        model.loaded = loaded
        if ((pulled || !loaded) && !isOnline(context)) MainActivity.showNoInternet(asked = pulled)
    }

    override fun onResume() {
        if (!model.loaded) Refresh.activity[this.hashCode()]!!.postValue(true)
        if (header.trendingViewPager != null) {
            bindingOrNull?.root?.requestApplyInsets()
            bindingOrNull?.root?.requestLayout()
        }
        super.onResume()
    }

    private inner class PageScroll(
        private val binding: FragmentMediaPageBinding,
        private val layout: LinearLayoutManager,
        private val scope: LifecycleCoroutineScope,
    ) : RecyclerView.OnScrollListener() {
        private var topButtonShown = false

        private fun animateTopButton() {
            val start = if (topButtonShown) 0f else 1f
            for (property in listOf("scaleX", "scaleY")) {
                ObjectAnimator.ofFloat(binding.pageScrollTop, property, start, 1f - start).apply {
                    duration = 300
                    interpolator = OvershootInterpolator(2f)
                    start()
                }
            }
        }

        override fun onScrolled(v: RecyclerView, dx: Int, dy: Int) {
            val popular = model.popularShown
            if (!v.canScrollVertically(1) && popular.hasNextPage && popular.results.isNotEmpty() && !loadingMore) {
                loadingMore = true
                scope.loadPopular { model.loadNextPage() }
            }
            if (layout.findFirstVisibleItemPosition() > 1 && !topButtonShown) {
                binding.pageScrollTop.visibility = View.VISIBLE
                topButtonShown = true
                animateTopButton()
            }
            if (!v.canScrollVertically(-1)) {
                topButtonShown = false
                animateTopButton()
                scope.launch {
                    delay(300)
                    binding.pageScrollTop.visibility = View.GONE
                }
            }

            // the trending artwork sits under the status bar until half of it scrolls away
            // (its lower half fades into the background)
            val trending = header.trendingViewPager
            val artwork = trending != null && trending.isShown && IntArray(2).let {
                trending.getLocationOnScreen(it)
                it[1] + trending.height / 2 > statusBarHeight
            }
            (activity as? MainActivity)?.setArtworkUnderStatusBar(tab, artwork)
        }
    }
}
