package ani.dantotsu.media

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.databinding.ItemFilterInlineSectionBinding
import ani.dantotsu.databinding.SheetSearchFiltersBinding
import ani.dantotsu.media.SearchFilterPolicy.Facet
import ani.dantotsu.media.user.ListSort
import ani.dantotsu.media.user.UserListFilter
import ani.dantotsu.media.user.UserListFilterPolicy
import ani.dantotsu.others.setDropdownText
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors

/**
 * Single-screen Search Filters bottom sheet:
 * - Primary row: Sort, Genres & tags (dropdown chips) and Adult (binary filter chip, when enabled).
 * - Picker row: Format, Year, Source (long-list dropdown chips opening in-place pickers; no "More" fold).
 * - Inline single-choice rows: Status, Season, Country, List (no checkmark; filled full pill when active
 *   via [useChoiceChips], tap again to clear; hidden when unsupported by type/mode).
 * - Single primary "Show results" CTA (no icon) and conditional header Reset icon button.
 *
 * Choices stay live on [filters] as you pick facets and commit once when the sheet closes (via
 * "Show results", swipe-down, scrim tap, or Back), so swiping down never loses choices and picking
 * multiple facets fires at most one search. Back from any facet picker returns to this sheet.
 */
object SearchFiltersSheet {

    const val DEFAULT_SORT = SearchFilterPolicy.DEFAULT_SORT

    private val COUNTRY_CODES = listOf("JP", "KR", "CN", "TW")
    private val COUNTRY_LABEL_RES = listOf(
        R.string.country_japan,
        R.string.country_korea,
        R.string.country_china,
        R.string.country_taiwan,
    )

    private class InlineRow(
        val chips: List<Pair<String, Chip>>,
        val selectedKey: () -> String?,
    ) {
        fun sync() {
            val selected = selectedKey()
            chips.forEach { (key, chip) ->
                chip.isChecked = key == selected
            }
        }
    }

    fun show(
        context: Context,
        type: SearchType,
        filters: AniMangaSearchResults,
        rescue: Boolean = PrefManager.getVal(PrefName.RescueMode),
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val anime = type == SearchType.ANIME
        val signedIn = Anilist.userid != null
        val adultEnabled = Anilist.adult
        val initialSnapshot = SearchFilterPolicy.FilterSnapshot.from(filters)
        var committed = false

        val dialog = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val b = SheetSearchFiltersBinding.inflate(inflater)
        val container = android.widget.FrameLayout(context).apply { addView(b.root) }
        var pickerView: View? = null
        val backToFilters = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { host?.close() }
            var host: SearchFilterPickers.PickerHost? = null
        }
        val host = object : SearchFilterPickers.PickerHost {
            override fun show(content: View) {
                android.transition.TransitionManager.beginDelayedTransition(container, android.transition.AutoTransition().setDuration(200))
                pickerView?.let(container::removeView)
                pickerView = content
                b.root.visibility = View.GONE
                container.addView(content)
                backToFilters.isEnabled = true
            }
            override fun close() {
                val v = pickerView ?: return
                android.transition.TransitionManager.beginDelayedTransition(container, android.transition.AutoTransition().setDuration(200))
                container.removeView(v)
                pickerView = null
                b.root.visibility = View.VISIBLE
                backToFilters.isEnabled = false
            }
        }
        backToFilters.host = host
        dialog.onBackPressedDispatcher.addCallback(backToFilters)

        fun hasGenreData(): Boolean = !Anilist.genres.isNullOrEmpty() ||
            (!rescue && !Anilist.tags?.get(filters.isAdult).isNullOrEmpty()) ||
            !filters.genres.isNullOrEmpty() || !filters.tags.isNullOrEmpty() ||
            !filters.excludedGenres.isNullOrEmpty() || !filters.excludedTags.isNullOrEmpty()

        lateinit var sync: () -> Unit

