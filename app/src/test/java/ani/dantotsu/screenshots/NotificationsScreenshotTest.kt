package ani.dantotsu.screenshots

import android.view.ViewGroup
import androidx.core.view.children
import ani.dantotsu.R
import ani.dantotsu.profile.notification.NotificationsPage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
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
}
