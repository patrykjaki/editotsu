package ani.dantotsu.media.user

import android.content.res.ColorStateList
import ani.dantotsu.others.labelWithActiveCount
import ani.dantotsu.others.labelWithCount
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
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
import ani.dantotsu.hideSystemBarsExtendView
import ani.dantotsu.media.GenreTagGroups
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
import kotlin.math.roundToInt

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

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedTabIdx = position
            selectStatusChip(position)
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
        if (!PrefManager.getVal<Boolean>(PrefName.ImmersiveMode)) {
            binding.root.fitsSystemWindows = true
        } else {
            binding.root.fitsSystemWindows = false
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            hideSystemBarsExtendView()
            binding.settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = statusBarHeight
            }
        }
        setContentView(binding.root)
        followThemeStatusBarIcons()

        anime = intent.getBooleanExtra("anime", true)
        val userId = intent.getIntExtra("userId", 0)
        isOtherUser = userId != 0 && Anilist.userid != null && userId != Anilist.userid
        rescue = PrefManager.getVal(PrefName.RescueMode)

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

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        model.loadLists(anime, userId)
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

    private fun persistSortIfOwnList() {
        if (!isOtherUser && !rescue) {
            PrefManager.setVal(
                if (anime) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder,
                model.filter.sort.prefKey,
            )
        }
    }

    private fun onFiltersChanged() {
        persistSortIfOwnList()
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

    private fun renderFilterBar() {
        val row = binding.listFilterRow
        val inflater = LayoutInflater.from(this)
        val density = resources.displayMetrics.density
        val gapPx = (8 * density).roundToInt()
        row.removeAllViews()

        fun applyGap(view: View) {
            val lp = view.layoutParams as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.marginEnd = gapPx
            view.layoutParams = lp
        }

        val filter = model.filter
        val activeCount = model.activeFilterCount()

        // 1. Filters button-chip (same pattern as SearchFilterChips) opening the shared Filters sheet
        val filtersChip = inflater.inflate(R.layout.item_search_chip, row, false) as Chip
        val filtersLabel = getString(R.string.search_filters)
        filtersChip.text = if (activeCount > 0) labelWithActiveCount(filtersLabel, activeCount) else filtersLabel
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
        row.addView(filtersChip)

        // Subtle 1dp vertical rule between Filters button and quick dropdown chips
        val divider = View(this).apply {
            setBackgroundColor(MaterialColors.getColor(row, com.google.android.material.R.attr.colorOutlineVariant))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(
            divider,
            LinearLayout.LayoutParams(
                (1 * density).roundToInt().coerceAtLeast(1),
                (20 * density).roundToInt(),
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = gapPx
            },
        )

        // 2. Sort dropdown chip
        val sortActive = filter.sort != ListSort.DEFAULT
        SearchFiltersSheet.dropdownChip(
            inflater = inflater,
            group = row,
            facetName = getString(R.string.chip_sort),
            label = SearchFiltersSheet.listSortLabel(this, filter.sort),
            selected = sortActive,
            unselectedIcon = R.drawable.ic_round_sort_24,
            onTap = {
                SearchFiltersSheet.openListSort(this, filter.sort, rescue) { picked ->
                    filter.sort = picked
                    onFiltersChanged()
                }
            },
            onClear = if (sortActive) ({
                filter.sort = ListSort.DEFAULT
                onFiltersChanged()
            }) else null,
        ).also(::applyGap)

        // 3. Genres & tags dropdown chip
        val availGenres = model.getAllGenres()
        val availTags = if (rescue) emptyList() else model.getAllTags()
        val hasGenresOrTags = availGenres.isNotEmpty() || availTags.isNotEmpty() ||
            filter.genres.isNotEmpty() || filter.excludedGenres.isNotEmpty() ||
            (!rescue && (filter.tags.isNotEmpty() || filter.excludedTags.isNotEmpty()))
        if (hasGenresOrTags) {
            val inc = filter.genres + if (rescue) emptyList() else filter.tags
            val exc = filter.excludedGenres + if (rescue) emptyList() else filter.excludedTags
            val summary = GenreTagGroups.summary(inc, exc)
            val facetName = getString(if (rescue) R.string.genres else R.string.genres_and_tags)
            val selected = summary != null
            SearchFiltersSheet.dropdownChip(
                inflater = inflater,
                group = row,
                facetName = facetName,
                label = summary ?: facetName,
                selected = selected,
                unselectedIcon = R.drawable.ic_label_24,
                onTap = {
                    SearchFiltersSheet.openListGenresAndTags(
                        context = this,
                        filter = filter,
                        rescue = rescue,
                        availableGenres = availGenres,
                        availableTags = availTags,
                        onChanged = ::onFiltersChanged,
                    )
                },
                onClear = if (selected) ({
                    filter.genres.clear()
                    filter.excludedGenres.clear()
                    filter.tags.clear()
                    filter.excludedTags.clear()
                    onFiltersChanged()
                }) else null,
            ).apply {
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = (220 * density).roundToInt()
                applyGap(this)
            }
        }

        // 4. Format dropdown chip
        val fmtFacet = getString(R.string.format)
        val fmtVal = filter.format?.let(SearchFiltersSheet::pretty)
        SearchFiltersSheet.dropdownChip(
            inflater = inflater,
            group = row,
            facetName = fmtFacet,
            label = fmtVal ?: fmtFacet,
            selected = fmtVal != null,
            onTap = {
                SearchFiltersSheet.openListFormat(this, model.getAvailableFormats(anime), filter.format) { picked ->
                    filter.format = picked
                    onFiltersChanged()
                }
            },
            onClear = if (fmtVal != null) ({
                filter.format = null
                onFiltersChanged()
            }) else null,
        ).also(::applyGap)

        // 5. Year dropdown chip
        val yearFacet = getString(R.string.year)
        val yearVal = filter.year
        SearchFiltersSheet.dropdownChip(
            inflater = inflater,
            group = row,
            facetName = yearFacet,
            label = yearVal?.toString() ?: yearFacet,
            selected = yearVal != null,
            onTap = {
                SearchFiltersSheet.openListYear(this, yearVal, model.getMaxYear()) { picked ->
                    filter.year = picked
                    onFiltersChanged()
                }
            },
            onClear = if (yearVal != null) ({
                filter.year = null
                onFiltersChanged()
            }) else null,
        ).also(::applyGap)

        // 6. Release status dropdown chip
        val statusFacet = getString(R.string.list_filter_release_status)
        val statusVal = filter.status?.let(SearchFiltersSheet::pretty)
        SearchFiltersSheet.dropdownChip(
            inflater = inflater,
            group = row,
            facetName = statusFacet,
            label = statusVal ?: statusFacet,
            selected = statusVal != null,
            onTap = {
                SearchFiltersSheet.openListStatus(this, model.getAvailableStatuses(anime), filter.status) { picked ->
                    filter.status = picked
                    onFiltersChanged()
                }
            },
            onClear = if (statusVal != null) ({
                filter.status = null
                onFiltersChanged()
            }) else null,
        )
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

    override fun onDestroy() {
        super.onDestroy()
        Refresh.activity.remove(this.hashCode())
        if (::binding.isInitialized) {
            binding.listViewPager.unregisterOnPageChangeCallback(pageCallback)
            binding.listViewPager.adapter = null
        }
    }
}
