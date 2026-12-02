package ani.dantotsu.profile.activity

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.Lifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ActivityNotificationBinding
import ani.dantotsu.forum.ForumFragment
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager

class FeedActivity : AppCompatActivity() {
    lateinit var binding: ActivityNotificationBinding
    private var singleActivityId: Int = -1
    private var selected: Int = 0
    lateinit var navBar: ExpressiveTabPill

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        if (Anilist.token == null) Anilist.getSavedToken()
        selected = savedInstanceState?.getInt(STATE_SELECTED_TAB) ?: 0
        binding = ActivityNotificationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.notificationTitle.text = getString(R.string.activities)
        navBar = binding.notificationNavBar

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val topInset = if (bars.top > 0) bars.top else statusBarHeight
            val bottomInset = if (bars.bottom > 0) bars.bottom else navBarHeight
            binding.notificationHeader.updatePadding(
                left = bars.left,
                top = topInset,
                right = bars.right,
            )
            binding.notificationNavBarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = bottomInset
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        val tabs = listOf(
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_person_24, getString(R.string.following)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_globe_24, getString(R.string.global)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_comment_24, getString(R.string.forum)),
        )
        selected = selected.coerceIn(0, tabs.lastIndex)
        navBar.setTabs(tabs, initialIndex = selected)

        binding.notificationBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        val getOne = intent.getIntExtra("activityId", -1)
        singleActivityId = getOne
        if (getOne != -1) {
            binding.notificationNavBarContainer.isVisible = false
            selected = 0
        }
        binding.notificationActionSecondary.setOnClickListener {
            (supportFragmentManager.findFragmentByTag("f2") as? ForumFragment)?.openSearch()
        }
        binding.notificationActionPrimary.setOnClickListener {
            if (selected == 2) {
                (supportFragmentManager.findFragmentByTag("f2") as? ForumFragment)?.openCreateThread()
            } else {
                (supportFragmentManager.findFragmentByTag("f$selected") as? ActivityFragment)
                    ?.openCreateActivity()
            }
        }
        syncTopBarActions()

        val pager = binding.notificationViewPager
        pager.isUserInputEnabled = false
        pager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle, getOne)
        pager.offscreenPageLimit = 2
        pager.setCurrentItem(selected, false)

        navBar.onTabSelected = { newIndex ->
            selected = newIndex
            syncTopBarActions()
            pager.setCurrentItem(selected, false)
            if (animatorsEnabled(this)) {
                pager.animate().cancel()
                pager.alpha = 0.86f
                pager.translationY = 6f * resources.displayMetrics.density
                pager.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(160L)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            }
        }
        navBar.onTabReselected = { index ->
            (supportFragmentManager.findFragmentByTag("f$index") as? TabScrollable)?.scrollToTop()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_TAB, selected)
    }

    override fun onResume() {
        super.onResume()
        navBar.setSelectedIndex(selected, animate = false)
        syncTopBarActions()
    }

    private fun syncTopBarActions() {
        val allowActions = singleActivityId == -1
        binding.notificationActionSecondary.isVisible = allowActions && selected == 2
        binding.notificationActionPrimary.isVisible = allowActions && Anilist.token != null
        val primaryLabel = getString(
            if (selected == 2) R.string.create_thread else R.string.create_new_activity
        )
        binding.notificationActionPrimary.contentDescription = primaryLabel
        binding.notificationActionPrimary.tooltipText = primaryLabel
    }

    private companion object {
        const val STATE_SELECTED_TAB = "selectedTab"
    }

    private class ViewPagerAdapter(
        fragmentManager: FragmentManager,
        lifecycle: Lifecycle,
        private val activityId: Int
    ) : FragmentStateAdapter(fragmentManager, lifecycle) {
        override fun getItemCount(): Int = if (activityId != -1) 1 else 3

        override fun createFragment(position: Int): Fragment {
            return when (position) {
                0 -> ActivityFragment.newInstance(
                    if (activityId != -1) ActivityType.ONE else ActivityType.USER,
                    userId = if (activityId != -1) null else Anilist.userid,
                    activityId = activityId
                )

                1 -> ActivityFragment.newInstance(ActivityType.GLOBAL, userId = Anilist.userid)
                else -> ForumFragment.newInstance(embedded = true)
            }
        }
    }
}
