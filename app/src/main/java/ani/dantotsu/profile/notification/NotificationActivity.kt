package ani.dantotsu.profile.notification

import android.os.Bundle
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.databinding.ActivityNotificationBinding
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.COMMENT
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.MEDIA
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.ONE
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.SUBSCRIPTION
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType.USER
import ani.dantotsu.profile.notification.NotificationFragment.Companion.newInstance
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager

class NotificationActivity : AppCompatActivity() {
    lateinit var binding: ActivityNotificationBinding
    private var selected: Int = 0
    lateinit var navBar: ExpressiveTabPill
    private val commentsEnabled = CommentsOptIn.isEnabled()
    private var userCount: Int = 0
    private var mediaCount: Int = 0
    private var subsCount: Int = 0
    private var commentCount: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (savedInstanceState != null) {
            selected = savedInstanceState.getInt(STATE_SELECTED_TAB, 0)
        }
        binding = ActivityNotificationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.notificationTitle.text = getString(R.string.notifications)

        navBar = binding.notificationNavBar

        binding.fitSystemBars()

        updateCounts()

        val tabs = mutableListOf(
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_person_24, getString(R.string.notif_tab_user)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_movie_filter_24, getString(R.string.media)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_notifications_active_24, getString(R.string.notif_tab_subs)),
        )
        if (commentsEnabled) {
            tabs.add(ExpressiveTabPill.TabSpec(R.drawable.ic_round_comment_24, getString(R.string.comments)))
        }
        selected = selected.coerceIn(0, tabs.lastIndex)
        navBar.setTabs(tabs, initialIndex = selected)
        applyBadges()

        binding.notificationBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        val getOne = intent.getIntExtra("activityId", -1)
        if (getOne != -1) {
            binding.notificationNavBarContainer.isVisible = false
            selected = 0
        }
        binding.notificationViewPager.adapter =
            ViewPagerAdapter(supportFragmentManager, lifecycle, getOne, commentsEnabled) { type, reset ->
                if (reset) {
                    when (type) {
                        USER -> {
                            userCount = 0
                            navBar.setBadge(0, 0)
                        }

                        MEDIA -> {
                            mediaCount = 0
                            navBar.setBadge(1, 0)
                        }

                        SUBSCRIPTION -> {
                            subsCount = 0
                            navBar.setBadge(2, 0)
                        }

                        COMMENT -> {
                            commentCount = 0
                            if (commentsEnabled) navBar.setBadge(3, 0)
                        }

                        ONE -> {}
                    }
                    saveCounts()
                }
            }
        binding.notificationViewPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    super.onPageSelected(position)
                    fragments[position]?.onVisible()
                    if (position != selected) {
                        selected = position
                        navBar.setSelectedIndex(position, animate = true)
                    }
                }
            }
        )
        binding.notificationViewPager.setCurrentItem(selected, false)
        navBar.onTabSelected = { newIndex ->
            selected = newIndex
            binding.notificationViewPager.setCurrentItem(selected, true)
        }
        navBar.onTabReselected = { index ->
            (fragments[index] as? TabScrollable)?.scrollToTop()
        }
    }

    private fun applyBadges() {
        navBar.setBadge(0, userCount)
        navBar.setBadge(1, mediaCount)
        navBar.setBadge(2, subsCount)
        if (commentsEnabled) navBar.setBadge(3, commentCount)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_TAB, selected)
    }

    private fun updateCounts() {
        userCount = PrefManager.getVal(PrefName.UnreadUserNotifications, 0)
        mediaCount = PrefManager.getVal(PrefName.UnreadMediaNotifications, 0)
        subsCount = PrefManager.getVal(PrefName.UnreadSubscriptionNotifications, 0)
        commentCount = PrefManager.getVal(PrefName.UnreadCommentNotifications, 0)
    }

    private fun saveCounts() {
        PrefManager.setVal(PrefName.UnreadUserNotifications, userCount)
        PrefManager.setVal(PrefName.UnreadMediaNotifications, mediaCount)
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, subsCount)
        PrefManager.setVal(PrefName.UnreadCommentNotifications, commentCount)
        Anilist.unreadNotificationCount = subsCount + commentCount
    }

    override fun onResume() {
        super.onResume()
        if (this::navBar.isInitialized) {
            updateCounts()
            applyBadges()
            navBar.setSelectedIndex(selected, animate = false)
        }
    }

    val fragments = mutableMapOf<Int, NotificationFragment>()

    private inner class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        val id: Int = -1,
        val commentsEnabled: Boolean,
        private val countResetCallback: (NotificationFragment.Companion.NotificationType, Boolean) -> Unit
    ) : FragmentStateAdapter(fragmentManager, lifecycle) {
        override fun getItemCount(): Int = if (id != -1) 1 else if (commentsEnabled) 4 else 3

        override fun createFragment(position: Int): Fragment {
            val fragment = when (position) {
                0 -> newInstance(if (id != -1) ONE else USER, id, countResetCallback)
                1 -> newInstance(MEDIA, countResetCallback = countResetCallback)
                2 -> newInstance(SUBSCRIPTION, countResetCallback = countResetCallback)
                3 -> newInstance(COMMENT, countResetCallback = countResetCallback)
                else -> newInstance(MEDIA, countResetCallback = countResetCallback)
            }
            fragments[position] = fragment
            return fragment
        }
    }

    companion object {
        private const val STATE_SELECTED_TAB = "selectedTab"
    }
}

/** Header below the status bar, tab pill above the navigation bar; Notifications and Activities share it. */
fun ActivityNotificationBinding.fitSystemBars() {
    ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val topInset = if (bars.top > 0) bars.top else statusBarHeight
        val bottomInset = if (bars.bottom > 0) bars.bottom else navBarHeight
        notificationHeader.updatePadding(
            left = bars.left,
            top = topInset,
            right = bars.right,
        )
        notificationNavBarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = bottomInset
        }
        insets
    }
    ViewCompat.requestApplyInsets(root)
}
