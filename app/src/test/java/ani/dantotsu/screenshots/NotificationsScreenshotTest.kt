package ani.dantotsu.screenshots

import android.text.Layout
import android.view.ViewGroup
import androidx.core.view.children
import ani.dantotsu.R
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.profile.notification.NotificationsPage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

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
}
