package ani.dantotsu.media.user

import android.content.res.ColorStateList
import ani.dantotsu.initActivity
import ani.dantotsu.others.ChipRowTransition
import ani.dantotsu.others.labelWithCount
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ActivityListBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.SearchFiltersSheet
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.followThemeStatusBarIcons
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ListActivity : AppCompatActivity() {
    private lateinit var binding: ActivityListBinding
    private val scope = lifecycleScope
    private val model: ListViewModel by viewModels()
    private var selectedTabIdx = 0
    private var statusKeys: List<String> = emptyList()
    private val statusChips = ArrayList<Chip>()
    private var anime = true
    private var isOtherUser = false
    private var rescue = false
    private var syncingSearchField = false
    private val listSortsPref get() = if (anime) PrefName.AnimeListSorts else PrefName.MangaListSorts
    private val lastTabKey get() = if (anime) "lastListTabAnime" else "lastListTabManga"

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedTabIdx = position
            selectStatusChip(position)
            if (!isOtherUser) statusKeys.getOrNull(position)?.let { PrefManager.setCustomVal(lastTabKey, it) }
            // each list has its own sort
            if (statusKeys.isNotEmpty()) renderFilterBar()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityListBinding.inflate(layoutInflater)

        val surfaceColor = getThemeColor(com.google.android.material.R.attr.colorSurface)
        window.statusBarColor = surfaceColor
        window.navigationBarColor = surfaceColor
        binding.listAppBar.setBackgroundColor(surfaceColor)
        setContentView(binding.root)
        initActivity(this)
        binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = statusBarHeight
        }
        followThemeStatusBarIcons()

        // the lists come back from the view model; the tab the user was on has to as well
        selectedTabIdx = savedInstanceState?.getInt("listTab", 0) ?: 0
        anime = intent.getBooleanExtra("anime", true)
        val userId = intent.getIntExtra("userId", 0)
        isOtherUser = userId != 0 && userId != Anilist.userid
        rescue = PrefManager.getVal(PrefName.RescueMode)

        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.listTitle.text = getString(
            R.string.user_list,
            intent.getStringExtra("username"),
            if (anime) getString(R.string.anime) else getString(R.string.manga),
        )

        if (!isOtherUser && !rescue) {
            val savedSort: String? = PrefManager.getVal(
                if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder,
            )
            model.filter.sort = ListSort.fromPref(savedSort)
            model.filter.listSorts.putAll(ListSort.decode(PrefManager.getVal(listSortsPref)))
        }

        model.grid.observe(this) { isGrid ->
            binding.listProgressBar.setMode(if (isGrid == true) "grid" else "media_list")
        }

        binding.listViewPager.registerOnPageChangeCallback(pageCallback)

        val defaultKeys = listOf(
            "Reading",
            "Watching",
            "Completed",
            "Paused",
            "Dropped",
            "Planning",
            "Favourites",
            "Rewatching",
            "Rereading",
            "All",
        )
        val userKeys: Array<String> = resources.getStringArray(R.array.keys)

        model.getLists().observe(this) { lists ->
            if (lists == null) return@observe
            binding.listProgressBar.visibility = View.GONE
            binding.listTabsSkeleton.visibility = View.GONE
            binding.listFilterScroll.visibility = View.VISIBLE

            val rawKeys = lists.keys.toList()
            val displayKeys = rawKeys.map { key -> userKeys.getOrNull(defaultKeys.indexOf(key)) ?: key }
            val counts = lists.values.map { it.size }

            if (rawKeys != statusKeys) {
                // your own list opens on the tab you left
                if (statusKeys.isEmpty() && savedInstanceState == null && !isOtherUser) {
                    selectedTabIdx = rawKeys.indexOf(PrefManager.getCustomVal(lastTabKey, "")).coerceAtLeast(0)
                }
                statusKeys = rawKeys
                val targetIdx = selectedTabIdx.coerceIn(0, (rawKeys.size - 1).coerceAtLeast(0))
                selectedTabIdx = targetIdx
                binding.listViewPager.adapter = ListViewPagerAdapter(rawKeys.size, false, this, isOtherUser)
                rebuildStatusChips(displayKeys, counts, targetIdx)
                binding.listViewPager.setCurrentItem(targetIdx, false)
            } else {
                updateStatusChipLabels(displayKeys, counts)
            }

            // Sync search box if reset was triggered from an empty fragment state.
            val currentText = binding.searchViewText.text?.toString().orEmpty()
            if (currentText != model.filter.query) {
                syncingSearchField = true
                binding.searchViewText.setText(model.filter.query)
                binding.searchViewClear.isVisible = model.filter.query.isNotEmpty()
                syncingSearchField = false
            }

            renderFilterBar()
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(model.getLists().value == null) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        // your own lists are sorted one by one here, so they come in AniList's order
                        model.loadLists(anime, userId, if (isOtherUser) null else ListSort.DEFAULT.prefKey)
                    }
                    live.postValue(false)
                }
            }
        }

        binding.random.setOnClickListener {
            val currentFragment =
                supportFragmentManager.findFragmentByTag("f${binding.listViewPager.currentItem}") as? ListFragment
            currentFragment?.randomOptionClick()
        }

        binding.search.setOnClickListener {
            toggleSearchView(binding.searchView.isVisible)
        }

        binding.searchViewClear.setOnClickListener {
            binding.searchViewText.text.clear()
        }

        binding.searchViewText.addTextChangedListener {
            if (syncingSearchField) return@addTextChangedListener
            val query = it?.toString().orEmpty()
            binding.searchViewClear.isVisible = query.isNotEmpty()
            model.searchLists(query)
        }
    }

    /** Sorts the list on screen; the others keep theirs. */
    private fun setSort(sort: ListSort) {
        val list = statusKeys.getOrNull(selectedTabIdx) ?: return
        model.filter.listSorts[list] = sort
        persistSortIfOwnList()
        model.applyFilter()
    }

    private fun persistSortIfOwnList() {
        if (!isOtherUser && !rescue) {
            PrefManager.setVal(listSortsPref, ListSort.encode(model.filter.listSorts))
        }
    }

    private fun onFiltersChanged() {
        model.applyFilter()
    }

    private fun rebuildStatusChips(labels: List<String>, counts: List<Int>, selected: Int) {
        val inflater = LayoutInflater.from(this)
        binding.listStatusChips.removeAllViews()
        statusChips.clear()
        labels.forEachIndexed { index, label ->
            val chip = inflater.inflate(R.layout.item_picker_filter_chip, binding.listStatusChips, false) as Chip
            chip.id = View.generateViewId()
            chip.text = labelWithCount(label, counts[index])
            chip.contentDescription = "$label (${counts[index]})"
            chip.isChecked = index == selected
            chip.setOnClickListener {
                if (binding.listViewPager.currentItem != index) {
                    binding.listViewPager.setCurrentItem(index, true)
                } else {
                    chip.isChecked = true
                }
            }
            binding.listStatusChips.addView(chip)
            statusChips.add(chip)
        }
        binding.listStatusChips.useChoiceChips()
        scrollStatusChipIntoView(selected, smooth = false)
    }

    private fun updateStatusChipLabels(labels: List<String>, counts: List<Int>) {
        statusChips.forEachIndexed { index, chip ->
            val label = labels.getOrNull(index) ?: return@forEachIndexed
            val count = counts.getOrNull(index) ?: 0
            chip.text = labelWithCount(label, count)
            chip.contentDescription = "$label ($count)"
        }
    }

    private fun selectStatusChip(position: Int) {
        statusChips.forEachIndexed { index, chip ->
            chip.isChecked = index == position
        }
        scrollStatusChipIntoView(position, smooth = true)
    }

    private fun scrollStatusChipIntoView(position: Int, smooth: Boolean) {
        val chip = statusChips.getOrNull(position) ?: return
        binding.listStatusScroll.post {
            val scroll = binding.listStatusScroll
            val targetX = (chip.left - (scroll.width - chip.width) / 2).coerceAtLeast(0)
            if (smooth) scroll.smoothScrollTo(targetX, 0) else scroll.scrollTo(targetX, 0)
        }
    }

    /** Filters, the sort, then a pill for each filter that's on; the same row as Search's. */
    private fun renderFilterBar() {
        val row = binding.listFilterRow
        val filter = model.filter
        val activeCount = model.activeFilterCount()
        val inflater = LayoutInflater.from(this)
        val transition = ChipRowTransition(row)
        fun chip(key: String, layout: Int) = transition.chip(key) { inflater.inflate(layout, row, false) } as Chip

        val filtersChip = chip("filters", R.layout.item_search_chip)
        val filtersLabel = getString(R.string.search_filters)
        filtersChip.text = if (activeCount > 0) labelWithCount(filtersLabel, activeCount) else filtersLabel
        filtersChip.contentDescription = if (activeCount > 0) "$filtersLabel $activeCount" else filtersLabel
        filtersChip.isCheckedIconVisible = false
        filtersChip.chipIcon = AppCompatResources.getDrawable(this, R.drawable.ic_round_tune_24)
        filtersChip.isChipIconVisible = true
        filtersChip.isChecked = activeCount > 0
        val tuneTintAttr = if (activeCount > 0) {
            com.google.android.material.R.attr.colorOnSecondaryContainer
        } else {
            com.google.android.material.R.attr.colorOnSurfaceVariant
        }
        filtersChip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(filtersChip, tuneTintAttr))
        filtersChip.setOnClickListener {
            filtersChip.isChecked = model.activeFilterCount() > 0
            SearchFiltersSheet.showForList(
                context = this,
                filter = filter,
                rescue = rescue,
                availableGenres = model.getAllGenres(),
                availableTags = if (rescue) emptyList() else model.getAllTags(),
                availableFormats = model.getAvailableFormats(anime),
                availableStatuses = model.getAvailableStatuses(anime),
                maxYear = model.getMaxYear(),
                onChanged = ::onFiltersChanged,
            )
        }

        val sort = filter.sortOf(statusKeys.getOrNull(selectedTabIdx))
        val sortActive = sort != ListSort.DEFAULT
        SearchFiltersSheet.bindDropdown(
            chip = chip("sort", R.layout.item_filter_row_dropdown_chip),
            facetName = getString(R.string.chip_sort),
            label = SearchFiltersSheet.listSortLabel(this, sort),
            selected = sortActive,
            unselectedIcon = R.drawable.ic_round_sort_24,
            onTap = {
                SearchFiltersSheet.openListSort(this, sort, rescue, onPick = ::setSort)
            },
            onClear = if (sortActive) ({ setSort(ListSort.DEFAULT) }) else null,
        )

        fun active(text: String, clear: () -> Unit) =
            SearchFiltersSheet.bindActive(chip("set:$text", R.layout.item_search_chip), text) {
                clear()
                onFiltersChanged()
            }
        filter.genres.toList().forEach { active(it) { filter.genres.remove(it) } }
        filter.excludedGenres.toList().forEach { active("−$it") { filter.excludedGenres.remove(it) } }
        if (!rescue) {
            filter.tags.toList().forEach { active(it) { filter.tags.remove(it) } }
            filter.excludedTags.toList().forEach { active("−$it") { filter.excludedTags.remove(it) } }
        }
        filter.format?.let { active(SearchFiltersSheet.pretty(it)) { filter.format = null } }
        filter.status?.let { active(SearchFiltersSheet.pretty(it)) { filter.status = null } }
        filter.year?.let { active(it.toString()) { filter.year = null } }
        if (filter.adultOnly && Anilist.adult) active(getString(R.string.adult)) { filter.adultOnly = false }
        transition.commit()
    }

    private fun toggleSearchView(isVisible: Boolean) {
        if (isVisible) {
            binding.searchView.visibility = View.GONE
            binding.searchViewText.text.clear()
        } else {
            binding.searchView.visibility = View.VISIBLE
            binding.searchViewText.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.searchViewText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("listTab", selectedTabIdx)
    }

    override fun onDestroy() {
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
        if (::binding.isInitialized) {
            binding.listViewPager.unregisterOnPageChangeCallback(pageCallback)
            binding.listViewPager.adapter = null
        }
    }
}
