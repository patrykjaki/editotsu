package ani.dantotsu.profile.notification

import androidx.fragment.app.Fragment
import ani.dantotsu.R
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.PageActivity
import ani.dantotsu.profile.SectionsPage
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class NotificationActivity : PageActivity(::NotificationsPage)

class NotificationsPage : SectionsPage(R.string.notifications) {

    private class Kind(val type: NotificationType, val icon: Int, val label: Int, val unread: PrefName)

    private val kinds = listOfNotNull(
        Kind(NotificationType.USER, R.drawable.ic_round_person_24, R.string.notif_tab_user, PrefName.UnreadUserNotifications),
        Kind(NotificationType.MEDIA, R.drawable.ic_round_movie_filter_24, R.string.media, PrefName.UnreadMediaNotifications),
        Kind(
            NotificationType.SUBSCRIPTION, R.drawable.ic_round_notifications_active_24, R.string.notif_tab_subs,
            PrefName.UnreadSubscriptionNotifications,
        ),
        Kind(NotificationType.COMMENT, R.drawable.ic_round_comment_24, R.string.comments, PrefName.UnreadCommentNotifications)
            .takeIf { CommentsOptIn.isEnabled() },
    )

    override val sections by lazy { kinds.map { ExpressiveTabPill.TabSpec(it.icon, getString(it.label)) } }

    override fun newSection(position: Int): Fragment =
        if (onlyId != -1) NotificationFragment.newInstance(NotificationType.ONE, onlyId)
        else NotificationFragment.newInstance(kinds[position].type)

    override val swipes = true
    override val iconSegments = true

    override fun onSelected(position: Int) {
        (section(position) as? NotificationFragment)?.onVisible()
    }

    override fun onResume() {
        super.onResume()
        showCounts()
    }

    private fun showCounts() {
        if (onlyId == -1) kinds.forEachIndexed { i, kind -> setBadge(i, PrefManager.getVal(kind.unread, 0)) }
    }

    fun isOpen(section: Fragment) = section === section()

    /** A section was opened, so it has nothing unread any more. */
    fun onSeen() {
        showCounts()
        Anilist.unreadNotificationCount =
            PrefManager.getVal(PrefName.UnreadSubscriptionNotifications, 0) + PrefManager.getVal(PrefName.UnreadCommentNotifications, 0)
        bottomBarOrNull?.refreshAccount()
    }
}
