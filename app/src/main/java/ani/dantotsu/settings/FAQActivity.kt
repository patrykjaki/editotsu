package ani.dantotsu.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityFaqBinding
import ani.dantotsu.initActivity
import ani.dantotsu.px
import ani.dantotsu.themes.ThemeManager

/** A page of cards that open to their text; the FAQ unless [EXTRA_PAGE] names another. */
class FAQActivity : AppCompatActivity() {
    enum class Page { FAQ, DISCLAIMER, PRIVACY }

    private lateinit var binding: ActivityFaqBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityFaqBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            binding.faqToolbar.updateLayoutParams { height = 64f.px + topInset }
            binding.faqToolbar.updatePadding(top = topInset)
            binding.devsRecyclerView.updatePadding(bottom = bottomInset + 16f.px)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.faqBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        val page = Page.values().getOrElse(intent.getIntExtra(EXTRA_PAGE, 0)) { Page.FAQ }
        binding.devsTitle2.setText(
            when (page) {
                Page.FAQ -> R.string.faq
                Page.DISCLAIMER -> R.string.disclaimer
                Page.PRIVACY -> R.string.privacy_policy
            }
        )
        binding.devsRecyclerView.adapter = when (page) {
            Page.FAQ -> FAQAdapter(InfoCards.faq(this))
            Page.DISCLAIMER -> FAQAdapter(InfoCards.disclaimer(this), startOpen = true)
            Page.PRIVACY -> FAQAdapter(InfoCards.privacyPolicy(this))
        }
        binding.devsRecyclerView.layoutManager = LinearLayoutManager(this)
    }

    companion object {
        private const val EXTRA_PAGE = "page"

        fun intent(context: Context, page: Page): Intent =
            Intent(context, FAQActivity::class.java).putExtra(EXTRA_PAGE, page.ordinal)
    }
}
