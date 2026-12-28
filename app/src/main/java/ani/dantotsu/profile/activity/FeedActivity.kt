package ani.dantotsu.profile.activity

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.forum.ForumFragment
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.NavTab
import ani.dantotsu.others.PageActivity
import ani.dantotsu.profile.SectionsPage
import ani.dantotsu.profile.activity.ActivityFragment.Companion.ActivityType

class FeedActivity : PageActivity(::FeedPage)

class FeedPage : SectionsPage(NavTab.FEED.label) {

    override val rememberAs = "lastFeedSection"

    override val sections by lazy {
        listOf(
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_person_24, getString(R.string.following)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_globe_24, getString(R.string.global)),
            ExpressiveTabPill.TabSpec(R.drawable.ic_round_comment_24, getString(R.string.forum)),
        )
    }

    override fun newSection(position: Int): Fragment = when {
        onlyId != -1 -> ActivityFragment.newInstance(ActivityType.ONE, userId = null, activityId = onlyId)
        position == 0 -> ActivityFragment.newInstance(ActivityType.USER, userId = Anilist.userid, activityId = -1)
        position == 1 -> ActivityFragment.newInstance(ActivityType.GLOBAL, userId = Anilist.userid)
        else -> ForumFragment.newInstance(embedded = true)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (Anilist.token == null) Anilist.getSavedToken()
        super.onViewCreated(view, savedInstanceState)
        binding.notificationViewPager.offscreenPageLimit = 2
        binding.notificationActionSecondary.setOnClickListener { (section() as? ForumFragment)?.openSearch() }
        binding.notificationActionPrimary.setOnClickListener {
            when (val shown = section()) {
                is ForumFragment -> shown.openCreateThread()
                is ActivityFragment -> shown.openCreateActivity()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        onSelected(selected)
    }

    override fun onSelected(position: Int) {
        val forum = position == 2
        binding.notificationActionSecondary.isVisible = onlyId == -1 && forum
        binding.notificationActionPrimary.isVisible = onlyId == -1 && Anilist.token != null
        val label = getString(if (forum) R.string.create_thread else R.string.create_new_activity)
        binding.notificationActionPrimary.contentDescription = label
        binding.notificationActionPrimary.tooltipText = label
    }
}
