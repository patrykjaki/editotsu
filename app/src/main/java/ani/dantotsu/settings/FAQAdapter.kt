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

/** Questions in grouped cards; a tap opens the answer in place and its icon turns into a cookie. */
internal class FAQAdapter(sections: List<FaqContent.Section>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private sealed interface Item {
        data class Header(val title: Int) : Item
        data class Row(val faq: FaqContent.Question, val first: Boolean, val last: Boolean) : Item
    }

    private val items: List<Item> = sections.flatMap { section ->
        listOf(Item.Header(section.title)) + section.questions.mapIndexed { i, faq ->
            Item.Row(faq, i == 0, i == section.questions.lastIndex)
        }
    }
    private val open = mutableSetOf<Int>()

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
            is Item.Header -> (holder as Head).b.headerTitle.setText(item.title)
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
        b.faqIcon.setImageResource(item.faq.icon)
        b.faqQuestion.setText(item.faq.question)
        showOpen(b, item, animate)
        b.root.setOnClickListener {
            if (!open.add(item.faq.question)) open.remove(item.faq.question)
            notifyItemChanged(items.indexOf(item), OPEN)
        }
    }

    private fun showOpen(b: ItemQuestionBinding, item: Item.Row, animate: Boolean) {
        val context = b.root.context
        val isOpen = item.faq.question in open
        if (isOpen) buildMarkwon(context).setMarkdown(b.faqAnswer, context.getString(item.faq.answer))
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
