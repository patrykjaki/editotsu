package ani.dantotsu.settings

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.databinding.ItemDownloadsHeaderBinding
import ani.dantotsu.databinding.ItemQuestionBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.others.showCookie
import ani.dantotsu.settings.rows.SettingsCards

/** Titles in grouped cards; a tap opens the text in place and its icon turns into a cookie. */
internal class FAQAdapter(groups: List<InfoCards.Group>, startOpen: Boolean = false) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private sealed interface Item {
        data class Header(val title: String) : Item
        data class Row(val card: InfoCards.Card, val first: Boolean, val last: Boolean) : Item
    }

    private val items: List<Item> = groups.flatMap { group ->
        listOf(Item.Header(group.title)) + group.cards.mapIndexed { i, card ->
            Item.Row(card, i == 0, i == group.cards.lastIndex)
        }
    }
    private val open = if (startOpen) groups.flatMap { it.cards }.toMutableSet() else mutableSetOf()

    private class Head(val b: ItemDownloadsHeaderBinding) : RecyclerView.ViewHolder(b.root)
    private class Question(val b: ItemQuestionBinding) : RecyclerView.ViewHolder(b.root)

    override fun getItemCount() = items.size

    override fun getItemViewType(position: Int) = if (items[position] is Item.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) Head(ItemDownloadsHeaderBinding.inflate(inflater, parent, false))
        else Question(ItemQuestionBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is Item.Header -> (holder as Head).b.headerTitle.text = item.title
            is Item.Row -> bind((holder as Question).b, item, animate = false)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        val item = items[position]
        if (payloads.isEmpty() || item !is Item.Row) onBindViewHolder(holder, position)
        else showOpen((holder as Question).b, item, animate = true)
    }

    private fun bind(b: ItemQuestionBinding, item: Item.Row, animate: Boolean) {
        SettingsCards.apply(b.root, first = item.first, last = item.last)
        b.faqIcon.setImageResource(item.card.icon)
        b.faqQuestion.text = item.card.title
        showOpen(b, item, animate)
        b.root.setOnClickListener {
            if (!open.add(item.card)) open.remove(item.card)
            notifyItemChanged(items.indexOf(item), OPEN)
        }
    }

    private fun showOpen(b: ItemQuestionBinding, item: Item.Row, animate: Boolean) {
        val context = b.root.context
        val isOpen = item.card in open
        if (isOpen) buildMarkwon(context).setMarkdown(b.faqAnswer, item.card.body)
        b.faqAnswer.isVisible = isOpen
        b.faqAnswer.animate().cancel()
        b.faqAnswer.alpha = 1f
        if (isOpen && animate) {
            b.faqAnswer.alpha = 0f
            b.faqAnswer.animate().alpha(1f).setDuration(250L).start()
        }
        val turn = if (isOpen) 180f else 0f
        b.faqArrow.animate().cancel()
        if (animate) b.faqArrow.animate().rotation(turn).setDuration(250L).start() else b.faqArrow.rotation = turn
        b.faqIcon.showCookie(
            isOpen,
            active = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary),
            idle = context.getThemeColor(com.google.android.material.R.attr.colorSecondaryContainer),
            animate = animate,
        )
        b.faqIcon.imageTintList = ColorStateList.valueOf(
            context.getThemeColor(
                if (isOpen) com.google.android.material.R.attr.colorOnPrimary
                else com.google.android.material.R.attr.colorOnSecondaryContainer,
            )
        )
        ViewCompat.setStateDescription(b.root, context.getString(if (isOpen) R.string.faq_open else R.string.faq_closed))
    }

    private companion object {
        const val OPEN = "open"
    }
}
