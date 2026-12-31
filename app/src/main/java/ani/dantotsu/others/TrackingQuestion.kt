package ani.dantotsu.others

import androidx.annotation.StringRes
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemTrackingQuestionBinding
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.toast

/**
 * Asks once per title whether what is finished goes to the list, on a card that leaves the rest usable.
 * It stays until there is an answer, and nothing is saved before.
 */
class TrackingQuestion(
    private val card: ItemTrackingQuestionBinding,
    private val mediaId: Int,
    @StringRes question: Int,
    private val onAnswer: () -> Unit = {},
) {
    /** What yes does; it also outlives a trip to the small window. */
    private var onYes: (() -> Unit)? = null

    val isOpen get() = card.root.isVisible && card.root.isEnabled

    init {
        card.trackingQuestionText.setText(question)
        card.trackingQuestionYes.setOnClickListener { answer(true) }
        card.trackingQuestionNo.setOnClickListener { answer(false) }
    }

    /** Asked again while it is open, only what yes does is new. */
    fun ask(onYes: () -> Unit) {
        this.onYes = onYes
        val view = card.root
        if (isOpen) return
        view.isEnabled = true
        view.animate().cancel()
        view.isVisible = true
        view.alpha = 0f
        view.translationY = -view.resources.displayMetrics.density * 24
        view.animate().alpha(1f).translationY(0f).setDuration(250L).withEndAction(null).start()
    }

    /** Takes the card away without an answer; [askAgain] brings it back. */
    fun hide() {
        val view = card.root
        view.isEnabled = false // on its way out
        view.animate().cancel()
        view.animate().alpha(0f).setDuration(150L).withEndAction { view.isVisible = false }.start()
    }

    fun askAgain() {
        onYes?.let(::ask)
    }

    private fun answer(save: Boolean) {
        val yes = onYes ?: return
        onYes = null
        hide()
        remember(mediaId, save)
        onAnswer()
        if (save) yes()
    }

    companion object {
        fun remember(mediaId: Int, save: Boolean) {
            PrefManager.setCustomVal("${mediaId}_progressDialog", false)
            PrefManager.setCustomVal("${mediaId}_save_progress", save)
            if (!save) toast(R.string.reset_auto_update)
        }
    }
}