        fun openFacet(facet: Facet) {
            when (facet) {
                Facet.SORT -> openSort(context, filters, host = host, onChanged = sync)
                Facet.GENRES_TAGS -> GenreTagSheet.show(context, filters, rescue, onChanged = sync)
                Facet.ADULT -> {
                    filters.isAdult = !filters.isAdult
                    sync()
                }
                Facet.FORMAT -> openFormat(context, anime, filters, host = host, onChanged = sync)
                Facet.STATUS -> openStatus(context, anime, filters, host = host, onChanged = sync)
                Facet.YEAR -> openYear(context, anime, filters, host = host, onChanged = sync)
                Facet.SEASON -> openSeason(context, filters, host = host, onChanged = sync)
                Facet.SOURCE -> openSource(context, filters, sync, anime, host = host)
                Facet.COUNTRY -> openCountry(context, filters, host = host, onChanged = sync)
                Facet.LIST -> openList(context, filters, host = host, onChanged = sync)
            }
        }

        fun clearFacet(facet: Facet) {
            when (facet) {
                Facet.SORT -> filters.sort = null
                Facet.GENRES_TAGS -> {
                    filters.genres = null
                    filters.excludedGenres = null
                    filters.tags = null
                    filters.excludedTags = null
                }
                Facet.ADULT -> filters.isAdult = false
                Facet.FORMAT -> filters.format = null
                Facet.STATUS -> filters.status = null
                Facet.YEAR -> if (anime) filters.seasonYear = null else filters.startYear = null
                Facet.SEASON -> filters.season = null
                Facet.SOURCE -> filters.source = null
                Facet.COUNTRY -> filters.countryOfOrigin = null
                Facet.LIST -> filters.onList = null
            }
            sync()
        }

