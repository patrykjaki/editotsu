package ani.dantotsu.profile

import ani.dantotsu.others.labelWithCount
import ani.dantotsu.settings.saving.PrefManager
import androidx.core.content.res.ResourcesCompat
import android.os.Bundle
import android.text.Layout
import android.text.TextPaint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.databinding.ActivityNotificationBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.ExpressiveTabPill
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.bindBack
import ani.dantotsu.others.inBar
import ani.dantotsu.px
import ani.dantotsu.settings.rows.markSegment
import ani.dantotsu.statusBarHeight
import com.google.android.material.button.MaterialButton

/**
 * A title and a few sections under it: notifications, activities. As a screen of its own the
 * sections are a pill at the bottom; as a tab the navigation bar is there, so they are segments
 * under the title, like in Downloads.
 */
abstract class SectionsPage(@param:StringRes private val title: Int) : Fragment(), TabScrollable {

    protected lateinit var binding: ActivityNotificationBinding
    protected abstract val sections: List<ExpressiveTabPill.TabSpec>
    protected var selected = 0
        private set

    /** The one activity or notification this was opened for, or -1; there are no sections then. */
    protected val onlyId: Int by lazy { if (inBar) -1 else requireActivity().intent.getIntExtra("activityId", -1) }

    /** What floats over the end of the lists. */
    val floatingBar: View? get() = if (inBar) bottomBarOrNull?.parent as? View else binding.notificationNavBarContainer

    protected abstract fun newSection(position: Int): Fragment

    protected open fun onSelected(position: Int) = Unit

    /** Where the last section is kept, for a page that opens on the one you left. */
    protected open val rememberAs: String? = null

    /** Whether a swipe goes to the next section. */
    protected open val swipes = false

    protected fun section(position: Int = selected): Fragment? = childFragmentManager.findFragmentByTag("f$position")

    protected fun setBadge(position: Int, count: Int) {
        val spec = sections.getOrNull(position) ?: return
        if (inBar) {
            segments().getOrNull(position)?.text =
                if (count > 0) requireContext().labelWithCount(spec.label, count) else spec.label
            shareWidth()
        } else binding.notificationNavBar.setBadge(position, count)
    }

    override fun scrollToTop() {
        (section() as? TabScrollable)?.scrollToTop()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = ActivityNotificationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val left = rememberAs?.let { PrefManager.getCustomVal(it, 0) } ?: 0
        selected = (savedInstanceState?.getInt(STATE_SELECTED_TAB) ?: left).coerceIn(0, sections.lastIndex)
        if (onlyId != -1) selected = 0
        binding.notificationTitle.setText(title)
        bindBack(binding.notificationBack)
        fitSystemBars()

        val pill = binding.notificationNavBar
        binding.notificationNavBarContainer.isVisible = !inBar && onlyId == -1
        binding.notificationSegments.isVisible = inBar
        if (inBar) {
            addSegments()
        } else {
            pill.setTabs(sections, initialIndex = selected)
            pill.onTabSelected = ::select
            pill.onTabReselected = { scrollToTop() }
        }

        val pager = binding.notificationViewPager
        pager.isUserInputEnabled = swipes
        pager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = if (onlyId != -1) 1 else sections.size
            override fun createFragment(position: Int) = newSection(position)
        }
        pager.setCurrentItem(selected, false)
        if (swipes) pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (position == selected) return
                selected = position
                if (inBar) binding.notificationSegments.check(segments()[position].id)
                else pill.setSelectedIndex(position, animate = true)
                remember(position)
                onSelected(position)
            }
        })
        onSelected(selected)
    }

    private fun select(position: Int) {
        if (position == selected) return
        selected = position
        binding.notificationViewPager.run {
            setCurrentItem(position, swipes)
            if (!swipes && ani.dantotsu.others.animatorsEnabled(context)) {
                animate().cancel()
                alpha = 0.86f
                translationY = 6f * resources.displayMetrics.density
                animate().alpha(1f).translationY(0f).setDuration(160L)
                    .setInterpolator(androidx.interpolator.view.animation.FastOutSlowInInterpolator()).start()
            }
        }
        remember(position)
        onSelected(position)
    }

    private fun remember(position: Int) {
        if (onlyId == -1) rememberAs?.let { PrefManager.setCustomVal(it, position) }
    }

    private fun segments() = (0 until binding.notificationSegments.childCount)
        .map { binding.notificationSegments.getChildAt(it) as MaterialButton }

    /** Four words don't fit in equal parts: each gets its own width, and what is left is the same around all. */
    private fun shareWidth() {
        if (sections.size <= 3) return
        val group = binding.notificationSegments
        val paint = TextPaint(segments().first().paint).apply { textSize = LABEL_SP * resources.displayMetrics.scaledDensity }
        val words = segments().map { Layout.getDesiredWidth(it.text, paint) }
        val room = resources.displayMetrics.widthPixels - 32f.px - 2f.px * words.lastIndex
        val around = ((room - words.sum()) / words.size).coerceAtLeast(8f.px.toFloat())
        segments().forEachIndexed { i, segment ->
            segment.updateLayoutParams<LinearLayout.LayoutParams> { weight = words[i] + around }
        }
        group.requestLayout()
    }

    private fun addSegments() {
        val group = binding.notificationSegments
        sections.forEach { spec ->
            val segment = layoutInflater.inflate(R.layout.item_segment, group, false) as MaterialButton
            segment.id = View.generateViewId()
            segment.isSaveEnabled = false
            segment.text = spec.label
            segment.maxLines = 1
            segment.typeface = ResourcesCompat.getFont(requireContext(), R.font.poppins_semi_bold)
            if (sections.size > 3) segment.updatePadding(left = 4f.px, right = 4f.px)
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(segment, 10, LABEL_SP, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            markSegment(segment, null)
            group.addView(segment)
        }
        shareWidth()
        val ids = segments().map { it.id }
        group.check(ids[selected])
        group.addOnButtonCheckedListener { _, id, checked -> if (checked) select(ids.indexOf(id)) }
    }

    override fun onResume() {
        super.onResume()
        if (!inBar) binding.notificationNavBar.setSelectedIndex(selected, animate = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_TAB, selected)
    }

    /** Header below the status bar, section pill above the navigation bar. */
    private fun fitSystemBars() {
        fun fit(left: Int, top: Int, right: Int, bottom: Int) {
            binding.notificationHeader.updatePadding(left = left, top = top, right = right)
            binding.notificationNavBarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = bottom }
        }
        fit(0, statusBarHeight, 0, navBarHeight)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            fit(
                bars.left, if (bars.top > 0) bars.top else statusBarHeight,
                bars.right, if (bars.bottom > 0) bars.bottom else navBarHeight,
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private companion object {
        const val STATE_SELECTED_TAB = "selectedTab"
        const val LABEL_SP = 14
    }
}
