package ani.dantotsu.screenshots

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

    @Test fun unread_counts_stand_after_the_names() {
        PrefManager.setVal(PrefName.UnreadMediaNotifications, 3)
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 12)
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val page = NotificationsPage()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, page).commitNow()
        idle(1000)
        val labels = page.requireView().findViewById<ViewGroup>(R.id.notificationSegments).children
            .map { (it as MaterialButton).text.toString() }.toList()
        assertEquals("${activity.getString(R.string.media)} 3", labels[1])
        assertEquals("${activity.getString(R.string.notif_tab_subs)} 12", labels[2])
        shot("notifications/unread")
    }

    /** "Comments" filled its quarter of the row from edge to edge while "User" had room to spare. */
    @Test fun four_sections_have_the_same_room_around_their_names() {
        PrefManager.setVal(PrefName.CommentsOptInReset, true)
        PrefManager.setVal(PrefName.CommentsEnabled, CommentsOptIn.ON)
        listOf(PrefName.UnreadUserNotifications, PrefName.UnreadMediaNotifications, PrefName.UnreadCommentNotifications)
            .forEach { PrefManager.setVal(it, 3) }
        PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 12)
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val page = NotificationsPage()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, page).commitNow()
        idle(1000)
        val segments = page.requireView().findViewById<ViewGroup>(R.id.notificationSegments).children
            .map { it as MaterialButton }.toList()
        assertEquals(4, segments.size)
        val density = activity.resources.displayMetrics.density
        val room = segments.map { (it.width - Layout.getDesiredWidth(it.text, it.paint)) / density }
        assertEquals("one text size", 1, segments.map { it.textSize }.distinct().size)
        assertTrue("$room", room.max() - room.min() < 2f && room.min() >= 12f)
        shot("notifications/four")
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