        fun addFacetChip(inflater: LayoutInflater, group: ChipGroup, facet: Facet) {
            when (facet) {
                Facet.ADULT -> {
                    val label = context.getString(R.string.adult)
                    binaryChip(inflater, group, label, filters.isAdult) {
                        openFacet(Facet.ADULT)
                    }
                }
                Facet.SORT -> {
                    val active = SearchFilterPolicy.normalizeSort(filters.sort) != null
                    val label = sortLabel(context, filters.sort ?: DEFAULT_SORT)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = context.getString(R.string.chip_sort),
                        label = label,
                        selected = active,
                        unselectedIcon = R.drawable.ic_round_sort_24,
                        onTap = { openFacet(Facet.SORT) },
                        onClear = if (active) ({ clearFacet(Facet.SORT) }) else null,
                    )
                }
                Facet.GENRES_TAGS -> {
                    val inc = filters.genres.orEmpty() + if (rescue) emptyList() else filters.tags.orEmpty()
                    val exc = filters.excludedGenres.orEmpty() + if (rescue) emptyList() else filters.excludedTags.orEmpty()
                    val summary = GenreTagGroups.summary(inc, exc)
                    val facetName = context.getString(if (rescue) R.string.genres else R.string.genres_and_tags)
                    val selected = summary != null
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = summary ?: facetName,
                        selected = selected,
                        unselectedIcon = R.drawable.ic_label_24,
                        onTap = { openFacet(Facet.GENRES_TAGS) },
                        onClear = if (selected) ({ clearFacet(Facet.GENRES_TAGS) }) else null,
                    ).apply {
                        ellipsize = TextUtils.TruncateAt.END
                        maxWidth = (260 * context.resources.displayMetrics.density).toInt()
                    }
                }
                Facet.FORMAT -> {
                    val facetName = context.getString(R.string.format)
                    val value = filters.format?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.FORMAT) },
                        onClear = if (value != null) ({ clearFacet(Facet.FORMAT) }) else null,
                    )
                }
                Facet.STATUS -> {
                    val facetName = context.getString(R.string.chip_status)
                    val value = filters.status?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.STATUS) },
                        onClear = if (value != null) ({ clearFacet(Facet.STATUS) }) else null,
                    )
                }
                Facet.YEAR -> {
                    val facetName = context.getString(R.string.year)
                    val year = if (anime) filters.seasonYear else filters.startYear
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = year?.toString() ?: facetName,
                        selected = year != null,
                        onTap = { openFacet(Facet.YEAR) },
                        onClear = if (year != null) ({ clearFacet(Facet.YEAR) }) else null,
                    )
                }
                Facet.SEASON -> {
                    val facetName = context.getString(R.string.season)
                    val value = filters.season?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.SEASON) },
                        onClear = if (value != null) ({ clearFacet(Facet.SEASON) }) else null,
                    )
                }
                Facet.SOURCE -> {
                    val facetName = context.getString(R.string.source)
                    val value = filters.source?.let(::pretty)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.SOURCE) },
                        onClear = if (value != null) ({ clearFacet(Facet.SOURCE) }) else null,
                    )
                }
                Facet.COUNTRY -> {
                    val facetName = context.getString(R.string.chip_country)
                    val value = countryLabel(context, filters.countryOfOrigin)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.COUNTRY) },
                        onClear = if (value != null) ({ clearFacet(Facet.COUNTRY) }) else null,
                    )
                }
                Facet.LIST -> {
                    val facetName = context.getString(R.string.list)
                    val value = listLabel(context, filters.onList)
                    dropdownChip(
                        inflater = inflater,
                        group = group,
                        facetName = facetName,
                        label = value ?: facetName,
                        selected = value != null,
                        onTap = { openFacet(Facet.LIST) },
                        onClear = if (value != null) ({ clearFacet(Facet.LIST) }) else null,
                    )
                }
            }
        }

        fun addInlineRow(
            title: String,
            options: List<SearchFilterPickers.Option>,
            selectedKey: () -> String?,
            onSelect: (String?) -> Unit,
        ): InlineRow {
            val section = ItemFilterInlineSectionBinding.inflate(inflater, b.searchFiltersInlineContainer, false)
            section.filterInlineTitle.text = title
            val current = selectedKey()
            val chipPairs = options.map { option ->
                val chip = inflater.inflate(R.layout.item_picker_filter_chip, section.filterInlineChips, false) as Chip
                chip.id = View.generateViewId()
                chip.text = option.label
                chip.contentDescription = option.label
                chip.isChecked = option.key == current
                chip.setOnClickListener {
                    val next = if (selectedKey() == option.key) null else option.key
                    onSelect(next)
                    sync()
                }
                section.filterInlineChips.addView(chip)
                option.key to chip
            }
            section.filterInlineChips.useChoiceChips()
            b.searchFiltersInlineContainer.addView(section.root)
            return InlineRow(chipPairs, selectedKey)
        }

        val inlineRows = SearchFilterPolicy.visibleInlineFacets(anime, rescue, signedIn).mapNotNull { facet ->
            when (facet) {
                Facet.STATUS -> {
                    val statuses = if (anime) Anilist.animeStatus else Anilist.mangaStatus
                    val options = statuses.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
                    addInlineRow(
                        title = context.getString(R.string.chip_status),
                        options = options,
                        selectedKey = { filters.status?.replace(" ", "_") },
                        onSelect = { filters.status = it },
                    )
                }
                Facet.SEASON -> {
                    val options = Anilist.seasons.map { SearchFilterPickers.Option(it, pretty(it)) }
                    addInlineRow(
                        title = context.getString(R.string.season),
                        options = options,
                        selectedKey = { filters.season },
                        onSelect = { filters.season = it },
                    )
                }
                Facet.COUNTRY -> {
                    val options = COUNTRY_CODES.indices.map { i ->
                        SearchFilterPickers.Option(COUNTRY_CODES[i], context.getString(COUNTRY_LABEL_RES[i]))
                    }
                    addInlineRow(
                        title = context.getString(R.string.chip_country),
                        options = options,
                        selectedKey = { filters.countryOfOrigin },
                        onSelect = { filters.countryOfOrigin = it },
                    )
                }
                Facet.LIST -> {
                    val options = listOf(
                        SearchFilterPickers.Option("IN", context.getString(R.string.filter_on_list_in)),
                        SearchFilterPickers.Option("NOT_IN", context.getString(R.string.filter_on_list_not_in)),
                    )
                    addInlineRow(
                        title = context.getString(R.string.list),
                        options = options,
                        selectedKey = {
                            when (filters.onList) {
                                true -> "IN"
                                false -> "NOT_IN"
                                null -> null
                            }
                        },
                        onSelect = { picked ->
                            filters.onList = when (picked) {
                                "IN" -> true
                                "NOT_IN" -> false
                                else -> null
                            }
                        },
                    )
                }
                else -> null
            }
        }
        b.searchFiltersDivider.isVisible = inlineRows.isNotEmpty()
        b.searchFiltersInlineContainer.isVisible = inlineRows.isNotEmpty()

        sync = sync@{
            if (context is Activity && (context.isFinishing || context.isDestroyed)) return@sync
            val activeCount = SearchFilterPolicy.applicableActiveCount(
                filters = filters,
                anime = anime,
                rescue = rescue,
                signedIn = signedIn,
                adultEnabled = adultEnabled,
            )
            b.searchFiltersCount.isVisible = activeCount > 0
            if (activeCount > 0) {
                b.searchFiltersCount.text = activeCount.toString()
                b.searchFiltersCount.contentDescription = context.resources.getQuantityString(
                    R.plurals.search_filters_active_count_cd,
                    activeCount,
                    activeCount,
                )
            }
            b.searchFiltersReset.isVisible = activeCount > 0 || SearchStatePolicy.hasActiveFilters(filters)

            b.searchFiltersPrimary.removeAllViews()
            SearchFilterPolicy.visiblePrimaryFacets(hasGenreData(), adultEnabled).forEach { facet ->
                addFacetChip(inflater, b.searchFiltersPrimary, facet)
            }

            b.searchFiltersPickers.removeAllViews()
            SearchFilterPolicy.visiblePickerFacets(rescue).forEach { facet ->
                addFacetChip(inflater, b.searchFiltersPickers, facet)
            }

            inlineRows.forEach { it.sync() }
        }

        b.searchFiltersReset.setOnClickListener {
            SearchStatePolicy.clearFilters(filters)
            sync()
        }

        b.searchFiltersApply.setOnClickListener {
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            if (!committed) {
                committed = true
                if (initialSnapshot.differsFrom(filters)) {
                    onChanged()
                }
            }
        }

        sync()

        dialog.setContentView(container)
        val basePadding = b.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = basePadding + nav)
            insets
        }
        dialog.setTitle(b.searchFiltersTitle.text)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow))
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    /**
     * Reuses the same Filters sheet layout, in-place back-arrow [SearchFilterPickers.PickerHost],
     * dropdown/binary chips, and inline [useChoiceChips] rows for a user's Anime/Manga list.
     * Filters only facets actually present on list entries (Sort, Genres & tags, Format, Year,
     * Release status, and Adult when enabled) and updates live on every change.
     */
    fun showForList(
        context: Context,
        filter: UserListFilter,
        rescue: Boolean = PrefManager.getVal(PrefName.RescueMode),
        availableGenres: List<String>,
        availableTags: List<String>,
        availableFormats: List<String>,
        availableStatuses: List<String>,
        maxYear: Int? = null,
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val adultEnabled = Anilist.adult
        val dialog = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val b = SheetSearchFiltersBinding.inflate(inflater)
        val container = android.widget.FrameLayout(context).apply { addView(b.root) }
        var pickerView: View? = null
        val backToFilters = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { host?.close() }
            var host: SearchFilterPickers.PickerHost? = null
        }
        val host = object : SearchFilterPickers.PickerHost {
            override fun show(content: View) {
                android.transition.TransitionManager.beginDelayedTransition(container, android.transition.AutoTransition().setDuration(200))
                pickerView?.let(container::removeView)
                pickerView = content
                b.root.visibility = View.GONE
                container.addView(content)
                backToFilters.isEnabled = true
            }
            override fun close() {
                val v = pickerView ?: return
                android.transition.TransitionManager.beginDelayedTransition(container, android.transition.AutoTransition().setDuration(200))
                container.removeView(v)
                pickerView = null
                b.root.visibility = View.VISIBLE
                backToFilters.isEnabled = false
            }
        }
        backToFilters.host = host
        dialog.onBackPressedDispatcher.addCallback(backToFilters)

        val hasGenresOrTags = availableGenres.isNotEmpty() ||
            (!rescue && availableTags.isNotEmpty()) ||
            filter.genres.isNotEmpty() || filter.excludedGenres.isNotEmpty() ||
            (!rescue && (filter.tags.isNotEmpty() || filter.excludedTags.isNotEmpty()))

        lateinit var sync: () -> Unit

        fun notifyAndSync() {
            onChanged()
            sync()
        }

        // Inline Release status row (single-select, full pill when active, no checkmark)
        val statusOptions = availableStatuses.map {
            SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it))
        }
        val statusRow: InlineRow? = if (statusOptions.isNotEmpty()) {
            val section = ItemFilterInlineSectionBinding.inflate(inflater, b.searchFiltersInlineContainer, false)
            section.filterInlineTitle.text = context.getString(R.string.list_filter_release_status)
            val current = filter.status?.replace(" ", "_")
            val pairs = statusOptions.map { option ->
                val chip = inflater.inflate(R.layout.item_picker_filter_chip, section.filterInlineChips, false) as Chip
                chip.id = View.generateViewId()
                chip.text = option.label
                chip.contentDescription = option.label
                chip.isChecked = option.key == current
                chip.setOnClickListener {
                    val existing = filter.status?.replace(" ", "_")
                    filter.status = if (existing == option.key) null else option.key
                    notifyAndSync()
                }
                section.filterInlineChips.addView(chip)
                option.key to chip
            }
            section.filterInlineChips.useChoiceChips()
            b.searchFiltersInlineContainer.addView(section.root)
            InlineRow(pairs) { filter.status?.replace(" ", "_") }
        } else {
            null
        }
        b.searchFiltersDivider.isVisible = statusRow != null
        b.searchFiltersInlineContainer.isVisible = statusRow != null

        sync = sync@{
            if (context is Activity && (context.isFinishing || context.isDestroyed)) return@sync
            val activeCount = UserListFilterPolicy.activeCount(filter, rescue, adultEnabled)
            b.searchFiltersCount.isVisible = activeCount > 0
            if (activeCount > 0) {
                b.searchFiltersCount.text = activeCount.toString()
                b.searchFiltersCount.contentDescription = context.resources.getQuantityString(
                    R.plurals.search_filters_active_count_cd,
                    activeCount,
                    activeCount,
                )
            }
            b.searchFiltersReset.isVisible = activeCount > 0

            b.searchFiltersPrimary.removeAllViews()
            val sortActive = filter.sort != ListSort.DEFAULT
            dropdownChip(
                inflater = inflater,
                group = b.searchFiltersPrimary,
                facetName = context.getString(R.string.chip_sort),
                label = listSortLabel(context, filter.sort),
                selected = sortActive,
                unselectedIcon = R.drawable.ic_round_sort_24,
                onTap = {
                    openListSort(context, filter.sort, rescue, host = host) { picked ->
                        filter.sort = picked
                        notifyAndSync()
                    }
                },
                onClear = if (sortActive) ({
                    filter.sort = ListSort.DEFAULT
                    notifyAndSync()
                }) else null,
            )
            if (hasGenresOrTags) {
                val inc = filter.genres + if (rescue) emptyList() else filter.tags
                val exc = filter.excludedGenres + if (rescue) emptyList() else filter.excludedTags
                val summary = GenreTagGroups.summary(inc, exc)
                val facetName = context.getString(if (rescue) R.string.genres else R.string.genres_and_tags)
                val selected = summary != null
                dropdownChip(
                    inflater = inflater,
                    group = b.searchFiltersPrimary,
                    facetName = facetName,
                    label = summary ?: facetName,
                    selected = selected,
                    unselectedIcon = R.drawable.ic_label_24,
                    onTap = {
                        openListGenresAndTags(
                            context = context,
                            filter = filter,
                            rescue = rescue,
                            availableGenres = availableGenres,
                            availableTags = availableTags,
                            onChanged = ::notifyAndSync,
                        )
                    },
                    onClear = if (selected) ({
                        filter.genres.clear()
                        filter.excludedGenres.clear()
                        filter.tags.clear()
                        filter.excludedTags.clear()
                        notifyAndSync()
                    }) else null,
                ).apply {
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (260 * context.resources.displayMetrics.density).toInt()
                }
            }
            if (adultEnabled) {
                binaryChip(inflater, b.searchFiltersPrimary, context.getString(R.string.adult), filter.adultOnly) {
                    filter.adultOnly = !filter.adultOnly
                    notifyAndSync()
                }
            }

            b.searchFiltersPickers.removeAllViews()
            val fmtFacet = context.getString(R.string.format)
            val fmtValue = filter.format?.let(::pretty)
            dropdownChip(
                inflater = inflater,
                group = b.searchFiltersPickers,
                facetName = fmtFacet,
                label = fmtValue ?: fmtFacet,
                selected = fmtValue != null,
                onTap = {
                    openListFormat(context, availableFormats, filter.format, host = host) { picked ->
                        filter.format = picked
                        notifyAndSync()
                    }
                },
                onClear = if (fmtValue != null) ({
                    filter.format = null
                    notifyAndSync()
                }) else null,
            )
            val yearFacet = context.getString(R.string.year)
            val yearVal = filter.year
            dropdownChip(
                inflater = inflater,
                group = b.searchFiltersPickers,
                facetName = yearFacet,
                label = yearVal?.toString() ?: yearFacet,
                selected = yearVal != null,
                onTap = {
                    openListYear(context, yearVal, maxYear, host = host) { picked ->
                        filter.year = picked
                        notifyAndSync()
                    }
                },
                onClear = if (yearVal != null) ({
                    filter.year = null
                    notifyAndSync()
                }) else null,
            )

            statusRow?.sync()
        }

        b.searchFiltersReset.setOnClickListener {
            filter.clearFilters(keepQuery = true)
            notifyAndSync()
        }
        b.searchFiltersApply.setOnClickListener { dialog.dismiss() }

        sync()

        dialog.setContentView(container)
        val basePadding = b.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = basePadding + nav)
            insets
        }
        dialog.setTitle(b.searchFiltersTitle.text)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow))
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    /** Binary on/off M3 filter chip (e.g. Adult). */
    private fun binaryChip(
        inflater: LayoutInflater,
        group: ChipGroup,
        label: CharSequence,
        checked: Boolean,
        onClick: () -> Unit,
    ): Chip {
        val chip = inflater.inflate(R.layout.item_picker_filter_chip, group, false) as Chip
        chip.id = View.generateViewId()
        chip.text = label
        chip.contentDescription = label
        chip.isChecked = checked
        chip.setOnClickListener {
            chip.isChecked = checked
            onClick()
        }
        group.addView(chip)
        return chip
    }

    /** M3 dropdown chip with one touch target: no checkmark; selected state is tonal fill + value + ▾. */
    internal fun dropdownChip(
        inflater: LayoutInflater,
        group: ViewGroup,
        facetName: String,
        label: CharSequence,
        selected: Boolean,
        @DrawableRes unselectedIcon: Int? = null,
        onTap: () -> Unit,
        onClear: (() -> Unit)? = null,
    ): Chip {
        val chip = inflater.inflate(R.layout.item_filter_dropdown_chip, group, false) as Chip
        chip.id = View.generateViewId()
        chip.setDropdownText(label)
        chip.isChecked = selected
        chip.isCheckedIconVisible = false
        if (unselectedIcon != null) {
            chip.setChipIconResource(unselectedIcon)
            chip.isChipIconVisible = true
            val iconAttr = if (selected) {
                com.google.android.material.R.attr.colorOnSecondaryContainer
            } else {
                com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            chip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(chip, iconAttr))
        } else {
            chip.isChipIconVisible = false
        }
        chip.contentDescription = if (selected) {
            chip.context.getString(R.string.search_filter_selected_cd, facetName, label)
        } else {
            facetName
        }
        chip.setOnClickListener {
            // Selection comes from filters, not from the tap: cancelling a picker keeps current state.
            chip.isChecked = selected
            onTap()
        }
        if (onClear != null) {
            chip.setOnLongClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onClear()
                true
            }
        } else {
            chip.isLongClickable = false
        }
        group.addView(chip)
        return chip
    }

    fun listSortLabel(context: Context, sort: ListSort): String = when (sort) {
        ListSort.DEFAULT -> context.getString(R.string.list_sort_default)
        ListSort.SCORE -> context.getString(R.string.list_sort_score)
        ListSort.TITLE -> context.getString(R.string.list_sort_title)
        ListSort.RELEASE -> context.getString(R.string.list_sort_release)
        ListSort.UPDATED -> context.getString(R.string.list_sort_updated)
    }

    fun openListSort(
        context: Context,
        current: ListSort,
        rescue: Boolean,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (ListSort) -> Unit,
    ): BottomSheetDialog? {
        val sorts = buildList {
            add(ListSort.DEFAULT)
            add(ListSort.SCORE)
            add(ListSort.TITLE)
            add(ListSort.RELEASE)
            if (!rescue) add(ListSort.UPDATED)
        }
        val options = sorts.map { SearchFilterPickers.Option(it.name, listSortLabel(context, it)) }
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_sort),
            primaryOptions = options,
            selectedKey = current.name,
            allowClear = false,
        ) { picked ->
            val next = ListSort.entries.firstOrNull { it.name == picked } ?: ListSort.DEFAULT
            onPick(next)
        }
    }

    fun openListFormat(
        context: Context,
        formats: List<String>,
        selected: String?,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (String?) -> Unit,
    ): BottomSheetDialog? {
        val options = formats.map { SearchFilterPickers.Option(it, pretty(it)) }
        val matched = SearchFilterPolicy.findMatchingKey(formats, selected)
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.format),
            primaryOptions = options,
            selectedKey = matched,
        ) { picked -> onPick(picked) }
    }

    fun openListStatus(
        context: Context,
        statuses: List<String>,
        selected: String?,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (String?) -> Unit,
    ): BottomSheetDialog? {
        val options = statuses.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
        val matched = selected?.replace(" ", "_")
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.list_filter_release_status),
            primaryOptions = options,
            selectedKey = matched,
        ) { picked -> onPick(picked) }
    }

    fun openListYear(
        context: Context,
        selected: Int?,
        maxYear: Int? = null,
        host: SearchFilterPickers.PickerHost? = null,
        onPick: (Int?) -> Unit,
    ): BottomSheetDialog? {
        val topYear = maxYear ?: (java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1)
        return SearchFilterPickers.showYearGrid(
            context = context,
            selectedYear = selected,
            maxYear = topYear,
            host = host,
            onPick = onPick,
        )
    }

    fun openListGenresAndTags(
        context: Context,
        filter: UserListFilter,
        rescue: Boolean,
        availableGenres: List<String>,
        availableTags: List<String>,
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        val bridge = AniMangaSearchResults(
            type = "ANIME",
            isAdult = filter.adultOnly,
            genres = filter.genres.toMutableList().ifEmpty { null },
            excludedGenres = filter.excludedGenres.toMutableList().ifEmpty { null },
            tags = filter.tags.toMutableList().ifEmpty { null },
            excludedTags = filter.excludedTags.toMutableList().ifEmpty { null },
            results = mutableListOf(),
            hasNextPage = false,
        )
        return GenreTagSheet.show(
            context = context,
            filters = bridge,
            rescue = rescue,
            availableGenres = availableGenres,
            availableTags = availableTags,
            onChanged = {
                filter.genres = bridge.genres.orEmpty().toMutableList()
                filter.excludedGenres = bridge.excludedGenres.orEmpty().toMutableList()
                filter.tags = bridge.tags.orEmpty().toMutableList()
                filter.excludedTags = bridge.excludedTags.orEmpty().toMutableList()
                onChanged()
            },
        )
    }

    // ---- Shared pickers & formatters (used by both SearchFiltersSheet and SearchFilterChips) ----

    fun sortLabel(context: Context, key: String): String {
        val labels = context.resources.getStringArray(R.array.sort_by).toList()
        val idx = Anilist.sortBy.indexOf(key)
        return if (idx >= 0) labels.getOrElse(idx) { key } else key
    }

    fun listLabel(context: Context, onList: Boolean?): String? = when (onList) {
        true -> context.getString(R.string.filter_on_list_in)
        false -> context.getString(R.string.filter_on_list_not_in)
        null -> null
    }

    fun countryLabel(context: Context, code: String?): String? {
        if (code == null) return null
        val idx = COUNTRY_CODES.indexOf(code)
        return if (idx >= 0) context.getString(COUNTRY_LABEL_RES[idx]) else code
    }

    fun pretty(raw: String): String = SearchFilterPolicy.pretty(raw)

    fun openSort(context: Context, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val labels = context.resources.getStringArray(R.array.sort_by).toList()
        val options = Anilist.sortBy.indices.map { i ->
            SearchFilterPickers.Option(
                key = Anilist.sortBy[i],
                label = labels.getOrElse(i) { Anilist.sortBy[i] },
            )
        }
        val current = f.sort ?: DEFAULT_SORT
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_sort),
            primaryOptions = options,
            selectedKey = current,
            allowClear = false,
        ) { picked ->
            f.sort = SearchFilterPolicy.normalizeSort(picked)
            onChanged()
        }
    }

    fun openFormat(context: Context, anime: Boolean, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val formats = if (anime) Anilist.animeFormats else Anilist.mangaFormats
        val options = formats.map { SearchFilterPickers.Option(it, pretty(it)) }
        val selected = SearchFilterPolicy.findMatchingKey(formats, f.format)
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.format),
            primaryOptions = options,
            selectedKey = selected,
        ) { picked ->
            f.format = picked
            onChanged()
        }
    }

    fun openStatus(context: Context, anime: Boolean, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val statuses = if (anime) Anilist.animeStatus else Anilist.mangaStatus
        val options = statuses.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
        val selected = f.status?.replace(" ", "_")
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_status),
            primaryOptions = options,
            selectedKey = selected,
        ) { picked ->
            f.status = picked
            onChanged()
        }
    }

    fun openYear(context: Context, anime: Boolean, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val current = if (anime) f.seasonYear else f.startYear
        return SearchFilterPickers.showYearGrid(
            context = context,
            host = host,
            selectedYear = current,
        ) { picked ->
            if (anime) f.seasonYear = picked else f.startYear = picked
            onChanged()
        }
    }

    fun openSeason(context: Context, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val options = Anilist.seasons.map { SearchFilterPickers.Option(it, pretty(it)) }
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.season),
            primaryOptions = options,
            selectedKey = f.season,
        ) { picked ->
            f.season = picked
            onChanged()
        }
    }

    fun openList(context: Context, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val options = listOf(
            SearchFilterPickers.Option("IN", context.getString(R.string.filter_on_list_in)),
            SearchFilterPickers.Option("NOT_IN", context.getString(R.string.filter_on_list_not_in)),
        )
        val selected = when (f.onList) {
            true -> "IN"
            false -> "NOT_IN"
            null -> null
        }
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.list),
            primaryOptions = options,
            selectedKey = selected,
        ) { picked ->
            f.onList = when (picked) {
                "IN" -> true
                "NOT_IN" -> false
                else -> null
            }
            onChanged()
        }
    }

    fun openSource(
        context: Context,
        f: AniMangaSearchResults,
        onChanged: () -> Unit,
        anime: Boolean = true,
        host: SearchFilterPickers.PickerHost? = null,
    ): BottomSheetDialog? {
        val partition = SearchFilterPolicy.sourceGroups(Anilist.source, anime)
        val primary = partition.common.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
        val more = partition.more.map { SearchFilterPickers.Option(it.replace(" ", "_"), pretty(it)) }
        val selected = f.source?.replace(" ", "_")
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.source),
            primaryOptions = primary,
            selectedKey = selected,
            moreOptions = more,
            moreTitle = context.getString(R.string.search_filters_more_sources),
        ) { picked ->
            f.source = picked
            onChanged()
        }
    }

    fun openCountry(context: Context, f: AniMangaSearchResults, host: SearchFilterPickers.PickerHost? = null, onChanged: () -> Unit): BottomSheetDialog? {
        val options = COUNTRY_CODES.indices.map { i ->
            SearchFilterPickers.Option(COUNTRY_CODES[i], context.getString(COUNTRY_LABEL_RES[i]))
        }
        return SearchFilterPickers.showOptions(
            context = context,
            host = host,
            title = context.getString(R.string.chip_country),
            primaryOptions = options,
            selectedKey = f.countryOfOrigin,
        ) { picked ->
            f.countryOfOrigin = picked
            onChanged()
        }
    }
}
