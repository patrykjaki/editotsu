package ani.dantotsu.profile.notification

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.databinding.FragmentNotificationsBinding
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.others.hide
import ani.dantotsu.others.showEmpty
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.MEDIA
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.ONE
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.USER
import ani.dantotsu.setBaseline
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import com.xwray.groupie.GroupieAdapter
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.launch

/** The loaded AniList pages, kept while the fragment is recreated. Scroll is restored by the list itself. */
class NotificationListViewModel : ViewModel() {
    val items: MutableList<Notification> = mutableListOf()
    var currentPage = 1
    var hasNextPage = false
    var loaded = false
}

class NotificationFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        if (this::binding.isInitialized) ani.dantotsu.others.scrollToTop(binding.notificationRecyclerView)
    }
    private lateinit var type: NotificationType
    private var getID: Int = -1
    private lateinit var binding: FragmentNotificationsBinding
    private var adapter: GroupieAdapter = GroupieAdapter()
    private val pages: NotificationListViewModel by viewModels()
    private var currentPage: Int
        get() = pages.currentPage
        set(value) { pages.currentPage = value }
    private var hasNextPage: Boolean
        get() = pages.hasNextPage
        set(value) { pages.hasNextPage = value }
    private var countResetCallback: ((NotificationType, Boolean) -> Unit)? = null

    private var isLoadingMore = false

    private val emptyObserver = object : RecyclerView.AdapterDataObserver() {
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
            updateEmptyState()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        arguments?.let {
            getID = it.getInt("id")
            type = it.getSerializableCompat<NotificationType>("type") as NotificationType
        }
        binding.notificationRecyclerView.adapter = adapter
        binding.notificationRecyclerView.layoutManager = LinearLayoutManager(context)
        applyFloatingPillClearance()
        adapter.registerAdapterDataObserver(emptyObserver)

        binding.emptyState.hide()
        if (adapter.itemCount > 0) {
            // view rebuilt over a list this fragment already holds: getList() would append it again
            binding.notificationProgressBar.isVisible = false
        } else if (pages.loaded) {
            adapter.addAll(pages.items.map { NotificationItem(it, type, adapter, ::onClick) })
            updateEmptyState()
            binding.notificationProgressBar.isVisible = false
        } else {
            currentPage = 1
            binding.notificationProgressBar.isVisible = true
            lifecycleScope.launch {
                getList()
                resetCountIfNeeded()
                binding.notificationProgressBar.isVisible = false
            }
        }
        binding.notificationSwipeRefresh.setOnRefreshListener {
            lifecycleScope.launch {
                adapter.clear()
                pages.items.clear()
                pages.loaded = false
                currentPage = 1
                binding.emptyState.hide()
                binding.notificationProgressBar.isVisible = true
                try {
                    resetCountIfNeeded()
                    getList()
                } finally {
                    if (this@NotificationFragment::binding.isInitialized) {
                        binding.notificationProgressBar.isVisible = false
                        binding.notificationSwipeRefresh.isRefreshing = false
                    }
                }
            }
        }
        binding.notificationRecyclerView.addOnScrollListener(object :
            RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (shouldLoadMore()) {
                    isLoadingMore = true
                    binding.notificationRefresh.isVisible = true
                    lifecycleScope.launch {
                        try {
                            getList()
                        } finally {
                            isLoadingMore = false
                            if (this@NotificationFragment::binding.isInitialized) {
                                binding.notificationRefresh.isVisible = false
                            }
                        }
                    }
                }
            }
        })
    }

    override fun onDestroyView() {
        adapter.unregisterAdapterDataObserver(emptyObserver)
        super.onDestroyView()
    }

    private fun applyFloatingPillClearance() {
        (activity as? NotificationActivity)?.let { host ->
            binding.notificationRecyclerView.setBaseline(host.binding.notificationNavBarContainer)
            binding.notificationRefresh.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight + if (host.binding.notificationNavBarContainer.isVisible) 104.toPx else 16.toPx
            }
        }
    }

    private fun updateEmptyState() {
        if (!this::binding.isInitialized) return
        if (adapter.itemCount == 0) {
            val (messageRes, iconRes) = when (type) {
                USER -> R.string.notif_empty_user to R.drawable.ic_round_person_24
                MEDIA -> R.string.notif_empty_media to R.drawable.ic_round_movie_filter_24
                SUBSCRIPTION -> R.string.notif_empty_subs to R.drawable.ic_round_notifications_none_24
                COMMENT -> R.string.notif_empty_comments to R.drawable.ic_round_comment_24
                ONE -> R.string.nothing_here to R.drawable.ic_round_notifications_none_24
            }
            binding.emptyState.showEmpty(messageRes = messageRes, iconRes = iconRes)
        } else {
            binding.emptyState.hide()
        }
    }

    private fun resetCountIfNeeded() {
        if (!::type.isInitialized) {
            val argType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                arguments?.getSerializable("type", NotificationType::class.java)
            } else {
                @Suppress("DEPRECATION")
                arguments?.getSerializable("type") as? NotificationType
            } ?: return
            type = argType
        }
        if (type == ONE) return

        when (type) {
            USER -> PrefManager.setVal(PrefName.UnreadUserNotifications, 0)
            MEDIA -> PrefManager.setVal(PrefName.UnreadMediaNotifications, 0)
            SUBSCRIPTION -> PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 0)
            COMMENT -> PrefManager.setVal(PrefName.UnreadCommentNotifications, 0)
            ONE -> {}
        }

        countResetCallback?.invoke(type, true)
    }

    private suspend fun getList() {
        val list = when (type) {
            ONE -> getNotificationsFiltered(false) { it.id == getID }
            MEDIA -> getNotificationsFiltered(type = true) {
                it.media != null || it.notificationType == ani.dantotsu.connections.anilist.api.NotificationType.MEDIA_DELETION.value
            }

            USER -> getNotificationsFiltered {
                it.media == null && it.notificationType != ani.dantotsu.connections.anilist.api.NotificationType.RELATED_MEDIA_ADDITION.value
            }

            SUBSCRIPTION -> getSubscriptions()
            COMMENT -> getComments()
        }

        // subscriptions and comments are read from prefs and can be deleted there: never cached
        if (list.isNotEmpty() && type != SUBSCRIPTION && type != COMMENT) {
            pages.items.addAll(list)
            pages.loaded = true
        }
        adapter.addAll(list.map { NotificationItem(it, type, adapter, ::onClick) })
        updateEmptyState()
    }

    private suspend fun getNotificationsFiltered(
        reset: Boolean = true,
        type: Boolean? = null,
        filter: (Notification) -> Boolean
    ): List<Notification> {
        // opened cold from a notification: the saved sign-in isn't loaded yet
        if (Anilist.token == null) Anilist.getSavedToken()
        val userId =
            Anilist.userid ?: PrefManager.getVal<String>(PrefName.AnilistUserId).toIntOrNull() ?: 0
        val res = Anilist.query.getNotifications(userId, currentPage, reset, type)?.data?.page
        currentPage = res?.pageInfo?.currentPage?.plus(1) ?: 1
        hasNextPage = res?.pageInfo?.hasNextPage ?: false
        return res?.notifications?.filter(filter) ?: listOf()
    }

    private fun getSubscriptions(): List<Notification> {
        val list = PrefManager.getNullableVal<List<SubscriptionStore>>(
            PrefName.SubscriptionNotificationStore,
            null
        ) ?: listOf()

        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .filter { it.image != null } // to remove old data
            .map {
                Notification(
                    it.type,
                    System.currentTimeMillis().toInt(),
                    commentId = it.mediaId,
                    mediaId = it.mediaId,
                    notificationType = it.type,
                    context = it.title + ": " + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                    image = it.image,
                    banner = it.banner ?: it.image
                )
            }
    }

    private fun getComments(): List<Notification> {
        val list = PrefManager.getNullableVal<List<CommentStore>>(
            PrefName.CommentNotificationStore,
            null
        ) ?: listOf()
        return list
            .sortedByDescending { (it.time / 1000L).toInt() }
            .map {
                Notification(
                    it.type.toString(),
                    System.currentTimeMillis().toInt(),
                    commentId = it.commentId,
                    notificationType = it.type.toString(),
                    mediaId = it.mediaId,
                    context = it.title + "\n" + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                )
            }
    }

    private fun shouldLoadMore(): Boolean {
        val layoutManager =
            (binding.notificationRecyclerView.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
        val adapter = binding.notificationRecyclerView.adapter

        return hasNextPage && !isLoadingMore && !binding.notificationRefresh.isVisible &&
            !binding.notificationProgressBar.isVisible && adapter?.itemCount != 0 &&
            layoutManager >= (adapter!!.itemCount - 2) &&
            !binding.notificationRecyclerView.canScrollVertically(1)
    }

    fun onClick(id: Int, optional: Int?, type: NotificationClickType) {
        val intent = when (type) {
            NotificationClickType.USER -> Intent(
                requireContext(),
                ProfileActivity::class.java
            ).apply {
                putExtra("userId", id)
            }

            NotificationClickType.MEDIA -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("mediaId", id)
            }

            NotificationClickType.ACTIVITY -> Intent(
                requireContext(),
                FeedActivity::class.java
            ).apply {
                putExtra("activityId", id)
            }

            NotificationClickType.COMMENT -> Intent(
                requireContext(),
                MediaDetailsActivity::class.java
            ).apply {
                putExtra("FRAGMENT_TO_LOAD", "COMMENTS")
                putExtra("mediaId", id)
                putExtra("commentId", optional ?: -1)
            }

            NotificationClickType.THREAD -> Intent(
                requireContext(),
                ani.dantotsu.forum.ThreadViewActivity::class.java
            ).apply {
                putExtra("threadId", id)
            }

            NotificationClickType.UNDEFINED -> null
        }

        intent?.let {
            ContextCompat.startActivity(requireContext(), it, null)
        }
    }

    override fun onResume() {
        super.onResume()
        if (this::binding.isInitialized) {
            applyFloatingPillClearance()
            binding.root.requestLayout()
        }
    }

    fun onVisible() {
        resetCountIfNeeded()
    }

    companion object {
        enum class NotificationClickType { USER, MEDIA, ACTIVITY, COMMENT, THREAD, UNDEFINED }
        enum class NotificationType { MEDIA, USER, SUBSCRIPTION, COMMENT, ONE }

        fun newInstance(
            type: NotificationType,
            id: Int = -1,
            countResetCallback: ((NotificationType, Boolean) -> Unit)? = null
        ): NotificationFragment {
            return NotificationFragment().apply {
                this.countResetCallback = countResetCallback
                arguments = Bundle().apply {
                    putSerializable("type", type)
                    putInt("id", id)
                }
            }
        }
    }
}
