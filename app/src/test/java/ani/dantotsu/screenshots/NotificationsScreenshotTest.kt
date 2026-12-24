package ani.dantotsu.screenshots

import com.google.android.material.color.MaterialColors
import androidx.core.view.drawToBitmap
import androidx.core.graphics.get
import com.google.android.material.badge.BadgeDrawable
import ani.dantotsu.others.showBadge
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.databinding.LayoutTrendingBinding
import ani.dantotsu.databinding.FragmentHomeBinding
import android.graphics.drawable.ColorDrawable
import android.widget.FrameLayout
import android.widget.ImageView
import ani.dantotsu.others.showDot
import android.widget.LinearLayout
import android.text.Layout
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.Media
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.api.Thread
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.notifications.comment.CommentNotificationWorker
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationClickType
import ani.dantotsu.profile.notification.NotificationFragment.Companion.NotificationType as Section
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.profile.notification.NotificationItem
import ani.dantotsu.profile.notification.NotificationsPage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.button.MaterialButton
import com.xwray.groupie.GroupieAdapter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** Notifications as a tab of the navigation bar: its sections are segments under the title. */
class NotificationsScreenshotTest : ScreenshotTest() {

    private fun openPage(): Pair<ScreenHostActivity, List<MaterialButton>> {
        PrefManager.setVal(PrefName.CommentsOptInReset, true)
        PrefManager.setVal(PrefName.CommentsEnabled, CommentsOptIn.ON)
        PrefManager.setVal(PrefName.UnreadMediaNotifications, 3)
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 12)
        PrefManager.setVal(PrefName.UnreadCommentNotifications, 128)
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val page = NotificationsPage()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, page).commitNow()
        idle(1000)
        return activity to page.requireView().findViewById<ViewGroup>(R.id.notificationSegments).children
            .map { it as MaterialButton }.toList()
    }

    private fun badge(view: View) = (view.getTag(R.id.number_badge) as? BadgeDrawable)?.takeIf { it.isVisible }

    /** How many pixels of the view's top right quarter have the badge's colour. */
    private fun redRightOfMiddle(view: View): Int {
        val picture = view.drawToBitmap()
        val red = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorError)
        return (view.width / 2 until view.width).sumOf { x -> (0 until view.height / 2).count { y -> picture[x, y] == red } }
    }

    /** Like in the floating pill: icons with what waits there, and the word of the open section. */
    @Test fun sections_are_icons_with_badges_and_the_open_one_is_a_word() {
        val (activity, segments) = openPage()
        assertEquals(listOf(activity.getString(R.string.notif_tab_user), "", "", ""), segments.map { it.text.toString() })
        assertEquals(listOf(null, 3, 12, 128), segments.map { badge(it)?.number })
        segments.drop(1).forEach { assertTrue("the badge is drawn right of the middle", redRightOfMiddle(it) > 50) }
        assertTrue("the open one is the widest", segments.drop(1).all { it.width < segments[0].width && it.width >= 48 * activity.resources.displayMetrics.density })
        shot("notifications/badges")
        segments[3].performClick()
        idle(1500)
        assertEquals(activity.getString(R.string.comments), segments[3].text.toString())
        assertEquals("opened, so nothing waits there", null, badge(segments[3]))
        assertEquals("only slid past, so still unread", listOf(3, 12), segments.slice(1..2).map { badge(it)?.number })
        assertTrue("the room moves along", segments[3].width > segments[0].width)
        val word = Layout.getDesiredWidth(segments[3].text, segments[3].paint)
        assertTrue("the word fits", word <= segments[3].width)
        shot("notifications/badges_comments")
    }

    @Test @Config(qualifiers = "+night", fontScale = LARGE_FONT)
    fun badges_in_the_dark_with_large_text() {
        val (_, segments) = openPage()
        segments[3].performClick()
        idle(1500)
        val word = Layout.getDesiredWidth(segments[3].text, segments[3].paint)
        assertTrue("the word fits", word <= segments[3].width)
        shot("notifications/badges_dark_large")
    }

    /** The bell on Home, the button beside the search and the floating pill share one badge. */
    @Test fun every_badge_looks_the_same() = drawBadges("notifications/badge_places")

    @Test @Config(qualifiers = "+night")
    fun every_badge_looks_the_same_in_the_dark() = drawBadges("notifications/badge_places_dark")

    private fun drawBadges(name: String) {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 160, 40, 0) }
        activity.setContentView(column)
        val bells = LinearLayout(activity)
        column.addView(bells)
        for (count in listOf(3, 12, 128)) {
            val home = FragmentHomeBinding.inflate(activity.layoutInflater).homeUserAvatarFrame
            (home.parent as ViewGroup).removeView(home)
            bells.addView(home, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = 60 })
            home.showBadge(count, iconDp = 24)
        }
        val header = FrameLayout(activity)
        val trending = LayoutTrendingBinding.inflate(activity.layoutInflater, header)
        trending.titleContainer.visibility = View.VISIBLE
        trending.userAvatar.imageTintList = null
        trending.userAvatar.setImageDrawable(ColorDrawable(0xFFB08968.toInt()))
        trending.userAvatar.scaleType = ImageView.ScaleType.FIT_XY
        trending.userAvatarFrame.showDot(true, iconDp = 38)
        column.addView(header, LinearLayout.LayoutParams(-1, 700))
        val pill = ExpressiveTabPill(activity)
        column.addView(pill, LinearLayout.LayoutParams(-2, -2).apply { topMargin = 60 })
        pill.setTabs(
            listOf(R.drawable.ic_round_person_24, R.drawable.ic_round_movie_filter_24, R.drawable.ic_round_notifications_active_24, R.drawable.ic_round_comment_24)
                .map { ExpressiveTabPill.TabSpec(it, "User") },
            initialIndex = 0,
        )
        listOf(0, 3, 12, 128).forEachIndexed { i, count -> pill.setBadge(i, count) }
        idle(1000)
        shot(name)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /** One of each kind AniList and the app send, with made-up people and titles. */
    private fun oneOfEach(): List<Notification> {
        val now = (System.currentTimeMillis() / 1000L).toInt()
        val people = listOf("Mochi", "a_very_long_user_name_with_no_end", "Kumo")
        val titles = listOf("Frieren: Beyond Journey's End", "That Time I Got Reincarnated as a Slime Season 3 Part 2 Digest Episodes", "Akira")
        return NotificationType.entries.mapIndexed { i, kind ->
            val title = titles[i % titles.size]
            Notification(
                typename = kind.value, id = i, notificationType = kind.value, createdAt = now - i * i * 1800,
                userId = 7, activityId = 5, commentId = 9, mediaId = 21, episode = 12,
                user = User(id = 7, name = people[i % people.size]),
                media = json.decodeFromString<Media>("""{"id":21,"title":{"english":"$title","romaji":"$title","userPreferred":"$title"}}"""),
                thread = Thread(id = 3),
                reason = "The episode count was corrected.",
                deletedMediaTitle = title, deletedMediaTitles = listOf("Old entry", "Another old entry"),
                context = when (kind) {
                    NotificationType.COMMENT_REPLY -> "New Comment Reply\nMochi replied to your comment in $title"
                    NotificationType.COMMENT_WARNING -> "You received a warning\nBe more thoughtful with your comments"
                    else -> "$title\nEpisode 12 just got released"
                },
            )
        }
    }

    private fun coloured(kind: NotificationType): String {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        return ActivityItemBuilder.buildContent(context, oneOfEach().first { it.notificationType == kind.value }).highlight.orEmpty()
    }

    /** "Frieren: Beyond Journey's End" was coloured only up to its colon. */
    @Test fun the_whole_title_or_name_is_coloured() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val now = (System.currentTimeMillis() / 1000L).toInt()
        val alert = Notification("SUBSCRIPTION", 1, notificationType = "SUBSCRIPTION", createdAt = now,
            context = "Frieren: Beyond Journey's End\nEpisode 12 just got released")
        assertEquals("Frieren: Beyond Journey's End", ActivityItemBuilder.buildContent(context, alert).highlight)
        assertEquals("Mochi", coloured(NotificationType.COMMENT_REPLY))
        assertEquals("You received a warning", coloured(NotificationType.COMMENT_WARNING))
    }

    @Test @Config(qualifiers = "+night", fontScale = LARGE_FONT)
    fun every_kind_in_the_dark_with_large_text() = drawEveryKind("notifications/every_kind_dark_large")

    @Test @Config(qualifiers = "+night")
    fun every_kind_in_the_dark() = drawEveryKind("notifications/every_kind_dark")

    private fun drawEveryKind(name: String) {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val list = RecyclerView(activity).apply { layoutManager = LinearLayoutManager(activity) }
        activity.setContentView(list)
        val rows = GroupieAdapter()
        rows.addAll(oneOfEach().map { NotificationItem(it, Section.USER, rows) { _, _, _ -> } })
        list.adapter = rows
        idle(1000)
        shotPages(list, name)
    }

    @Test fun every_kind_says_what_happened_and_opens_the_right_thing() {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val list = RecyclerView(activity).apply { layoutManager = LinearLayoutManager(activity) }
        activity.setContentView(list)
        val opened = mutableListOf<NotificationClickType>()
        val rows = GroupieAdapter()
        val all = oneOfEach()
        rows.addAll(all.map { n -> NotificationItem(n, Section.USER, rows) { _, _, type -> opened += type } })
        list.adapter = rows
        idle(1000)
        shotPages(list, "notifications/every_kind")
        all.forEachIndexed { i, n ->
            list.scrollToPosition(i)
            idle(200)
            val row = list.findViewHolderForAdapterPosition(i)!!.itemView
            val text = row.findViewById<TextView>(R.id.notificationText).text.toString()
            assertTrue("${n.notificationType}: $text", text.isNotBlank() && "null" !in text && "%" !in text)
            opened.clear()
            row.findViewById<View>(R.id.notificationCard).performClick()
            val expected = when {
                n.notificationType.startsWith("THREAD") -> NotificationClickType.THREAD
                n.notificationType.startsWith("ACTIVITY") -> NotificationClickType.ACTIVITY
                n.notificationType.startsWith("FOLLOW") -> NotificationClickType.USER
                n.notificationType.startsWith("COMMENT") -> NotificationClickType.COMMENT
                n.notificationType == "MEDIA_DELETION" || n.notificationType == "DANTOTSU_UPDATE" -> null
                else -> NotificationClickType.MEDIA
            }
            assertEquals(n.notificationType, listOfNotNull(expected), opened)
        }
    }

    @Test fun comments_and_subscriptions_are_listed() {
        PrefManager.setVal(PrefName.CommentsOptInReset, true)
        PrefManager.setVal(PrefName.CommentsEnabled, CommentsOptIn.ON)
        PrefManager.setVal(PrefName.UnreadCommentNotifications, 2)
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 1)
        PrefManager.setVal(PrefName.CommentNotificationStore, listOf(
            CommentStore("New Comment Reply", "Mochi replied to your comment in Frieren: Beyond Journey's End", CommentNotificationWorker.NotificationType.COMMENT_REPLY, 154587, 1),
            CommentStore("New Comment Reply", "Kumo replied to your comment in Akira", CommentNotificationWorker.NotificationType.COMMENT_REPLY, 47, 2),
        ))
        PrefManager.setVal(PrefName.SubscriptionNotificationStore, listOf(
            SubscriptionStore("Frieren: Beyond Journey's End", "Episode 12 just got released", 154587, image = "", banner = ""),
        ))
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val page = NotificationsPage()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, page).commitNow()
        idle(1000)
        val segments = page.requireView().findViewById<ViewGroup>(R.id.notificationSegments)
        listOf(2 to 1, 3 to 2).forEach { (section, count) ->
            segments.getChildAt(section).performClick()
            idle(1500)
            shot("notifications/section_$section")
            val list = page.childFragmentManager.findFragmentByTag("f$section")!!.requireView()
                .findViewById<RecyclerView>(R.id.notificationRecyclerView)
            assertEquals(count, list.adapter!!.itemCount)
        }
        val label = (segments.getChildAt(3) as MaterialButton).text.toString()
        assertEquals("opened, so nothing is unread", activity.getString(R.string.comments), label)
    }
}
