package ani.dantotsu.media

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.databinding.ActivityCalendarBinding
import ani.dantotsu.databinding.ItemCalendarDayBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.calendar.CalendarDayFragment
import ani.dantotsu.media.calendar.CalendarWeek
import ani.dantotsu.others.PageActivity
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.bindBack
import ani.dantotsu.others.bindFoldingChoices
import ani.dantotsu.others.hide
import ani.dantotsu.others.showCookie
import ani.dantotsu.others.showError
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.statusBarHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CalendarActivity : PageActivity(::CalendarPage)

/**
 * The release calendar: a strip with the days of the week on top, and under it the episodes
 * of the chosen day in airing order. One filter narrows it to the user's list or to dubbed
 * shows; a day it empties stays in the strip.
 */
class CalendarPage : Fragment(), TabScrollable {
    private lateinit var binding: ActivityCalendarBinding
    private val model: OtherDetailsViewModel by activityViewModels()
    /** index into [filterLabels]: everything, the user's list, dubbed */
    private var filter = 0
    private val showOnlyLibrary get() = filter == 1
    private val showOnlyDubbed get() = filter == 2
    private val filterLabels by lazy {
        listOf(R.string.calendar_everything, R.string.calendar_my_list, R.string.calendar_dubbed).map(::getString)
    }

    /** the date the user is on, kept across reloads; null until the first load picks today */
    private var selectedKey: String? = null
    private var days: List<CalendarWeek.Day> = emptyList()
    private val pageListener = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedKey = days.getOrNull(position)?.key ?: return
            markSelected(position)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = ActivityCalendarBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.calendarHeader.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = statusBarHeight
        }

        bindBack(binding.calendarBack)
        showWeekPlaceholder()
        filter = (savedInstanceState?.getInt(STATE_FILTER) ?: PrefManager.getCustomVal(LAST_FILTER, 0)).coerceIn(0, 2)
        selectedKey = savedInstanceState?.getString(STATE_DAY)
        showFilter()
        binding.calendarPager.registerOnPageChangeCallback(pageListener)

        model.getCalendar().observe(viewLifecycleOwner) { week ->
            if (week == null) return@observe
            binding.calendarLoading.visibility = View.GONE
            if (week.isEmpty()) binding.calendarFailed.showError(R.string.calendar_failed) {
                binding.calendarFailed.hide()
                binding.calendarLoading.visibility = View.VISIBLE
                reload()
            } else binding.calendarFailed.hide()
            show(week)
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(model.getCalendar().value == null) }
        live.observe(viewLifecycleOwner) {
            if (it) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { model.loadCalendar(showOnlyLibrary, showOnlyDubbed) }
                    live.postValue(false)
                }
            }
        }
    }

    /** seven empty day cells while the week loads, so the strip has its final height from the start */
    private fun showWeekPlaceholder() {
        val block = ColorStateList.valueOf(requireContext().getThemeColor(com.google.android.material.R.attr.colorSurfaceVariant))
        repeat(7) {
            val cell = ItemCalendarDayBinding.inflate(layoutInflater, binding.calendarWeek, true)
            cell.calendarDayNumber.backgroundTintList = block
            cell.root.isClickable = false
            cell.root.isFocusable = false
            cell.root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    /** folding choice strip: All / My list / Dubbed at rest, folds to `<choice> ×` when active */
    private fun showFilter() {
        bindFoldingChoices(
            row = binding.calendarFilterRow,
            options = filterLabels.mapIndexed { index, label -> index to label },
            selected = filter,
            defaultValue = 0,
        ) { picked ->
            filter = picked
            PrefManager.setCustomVal(LAST_FILTER, picked)
            showFilter()
            reload()
        }
    }

    private fun reload() {
        lifecycleScope.launch(Dispatchers.IO) { model.loadCalendar(showOnlyLibrary, showOnlyDubbed) }
    }

    private fun show(week: Map<String, MutableList<Media>>) {
        days = CalendarWeek.days(week.mapValues { it.value.size })
        val filtered = showOnlyLibrary || showOnlyDubbed
        val index = days.indexOfFirst { it.key == selectedKey }.takeIf { it >= 0 } ?: CalendarWeek.startIndex(days)
        selectedKey = days.getOrNull(index)?.key

        binding.calendarWeek.removeAllViews()
        days.forEachIndexed { i, day ->
            val cell = ItemCalendarDayBinding.inflate(layoutInflater, binding.calendarWeek, true)
            cell.calendarDayWeekday.text = day.weekday
            cell.calendarDayNumber.text = day.number
            cell.calendarDayCount.text = if (day.count > 0) getString(R.string.calendar_day_count, day.count) else ""
            cell.root.contentDescription =
                resources.getQuantityString(R.plurals.calendar_day_description, day.count, day.key, day.count)
            cell.root.setOnClickListener { binding.calendarPager.setCurrentItem(i, true) }
        }
        binding.calendarPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = days.size
            override fun createFragment(position: Int): Fragment = CalendarDayFragment.newInstance(position, filtered)
        }
        if (days.isNotEmpty()) binding.calendarPager.setCurrentItem(index, false)
        markSelected(index)
    }

    /** the chosen day is a filled cookie; today, when not chosen, has its number in the accent colour */
    private fun markSelected(selected: Int) {
        val primary = requireContext().getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        val onPrimary = requireContext().getThemeColor(com.google.android.material.R.attr.colorOnPrimary)
        val onSurface = requireContext().getThemeColor(com.google.android.material.R.attr.colorOnSurface)
        for (i in 0 until binding.calendarWeek.childCount) {
            val cell = ItemCalendarDayBinding.bind(binding.calendarWeek.getChildAt(i))
            val isSelected = i == selected
            cell.root.isSelected = isSelected
            cell.calendarDayNumber.showCookie(isSelected, primary)
            cell.calendarDayNumber.setTextColor(
                when {
                    isSelected -> onPrimary
                    days.getOrNull(i)?.today == true -> primary
                    else -> onSurface
                },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_FILTER, filter)
        outState.putString(STATE_DAY, selectedKey)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Refresh.activity.remove(this.hashCode())
        binding.calendarPager.unregisterOnPageChangeCallback(pageListener)
        binding.calendarPager.adapter = null
    }

    override fun scrollToTop() {
        (childFragmentManager.findFragmentByTag("f${binding.calendarPager.currentItem}") as? TabScrollable)?.scrollToTop()
    }

    private companion object {
        private const val LAST_FILTER = "calendarFilter"
        const val STATE_FILTER = "filter"
        const val STATE_DAY = "day"
    }
}
