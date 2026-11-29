package ani.dantotsu.media

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import ani.dantotsu.buildMarkwon
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ItemChipBinding
import ani.dantotsu.databinding.ItemMediaInfoRowBinding
import ani.dantotsu.databinding.ItemTitleChipgroupBinding
import android.view.ViewGroup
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
 * - collapsed long prose with an animated "Show more" / "Show less" toggle via [CollapsibleTextBinder].
 */
object AnilistBioBinder {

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

        val (linkPills, body) = AnilistBioParser.extractLeadingLinks(bio.body)
        bindLinkPills(activity, inflater, toggleView, linkPills)

        if (body.isBlank()) {
            descHeading?.isVisible = false
            descView.isVisible = false
            toggleView.isVisible = false
            return
        }

        descHeading?.isVisible = true
        descView.isVisible = true
        setMarkdownWithLinks(activity, markwon, descView, body)
        CollapsibleTextBinder.bind(
            textView = descView,
            toggleView = toggleView,
            initialExpanded = initialExpanded,
            onExpandedChanged = onExpandedChanged,
        )
    }

    private const val LINKS_TAG = "bio_link_pills"

    /** Link pills (same look as the info tab's External links) right after the bio toggle. */
    private fun bindLinkPills(
        activity: Activity,
        inflater: LayoutInflater,
        anchor: View,
        pills: List<BioLinkPill>,
    ) {
        val parent = anchor.parent as? ViewGroup ?: return
        parent.findViewWithTag<View>(LINKS_TAG)?.let { parent.removeView(it) }
        if (pills.isEmpty()) return
        val bind = ItemTitleChipgroupBinding.inflate(inflater, parent, false)
        bind.itemTitle.setText(R.string.links)
        pills.forEach { pill ->
            val chip = ItemChipBinding.inflate(inflater, bind.itemChipGroup, false).root
            chip.text = pill.label
            chip.setOnClickListener { openLinkInCustomTab(pill.url) }
            chip.setOnLongClickListener { copyToClipboard(pill.url); true }
            bind.itemChipGroup.addView(chip)
        }
        bind.root.tag = LINKS_TAG
        parent.addView(bind.root, parent.indexOfChild(anchor) + 1)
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
