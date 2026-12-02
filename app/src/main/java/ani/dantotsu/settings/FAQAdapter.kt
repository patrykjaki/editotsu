package ani.dantotsu.settings

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.EnterAnimationOnce
import ani.dantotsu.buildMarkwon
import ani.dantotsu.databinding.ItemQuestionBinding
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.px
import ani.dantotsu.settings.rows.SettingsCards
import com.google.android.material.color.MaterialColors

class FAQAdapter(
    private val questions: List<Triple<Int, String, String>>,
    private val manager: FragmentManager
) :
    RecyclerView.Adapter<FAQAdapter.FAQViewHolder>() {
    private val enterAnim = EnterAnimationOnce()

    inner class FAQViewHolder(val binding: ItemQuestionBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FAQViewHolder {
        return FAQViewHolder(
            ItemQuestionBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(holder: FAQViewHolder, position: Int) {
        val b = holder.binding
        enterAnim.play(b.root.context, b.root, position)
        SettingsCards.apply(b.root, first = position == 0, last = position == questions.lastIndex, topMarginDp = 4)
        val faq = questions[position]
        b.faqIcon.setImageResource(faq.first)
        b.faqQuestion.text = faq.second
        b.root.setOnClickListener {
            CustomBottomDialog.newInstance().apply {
                setTitleText(faq.second)
                addView(
                    TextView(b.root.context).apply {
                        setPadding(16f.px, 8f.px, 16f.px, 16f.px)
                        textSize = 14f
                        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                        setLineSpacing(0f, 1.25f)
                        buildMarkwon(context).setMarkdown(this, faq.third)
                    }
                )
            }.show(manager, "dialog")
        }
    }

    override fun getItemCount(): Int = questions.size
}
