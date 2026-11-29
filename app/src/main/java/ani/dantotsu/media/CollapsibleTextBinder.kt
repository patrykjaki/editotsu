package ani.dantotsu.media

import android.animation.ObjectAnimator
import android.text.TextUtils
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.isVisible
import ani.dantotsu.R

/**
 * Shared "Show more / Show less" collapsible text binder for AniList prose
 * (media synopsis, character bio, staff bio).
 */
object CollapsibleTextBinder {

    const val DEFAULT_COLLAPSED_LINES = 5
    private const val ANIMATED_EXPAND_CAP = 80

    fun bind(
        textView: TextView,
        toggleView: TextView,
        collapsedLines: Int = DEFAULT_COLLAPSED_LINES,
        initialExpanded: Boolean = false,
        onExpandedChanged: ((Boolean) -> Unit)? = null,
    ) {
        val context = toggleView.context
        var expanded = initialExpanded
        var activeAnimator: ObjectAnimator? = null

        fun updateToggleUi() {
            toggleView.text = context.getString(
                if (expanded) R.string.theme_show_less else R.string.show_more
            )
            toggleView.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0,
                0,
                if (expanded) R.drawable.ic_round_arrow_drop_up_24 else R.drawable.ic_round_arrow_drop_down_24,
                0,
            )
        }

        if (expanded) {
            textView.maxLines = Int.MAX_VALUE
            textView.ellipsize = null
        } else {
            textView.maxLines = collapsedLines
            textView.ellipsize = TextUtils.TruncateAt.END
        }
        updateToggleUi()
        toggleView.isVisible = expanded

        textView.post {
            if (!textView.isAttachedToWindow) return@post
            val layout = textView.layout ?: return@post
            val lineCount = layout.lineCount
            if (lineCount == 0) {
                toggleView.isVisible = false
                return@post
            }
            val lastLine = (lineCount - 1).coerceAtMost(collapsedLines - 1)
            val truncated = lineCount > collapsedLines ||
                layout.getEllipsisCount(lastLine) > 0 ||
                layout.getLineEnd(lastLine) < textView.text.length
            toggleView.isVisible = expanded || truncated
        }

        toggleView.setOnClickListener {
            activeAnimator?.cancel()
            expanded = !expanded
            onExpandedChanged?.invoke(expanded)
            updateToggleUi()
            if (expanded) {
                val startLines = textView.maxLines.coerceIn(collapsedLines, ANIMATED_EXPAND_CAP)
                activeAnimator = ObjectAnimator.ofInt(textView, "maxLines", startLines, ANIMATED_EXPAND_CAP).apply {
                    duration = 350
                    doOnEnd {
                        if (expanded) {
                            textView.maxLines = Int.MAX_VALUE
                            textView.ellipsize = null
                        }
                    }
                    start()
                }
            } else {
                val currentLines = textView.lineCount.coerceIn(collapsedLines + 1, ANIMATED_EXPAND_CAP)
                textView.ellipsize = TextUtils.TruncateAt.END
                activeAnimator = ObjectAnimator.ofInt(textView, "maxLines", currentLines, collapsedLines).apply {
                    duration = 250
                    start()
                }
            }
        }
    }
}
