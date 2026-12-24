package ani.dantotsu.profile

import ani.dantotsu.settings.saving.PrefManager
import androidx.core.content.res.ResourcesCompat
import android.os.Bundle
import android.text.Layout
import android.text.TextPaint
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.appcompat.widget.TooltipCompat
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
import ani.dantotsu.others.showBadge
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

    /** As segments: icons, and only the open section shows its word. For a page whose sections have counts. */
    protected open val iconSegments = false

    private val counts by lazy { IntArray(sections.size) }

    protected fun section(position: Int = selected): Fragment? = childFragmentManager.findFragmentByTag("f$position")

    protected fun setBadge(position: Int, count: Int) {
        if (position !in sections.indices) return
        if (!inBar) return binding.notificationNavBar.setBadge(position, count)
        counts[position] = count
        markSections()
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

    /** The open section shows its word, the others their icon with what waits there, like in the pill. */
    private fun markSections() {
        if (!iconSegments) return
        segments().forEachIndexed { i, segment ->
            val spec = sections[i]
            val open = i == selected
            segment.text = if (open) spec.label else ""
            if (open) segment.icon = null else segment.setIconResource(spec.iconRes)
            segment.showBadge(if (open) 0 else counts[i], iconDp = SEGMENT_ICON_DP)
            segment.contentDescription = if (counts[i] > 0) "${spec.label}, ${counts[i]}" else spec.label
        }
    }

    /** The open section's word needs more room than an icon; one width for all of them, so the row only trades places. */
    private fun shareRow(animate: Boolean) {
        if (!iconSegments) return
        val room = resources.displayMetrics.widthPixels - 32f.px - 2f.px * sections.lastIndex
        val paint = TextPaint(segments().first().paint).apply { textSize = labelPx }
        val word = sections.maxOf { Layout.getDesiredWidth(it.label, paint) } + 32f.px
        val widest = room - 48f.px * sections.lastIndex
        val openWidth = word.coerceAtLeast(room * 1.2f / sections.size).coerceAtMost(widest.toFloat())
        val fits = (labelPx * (openWidth - 16f.px) / (word - 32f.px)).coerceAtMost(labelPx)
        segments().forEach { it.setTextSize(TypedValue.COMPLEX_UNIT_PX, fits) }
        val idle = (room - openWidth) / sections.lastIndex
        binding.notificationSegments.shareBy(sections.indices.map { if (it == selected) openWidth else idle }, animate)
    }

    private val labelPx get() = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SP.toFloat(), resources.displayMetrics)

    private fun addSegments() {
        val group = binding.notificationSegments
        sections.forEach { spec ->
            val segment = layoutInflater.inflate(R.layout.item_segment, group, false) as MaterialButton
            segment.id = View.generateViewId()
            segment.isSaveEnabled = false
            segment.text = spec.label
            segment.maxLines = 1
            segment.typeface = ResourcesCompat.getFont(requireContext(), R.font.poppins_semi_bold)
            markSegment(segment, null)
            if (iconSegments) {
                segment.iconPadding = 0
                segment.iconSize = SEGMENT_ICON_DP.toFloat().px
                segment.updatePadding(left = 0, right = 0)
                TooltipCompat.setTooltipText(segment, spec.label)
            } else TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(segment, 10, LABEL_SP, 1, TypedValue.COMPLEX_UNIT_SP)
            group.addView(segment)
        }
        val ids = segments().map { it.id }
        group.check(ids[selected])
        markSections()
        shareRow(animate = false)
        group.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            select(ids.indexOf(id))
            markSections()
            shareRow(animate = true)
        }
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
        const val SEGMENT_ICON_DP = 20
    }
}
