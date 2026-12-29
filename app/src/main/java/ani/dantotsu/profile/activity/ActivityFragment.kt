package ani.dantotsu.profile.activity

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.others.bindFoldingChoices
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.databinding.FragmentFeedBinding
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.px
import ani.dantotsu.setBaseline
import ani.dantotsu.util.ActivityMarkdownCreator
import com.google.android.material.color.MaterialColors
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.launch

/** The loaded feed, kept while the fragment is recreated. Scroll is restored by the list itself. */
class ActivityFeedViewModel : ViewModel() {
    val activities: MutableList<Activity> = mutableListOf()
    var page = 1
    var filter = ActivityFilterType.ALL
    var hasMore = true
    var refreshOnResume = false
    var lastLoadFailed = false
    var loaded = false
}

class ActivityFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        if (this::binding.isInitialized) ani.dantotsu.others.scrollToTop(binding.listRecyclerView)
    }

    fun openCreateActivity() {
        if (isAdded) handleTitleImageClick()
    }
    private lateinit var type: ActivityType
    private var userId: Int? = null
    private var userName: String? = null
    private var activityId: Int? = null
    private lateinit var binding: FragmentFeedBinding
    private var adapter: GroupieAdapter = GroupieAdapter()
    private val feed: ActivityFeedViewModel by viewModels()
    private val allActivities: MutableList<Activity> get() = feed.activities
    private var page: Int
        get() = feed.page
        set(value) { feed.page = value }
    private var currentFilter: ActivityFilterType
        get() = feed.filter
        set(value) { feed.filter = value }
    private var hasMoreActivities: Boolean
        get() = feed.hasMore
        set(value) { feed.hasMore = value }
    private var shouldRefreshOnResume: Boolean
        get() = feed.refreshOnResume
        set(value) { feed.refreshOnResume = value }
    private var lastLoadFailed: Boolean
        get() = feed.lastLoadFailed
        set(value) { feed.lastLoadFailed = value }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentFeedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        arguments?.let {
            type = it.getSerializableCompat<ActivityType>("type") as ActivityType
            userId = if (it.containsKey("userId")) it.getInt("userId").takeIf { id -> id != 0 } else null
            userName = it.getString("userName")
            activityId = if (it.containsKey("activityId")) it.getInt("activityId").takeIf { id -> id != 0 } else null
        }
        binding.titleBar.visibility =
            if (type != ActivityType.ONE) View.VISIBLE else View.GONE
        // on someone else's profile the button writes on their wall: a mail icon, not the "new post" plus
        val writesMessage = type == ActivityType.OTHER_USER && userId != null && userId != Anilist.userid
        val postLabel = getString(if (writesMessage) R.string.write_a_message else R.string.create_new_activity)
        binding.titleImage.setIconResource(if (writesMessage) R.drawable.ic_round_mail_24 else R.drawable.ic_add)
        binding.titleImage.contentDescription = postLabel
        binding.titleImage.tooltipText = postLabel
        val topBarHostsCompose = parentFragment is FeedPage || activity is ProfileActivity
        binding.titleImage.visibility = when {
            topBarHostsCompose -> View.GONE
            type == ActivityType.OTHER_USER -> View.VISIBLE
            type == ActivityType.USER || type == ActivityType.GLOBAL -> if (Anilist.token != null) View.VISIBLE else View.GONE
            else -> View.GONE
        }
        if (topBarHostsCompose) {
            binding.titleBar.updatePaddingRelative(end = 0)
            binding.filterScroll.updatePaddingRelative(end = 16f.px)
            binding.filterScroll.isHorizontalFadingEdgeEnabled = false
        }

        // Folding filter chips; hidden on single-activity view and signed-out Following empty state
        binding.filterScroll.isVisible = type != ActivityType.ONE && !needsLogin()
        updateFilterChips()
        binding.feedRetry.setOnClickListener { refreshFeed() }

        binding.titleImage.setOnClickListener { handleTitleImageClick() }
        binding.listRecyclerView.adapter = adapter
        binding.listRecyclerView.layoutManager = LinearLayoutManager(context)
        (activity as? ProfileActivity)?.let { profileActivity ->
            binding.listRecyclerView.setBaseline(profileActivity.binding.profileNavBarContainer)
            // the page is taller than the screen under the profile's header: centred, Retry sat behind the tabs
            binding.feedEmptyState.updateLayoutParams<FrameLayout.LayoutParams> {
                gravity = Gravity.TOP
                topMargin = 48f.px
            }
        }
        (parentFragment as? FeedPage)?.floatingBar?.let {
            binding.listRecyclerView.setBaseline(it)
            binding.feedEmptyState.setBaseline(it)
        }
        binding.feedRefresh.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        binding.emptyTextView.text = getString(R.string.nothing_here)
        if (feed.loaded) {
            // view rebuilt over a feed this fragment already holds: show it, don't page in again
            applyFilter()
            showEmptyState()
            binding.listProgressBar.isVisible = false
        } else {
            binding.listProgressBar.isVisible = true
            viewLifecycleOwner.lifecycleScope.launch {
                getList()
                // the saved sign-in is loaded by now
                binding.filterScroll.isVisible = type != ActivityType.ONE && !needsLogin()
                updateFilterChips()
                showEmptyState()
                binding.listProgressBar.isVisible = false
            }
        }
        binding.feedSwipeRefresh.setOnRefreshListener {
            refreshFeed()
        }
        binding.listRecyclerView.addOnScrollListener(object :
            RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (shouldLoadMore()) {
                    // before the launch: another scroll event may come first
                    binding.feedRefresh.isVisible = true
                    viewLifecycleOwner.lifecycleScope.launch {
                        getList()
                        binding.feedRefresh.isVisible = false
                    }
                }
            }
        })
    }

    /** Folding choice strip: all filter types at rest, folds to `<filter> ×` when active. */
    private fun updateFilterChips() {
        if (!binding.filterScroll.isVisible) return
        bindFoldingChoices(
            row = binding.filterChipRow,
            options = ActivityFilterType.entries.map { it to getString(filterLabel(it)) },
            selected = currentFilter,
            defaultValue = ActivityFilterType.ALL,
            onSelect = ::onFilterPicked,
        )
    }

    private fun filterLabel(filter: ActivityFilterType): Int = when (filter) {
        ActivityFilterType.ALL -> R.string.all
        ActivityFilterType.TEXT -> R.string.text
        ActivityFilterType.ANIME_PROGRESS -> R.string.anime_progress
        ActivityFilterType.MANGA_PROGRESS -> R.string.manga_progress
        ActivityFilterType.ALL_PROGRESS -> R.string.all_progress
        ActivityFilterType.MESSAGES -> R.string.messages
        ActivityFilterType.PINNED -> R.string.pinned
        ActivityFilterType.SUBSCRIBED -> R.string.subscribed_activities
    }

    /** Empty list: an error with Retry when the last request failed, else the filter's empty text. */
    private fun showEmptyState() {
        val empty = adapter.itemCount == 0
        binding.feedEmptyState.isVisible = empty
        if (!empty) return
        binding.feedRetry.isVisible = lastLoadFailed
        binding.feedEmptyIcon.setImageResource(if (lastLoadFailed) R.drawable.ic_round_refresh_24 else R.drawable.inbox_empty)
        if (needsLogin()) binding.emptyTextView.setText(R.string.login_to_anilist_first)
        if (lastLoadFailed) binding.emptyTextView.setText(R.string.feed_load_failed)
    }

    private fun onFilterPicked(filterType: ActivityFilterType) {
        currentFilter = filterType
        updateFilterChips()
        viewLifecycleOwner.lifecycleScope.launch {
            binding.listProgressBar.isVisible = true
            clearFeed()
            getList()
            showEmptyState()
            binding.listProgressBar.isVisible = false
        }
    }

    private fun clearFeed() {
        adapter.clear()
        allActivities.clear()
        page = 1
        hasMoreActivities = true
        feed.loaded = false
    }

    /** Signed out, AniList ignores isFollowing and answers with everyone's activity. */
    private fun needsLogin(): Boolean = type == ActivityType.USER && Anilist.token.isNullOrEmpty()

    private fun applyFilter() {
        val filteredActivities = getFilteredActivities()

        adapter.clear()
        adapter.addAll(filteredActivities.map { ActivityItem(it, adapter, ::onActivityClick) { id -> allActivities.removeAll { a -> a.id == id } } })

        binding.feedEmptyState.isVisible = filteredActivities.isEmpty()
        binding.feedRetry.isVisible = false
        binding.feedEmptyIcon.setImageResource(R.drawable.inbox_empty)
        binding.emptyTextView.text = when (currentFilter) {
            ActivityFilterType.ALL -> getString(R.string.nothing_here)
            ActivityFilterType.TEXT -> getString(R.string.no_text_activities)
            ActivityFilterType.ANIME_PROGRESS -> getString(R.string.no_anime_progress)
            ActivityFilterType.MANGA_PROGRESS -> getString(R.string.no_manga_progress)
            ActivityFilterType.ALL_PROGRESS -> getString(R.string.no_all_progress)
            ActivityFilterType.MESSAGES -> getString(R.string.no_messages)
            ActivityFilterType.PINNED -> getString(R.string.no_pinned_activities)
            ActivityFilterType.SUBSCRIBED -> getString(R.string.no_subscribed_activities)
        }
    }

    private fun handleTitleImageClick() {
        shouldRefreshOnResume = true
        val isUserActivity = type == ActivityType.USER || type == ActivityType.GLOBAL || userId == null || userId == Anilist.userid
        val targetUserId = if (isUserActivity) Anilist.userid else userId
        val intent = Intent(context, ActivityMarkdownCreator::class.java).apply {
            putExtra("type", if (isUserActivity) "activity" else "message")
            if (targetUserId != null) {
                putExtra("userId", targetUserId)
            }
            if (!isUserActivity && !userName.isNullOrBlank()) {
                putExtra("recipientName", userName)
            }
        }
        ContextCompat.startActivity(requireContext(), intent, null)
    }

    private fun refreshFeed() {
        if (view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            clearFeed()
            binding.feedEmptyState.isVisible = false
            binding.listProgressBar.isVisible = true
            try {
                getList()
                showEmptyState()
            } finally {
                if (this@ActivityFragment::binding.isInitialized) {
                    binding.listProgressBar.isVisible = false
                    binding.feedSwipeRefresh.isRefreshing = false
                }
            }
        }
    }

    private suspend fun getList() {
        // opened cold: the saved sign-in may not be loaded yet
        if (needsLogin()) Anilist.getSavedToken()
        if (needsLogin()) {
            hasMoreActivities = false
            lastLoadFailed = false
            applyFilter()
            return
        }
        val maxPagesPerRequest = 10
        var pagesFetched = 0
        val initialFilteredCount = getFilteredActivities().size
        var currentFilteredCount = initialFilteredCount
        do {
            pagesFetched++
            val list = when (type) {
                ActivityType.GLOBAL -> getActivities(global = true)
                ActivityType.USER -> getActivities(filter = true)
                ActivityType.OTHER_USER -> getActivities(userId = userId)
                ActivityType.ONE -> getActivities(activityId = activityId)
            }
            allActivities.addAll(list)
            currentFilteredCount = getFilteredActivities().size
        } while (
            currentFilter != ActivityFilterType.ALL &&
            hasMoreActivities && !lastLoadFailed &&
            pagesFetched < maxPagesPerRequest &&
            currentFilteredCount == initialFilteredCount
        )
        feed.loaded = !lastLoadFailed || allActivities.isNotEmpty()
        applyFilter()
    }

    private fun getFilteredActivities(): List<Activity> {
        return when (currentFilter) {
            ActivityFilterType.ALL -> allActivities
            ActivityFilterType.TEXT -> allActivities.filter {
                it.typename == "TextActivity" || it.type == "TEXT"
            }
            ActivityFilterType.ANIME_PROGRESS -> allActivities.filter {
                it.type == "ANIME_LIST"
            }
            ActivityFilterType.MANGA_PROGRESS -> allActivities.filter {
                it.type == "MANGA_LIST"
            }
            ActivityFilterType.ALL_PROGRESS -> allActivities.filter {
                it.type == "ANIME_LIST" || it.type == "MANGA_LIST" || it.typename == "ListActivity"
            }
            ActivityFilterType.MESSAGES -> allActivities.filter {
                it.typename == "MessageActivity" || it.type == "MESSAGE"
            }
            ActivityFilterType.PINNED -> allActivities.filter {
                it.isPinned == true
            }
            ActivityFilterType.SUBSCRIBED -> allActivities.filter {
                it.isSubscribed == true
            }
        }
    }

    private suspend fun getActivities(
        global: Boolean = false,
        userId: Int? = null,
        activityId: Int? = null,
        filter: Boolean = false
    ): List<Activity> {
        val pageData = Anilist.query.getFeed(userId, global, page, activityId)?.data?.page
        lastLoadFailed = pageData == null
        val res = pageData?.activities
        // A page that failed is still to come; scrolling on asks for it again.
        if (pageData != null) {
            hasMoreActivities = pageData.pageInfo?.hasNextPage ?: false
            if (hasMoreActivities) page += 1
        }
        return res
            ?.filter { if (Anilist.adult) true else it.media?.isAdult != true }
            ?.filterNot { it.recipient?.id != null && it.recipient.id != Anilist.userid && filter }
            ?: emptyList()
    }

    private fun shouldLoadMore(): Boolean {
        val layoutManager =
            (binding.listRecyclerView.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
        val adapter = binding.listRecyclerView.adapter
        return hasMoreActivities &&
                !binding.listRecyclerView.canScrollVertically(1) &&
                !binding.feedRefresh.isVisible && adapter?.itemCount != 0 &&
                layoutManager == (adapter!!.itemCount - 1)
    }

    private fun onActivityClick(id: Int, type: String) {
        val intent = when (type) {
            "USER" -> Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", id)
            "MEDIA" -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).putExtra("mediaId", id)

            else -> return
        }
        ContextCompat.startActivity(requireContext(), intent, null)
    }

    override fun onResume() {
        super.onResume()
        if (this::binding.isInitialized) {
            (activity as? ProfileActivity)?.let { profileActivity ->
                binding.listRecyclerView.setBaseline(profileActivity.binding.profileNavBarContainer)
            }
            binding.root.requestLayout()
            if (shouldRefreshOnResume) {
                shouldRefreshOnResume = false
                refreshFeed()
            }
        }
    }

    companion object {
        enum class ActivityType { GLOBAL, USER, OTHER_USER, ONE }

        fun newInstance(
            type: ActivityType,
            userId: Int? = null,
            activityId: Int? = null,
            userName: String? = null,
        ): ActivityFragment {
            return ActivityFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    userId?.let { putInt("userId", it) }
                    activityId?.let { putInt("activityId", it) }
                    userName?.let { putString("userName", it) }
                }
            }
        }
    }
}
