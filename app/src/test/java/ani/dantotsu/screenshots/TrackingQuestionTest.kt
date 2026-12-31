package ani.dantotsu.screenshots

import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.FrameLayout
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemTrackingQuestionBinding
import ani.dantotsu.others.TrackingQuestion
import ani.dantotsu.settings.saving.PrefManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** The "update your list?" card of the player and the reader, over a white manga page. */
class TrackingQuestionTest : ScreenshotTest() {
    private fun card(): Pair<FrameLayout, ItemTrackingQuestionBinding> {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val frame = FrameLayout(activity).apply { setBackgroundColor(Color.WHITE) }
        val card = ItemTrackingQuestionBinding.inflate(LayoutInflater.from(activity), frame, false)
        frame.addView(card.root, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ).apply { setMargins(42, 200, 42, 0) })
        activity.setContentView(frame)
        return frame to card
    }

    @Test fun yesSavesTheLatestChapterAndIsNotAskedAgain() {
        val (_, card) = card()
        val saved = mutableListOf<String>()
        val question = TrackingQuestion(card, 987001, R.string.auto_update_reader)
        question.ask { saved += "1" }
        question.ask { saved += "2" }
        assertTrue(saved.isEmpty())
        card.trackingQuestionYes.performClick()
        card.trackingQuestionYes.performClick()
        assertEquals(listOf("2"), saved)
        assertFalse(PrefManager.getCustomVal("987001_progressDialog", true))
        assertTrue(PrefManager.getCustomVal("987001_save_progress", false))
    }

    @Test fun noSavesNothing() {
        val (_, card) = card()
        var saved = false
        TrackingQuestion(card, 987002, R.string.auto_update_reader).ask { saved = true }
        card.trackingQuestionNo.performClick()
        assertFalse(saved)
        assertFalse(PrefManager.getCustomVal("987002_save_progress", true))
    }

    private fun picture(name: String) {
        val (frame, card) = card()
        TrackingQuestion(card, 987003, R.string.auto_update_reader).ask {}
        card.root.animate().cancel()
        card.root.alpha = 1f
        card.root.translationY = 0f
        shot(frame, "tracking_question/$name")
    }

    @Test fun portrait() = picture("portrait")

    @Test @Config(qualifiers = "w320dp-h640dp-440dpi", fontScale = 1.3f)
    fun narrow_largeFont() = picture("narrow_font130")
}
