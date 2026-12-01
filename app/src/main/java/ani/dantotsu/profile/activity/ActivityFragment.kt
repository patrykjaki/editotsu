package ani.dantotsu.profile.activity

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.others.setDropdownText
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.databinding.FragmentFeedBinding
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.setBaseline
import ani.dantotsu.util.ActivityMarkdownCreator
import com.google.android.material.color.MaterialColors
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.launch

class ActivityFragment : Fragment() {
    private lateinit var type: ActivityType
    private var userId: Int? = null
    private var userName: String? = null
    private var activityId: Int? = null
    private lateinit var binding: FragmentFeedBinding
    private var adapter: GroupieAdapter = GroupieAdapter()
    private var page: Int = 1
    private var allActivities: MutableList<Activity> = mutableListOf()
    private var currentFilter: ActivityFilterType = ActivityFilterType.ALL
    private var hasMoreActivities: Boolean = true
    private var shouldRefreshOnResume: Boolean = false
    private var lastLoadFailed: Boolean = false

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
        binding.titleImage.visibility = when (type) {
            ActivityType.OTHER_USER -> View.VISIBLE
            ActivityType.USER, ActivityType.GLOBAL -> if (Anilist.token != null) View.VISIBLE else View.GONE
            else -> View.GONE
        }

        // Set up filter icon visibility & active tint
        binding.filterButton.visibility = if (type != ActivityType.ONE) View.VISIBLE else View.GONE
        updateFilterButtonTint()
        binding.filterButton.setOnClickListener {
            updateFilterButtonTint()
            showFilterBottomSheet()
        }
        binding.feedRetry.setOnClickListener { refreshFeed() }

        binding.titleImage.setOnClickListener { handleTitleImageClick() }
        binding.listRecyclerView.adapter = adapter
        binding.listRecyclerView.layoutManager = LinearLayoutManager(context)
        (activity as? ProfileActivity)?.let { profileActivity ->
            binding.listRecyclerView.setBaseline(profileActivity.binding.profileNavBarContainer)
        }
        binding.feedRefresh.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        binding.emptyTextView.text = getString(R.string.nothing_here)
        if (allActivities.isNotEmpty()) {
            // view rebuilt over a feed this fragment already holds: show it, don't page in again
            applyFilter()
            showEmptyState()
            binding.listProgressBar.isVisible = false
        } else {
            binding.listProgressBar.isVisible = true
            lifecycleScope.launch {
                getList()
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
                    lifecycleScope.launch {
                        binding.feedRefresh.isVisible = true
                        getList()
                        binding.feedRefresh.isVisible = false
                    }
                }
            }
        })
    }

    /** Dropdown chip: current filter + arrow; selected look (check, container fill) when not "All". */
    private fun updateFilterButtonTint() {
        val chip = binding.filterButton
        val active = currentFilter != ActivityFilterType.ALL
        chip.isCheckable = true
        chip.isChecked = active
        chip.isCheckedIconVisible = active
        chip.setDropdownText(getString(filterLabel(currentFilter)))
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
        if (lastLoadFailed) binding.emptyTextView.setText(R.string.feed_load_failed)
    }

    private fun showFilterBottomSheet() {
        ActivityFilterBottomSheet.newInstance(currentFilter) { filterType ->
            currentFilter = filterType
            updateFilterButtonTint()
            lifecycleScope.launch {
                binding.listProgressBar.isVisible = true
                adapter.clear()
                allActivities.clear()
                page = 1
                hasMoreActivities = true
                getList()
                showEmptyState()
                binding.listProgressBar.isVisible = false
            }
        }.show(childFragmentManager, "ActivityFilterBottomSheet")
    }

    private fun applyFilter() {
        val filteredActivities = getFilteredActivities()

        adapter.clear()
        adapter.addAll(filteredActivities.map { ActivityItem(it, adapter, ::onActivityClick) })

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
        if (!isAdded || !this::binding.isInitialized) return
        lifecycleScope.launch {
            adapter.clear()
            allActivities.clear()
            page = 1
            hasMoreActivities = true
            binding.feedEmptyState.isVisible = false
            binding.listProgressBar.isVisible = true
            getList()
            showEmptyState()
            binding.listProgressBar.isVisible = false
            binding.feedSwipeRefresh.isRefreshing = false
        }
    }

    private suspend fun getList() {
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
            hasMoreActivities &&
            pagesFetched < maxPagesPerRequest &&
            currentFilteredCount == initialFilteredCount
        )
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
        hasMoreActivities = pageData?.pageInfo?.hasNextPage ?: false
        if (hasMoreActivities) {
            page += 1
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
