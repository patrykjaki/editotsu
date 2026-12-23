package ani.dantotsu.others

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.px
import ani.dantotsu.themes.ThemeManager

/** A page as a screen of its own. The same page can be a tab of the main screen, see [NavTab]. */
abstract class PageActivity(private val newPage: () -> Fragment) : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        setContentView(FragmentContainerView(this).apply { id = R.id.pageContainer })
        initActivity(this)
        if (supportFragmentManager.findFragmentById(R.id.pageContainer) == null) {
            supportFragmentManager.beginTransaction().replace(R.id.pageContainer, newPage()).commitNow()
        }
    }
}

/** Whether this page is a tab of the main screen, with the navigation bar floating over it. */
val Fragment.inBar: Boolean get() = activity !is PageActivity

/** Room at the bottom of a list so the navigation bar doesn't cover its end. */
val Fragment.barSpace: Int get() = if (inBar) 104f.px else 0

/** The back button of a page's title row; a tab has none, and its title starts at the margin. */
fun Fragment.bindBack(back: View) {
    back.isVisible = !inBar
    if (inBar) (back.parent as View).updatePaddingRelative(start = 12f.px)
    back.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
}

/**
 * Holds a tab's page and makes it the first time the tab is opened. The pager prepares its
 * neighbours early, and these must neither load nor mark anything as read before that.
 */
class TabPage : Fragment(), TabScrollable {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragmentContainerView(inflater.context).apply {
            id = R.id.pageContainer
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

    override fun onResume() {
        super.onResume()
        if (childFragmentManager.findFragmentById(R.id.pageContainer) != null) return
        val page = NavTab.ofPage(requireArguments().getInt(ARG_PAGE)).newPage ?: return
        childFragmentManager.beginTransaction().replace(R.id.pageContainer, page()).commit()
    }

    override fun scrollToTop() {
        (childFragmentManager.findFragmentById(R.id.pageContainer) as? TabScrollable)?.scrollToTop()
    }

    companion object {
        private const val ARG_PAGE = "page"

        fun of(page: Int) = TabPage().apply { arguments = Bundle().apply { putInt(ARG_PAGE, page) } }
    }
}

/** Keeps every page once it was opened; by default the pager drops those too far from the current one. */
fun ViewPager2.keepPages() {
    (getChildAt(0) as? RecyclerView)?.setItemViewCacheSize(NavTab.PAGES)
}
