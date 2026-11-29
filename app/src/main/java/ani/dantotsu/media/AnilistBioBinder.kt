package ani.dantotsu.media

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.databinding.ItemMediaInfoRowBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.openOrCopyAnilistLink
import ani.dantotsu.others.SpoilerPlugin
import ani.dantotsu.px
import io.noties.markwon.Markwon
import java.io.Serializable

/**
 * Shared renderer for AniList character & staff descriptions:
 * - leading `__Field:__ value` pairs + structured API fields in the Dantotsu info-table style (`item_media_info_row.xml`),
 * - Markwon markdown with native AniList spoilers (`~!...!~` / `~!{label}...!~`) and working links,
 * - collapsed long prose with an animated "Show more" / "Show less" toggle.
 */
object AnilistBioBinder {

    private const val COLLAPSED_LINES = 5
    private const val ANIMATED_EXPAND_CAP = 80

    fun bind(
        activity: Activity,
        factsContainer: LinearLayout,
        descHeading: View?,
        descView: TextView,
        toggleView: TextView,
        bio: ParsedBio,
        initialExpanded: Boolean = false,
        onExpandedChanged: ((Boolean) -> Unit)? = null,
    ) {
        val markwon = buildMarkwon(activity, userInputContent = false, anilist = true)
        val inflater = LayoutInflater.from(activity)

        factsContainer.removeAllViews()
        if (bio.facts.isEmpty()) {
            factsContainer.isVisible = false
        } else {
            factsContainer.isVisible = true
            val rowVertPad = 2f.px
            bio.facts.forEach { fact ->
                val row = ItemMediaInfoRowBinding.inflate(inflater, factsContainer, false)
                row.root.setPadding(0, rowVertPad, 0, rowVertPad)
                row.infoRowLabel.text = fact.label
                if (AnilistBioParser.containsRichMarkup(fact.value)) {
                    setMarkdownWithLinks(activity, markwon, row.infoRowValue, fact.value)
                } else {
                    row.infoRowValue.text = fact.value
                }
                factsContainer.addView(row.root)
            }
        }

        if (bio.body.isBlank()) {
            descHeading?.isVisible = false
            descView.isVisible = false
            toggleView.isVisible = false
            return
        }

        descHeading?.isVisible = true
        descView.isVisible = true
        setMarkdownWithLinks(activity, markwon, descView, bio.body)

        var expanded = initialExpanded
        var activeAnimator: ObjectAnimator? = null

        fun updateToggleUi() {
            toggleView.text = activity.getString(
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
            descView.maxLines = Int.MAX_VALUE
            descView.ellipsize = null
        } else {
            descView.maxLines = COLLAPSED_LINES
            descView.ellipsize = TextUtils.TruncateAt.END
        }
        updateToggleUi()
        toggleView.isVisible = expanded

        descView.post {
            if (!descView.isAttachedToWindow) return@post
            val layout = descView.layout ?: return@post
            val lineCount = layout.lineCount
            if (lineCount == 0) {
                toggleView.isVisible = false
                return@post
            }
            val lastLine = (lineCount - 1).coerceAtMost(COLLAPSED_LINES - 1)
            val truncated = lineCount > COLLAPSED_LINES ||
                layout.getEllipsisCount(lastLine) > 0 ||
                layout.getLineEnd(lastLine) < descView.text.length
            toggleView.isVisible = expanded || truncated
        }

        toggleView.setOnClickListener {
            activeAnimator?.cancel()
            expanded = !expanded
            onExpandedChanged?.invoke(expanded)
            updateToggleUi()
            if (expanded) {
                val startLines = descView.maxLines.coerceIn(COLLAPSED_LINES, ANIMATED_EXPAND_CAP)
                activeAnimator = ObjectAnimator.ofInt(descView, "maxLines", startLines, ANIMATED_EXPAND_CAP).apply {
                    duration = 350
                    doOnEnd {
                        if (expanded) {
                            descView.maxLines = Int.MAX_VALUE
                            descView.ellipsize = null
                        }
                    }
                    start()
                }
            } else {
                val currentLines = descView.lineCount.coerceIn(COLLAPSED_LINES + 1, ANIMATED_EXPAND_CAP)
                descView.ellipsize = TextUtils.TruncateAt.END
                activeAnimator = ObjectAnimator.ofInt(descView, "maxLines", currentLines, COLLAPSED_LINES).apply {
                    duration = 250
                    start()
                }
            }
        }
    }

    private fun setMarkdownWithLinks(
        activity: Activity,
        markwon: Markwon,
        textView: TextView,
        markdown: String,
    ) {
        markwon.setMarkdown(textView, markdown)
        val current = textView.text ?: return
        val spannable = current as? Spannable ?: SpannableStringBuilder(current)
        val urlSpans = spannable.getSpans(0, spannable.length, URLSpan::class.java)
        val primaryColor = activity.getThemeColor(androidx.appcompat.R.attr.colorPrimary)

        for (span in urlSpans) {
            val start = spannable.getSpanStart(span)
            val end = spannable.getSpanEnd(span)
            if (start < 0 || end <= start) continue
            val url = span.url ?: continue
            val label = spannable.subSequence(start, end).toString()

            spannable.removeSpan(span)
            val clickable = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    val spoiler = spannable
                        .getSpans(start, end, SpoilerPlugin.RedditSpoilerSpan::class.java)
                        .firstOrNull()
                    if (spoiler != null && !spoiler.revealed) {
                        spoiler.setRevealed(true)
                        val spStart = spannable.getSpanStart(spoiler)
                        val spEnd = spannable.getSpanEnd(spoiler)
                        spannable.getSpans(spStart, spEnd, ClickableSpan::class.java)
                            .filter { it !== this && spannable.getSpanStart(it) == spStart && spannable.getSpanEnd(it) == spEnd }
                            .forEach { spannable.removeSpan(it) }
                        widget.postInvalidateOnAnimation()
                        return
                    }
                    openBioLink(activity, url, label)
                }

                override fun updateDrawState(ds: TextPaint) {
                    val spoiler = spannable
                        .getSpans(start, end, SpoilerPlugin.RedditSpoilerSpan::class.java)
                        .firstOrNull()
                    if (spoiler != null && !spoiler.revealed) {
                        ds.bgColor = Color.DKGRAY
                        ds.color = Color.DKGRAY
                        ds.isUnderlineText = false
                    } else {
                        ds.color = primaryColor
                        ds.isUnderlineText = true
                    }
                }
            }
            spannable.setSpan(clickable, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        if (spannable !== current) {
            textView.setText(spannable, TextView.BufferType.SPANNABLE)
        }
        val hasInteractiveSpans = spannable.getSpans(0, spannable.length, ClickableSpan::class.java).isNotEmpty()
        if (hasInteractiveSpans) {
            textView.movementMethod = LinkMovementMethod.getInstance()
            textView.highlightColor = Color.TRANSPARENT
        }
    }

    private fun openBioLink(activity: Activity, url: String, label: String) {
        when (val parsed = AnilistBioParser.parseLink(url)) {
            is BioLink.Character -> {
                val target = Character(
                    id = parsed.id,
                    name = label.ifBlank { null },
                    image = null,
                    banner = null,
                    role = "",
                    isFav = false,
                )
                activity.startActivity(
                    Intent(activity, CharacterDetailsActivity::class.java)
                        .putExtra("character", target as Serializable)
                )
            }

            is BioLink.Staff -> {
                val target = Author(
                    id = parsed.id,
                    name = label.ifBlank { null },
                    image = null,
                    role = null,
                )
                activity.startActivity(
                    Intent(activity, AuthorActivity::class.java)
                        .putExtra("author", target as Serializable)
                )
            }

            is BioLink.AnilistApp -> openOrCopyAnilistLink(parsed.url)
            is BioLink.External -> openLinkInCustomTab(parsed.url)
            BioLink.Unsupported -> Unit
        }
    }
}
