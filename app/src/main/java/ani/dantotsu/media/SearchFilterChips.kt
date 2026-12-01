package ani.dantotsu.media

import android.content.res.ColorStateList
import ani.dantotsu.others.labelWithActiveCount
import android.view.LayoutInflater
import android.view.ViewGroup
import ani.dantotsu.others.ChipRowTransition
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import ani.dantotsu.others.setClearableText
import androidx.appcompat.content.res.AppCompatResources
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors

/**
 * The row under the search bar, one row whatever is being searched:
 * 1. All: every type as a chip.
 * 2. One type: the others fold away and tapping it unfolds them again. Anime and manga are followed
 *    by `Filters` (with a count when any is set, opens [SearchFiltersSheet]) and a removable chip
 *    for each filter that's set (tap opens its picker, × clears it).
 * [ChipRowTransition] moves the chips between the two.
 */
class SearchFilterChips(
    private val activity: SearchActivity,
    private val row: LinearLayout,
    private val type: SearchType,
    private val currentQuery: () -> String,
    /** Anime/manga filters; null for All, characters, staff, studios and users (type chip only). */
    private val filters: AniMangaSearchResults?,
    private val onChanged: () -> Unit,
) {
    private val anime = type == SearchType.ANIME
    private val rescue: Boolean = PrefManager.getVal(PrefName.RescueMode)

    fun build() {
        transition = ChipRowTransition(row)
        if (folded) {
            typeChip(type)
            filters?.let {
                filtersButtonChip(it)
                addActiveFilterChips(it)
            }
        } else {
            TYPES.keys.forEach(::typeChip)
        }
        transition.commit()
        if (!rowBuilt) (row.parent as? HorizontalScrollView)?.smoothScrollTo(0, 0)
        rowBuilt = true
    }

    /** The row only goes back to its start when the type changes, not whenever a filter does. */
    private var rowBuilt = false

    private val folded = type != SearchType.ALL

    private lateinit var transition: ChipRowTransition

    /** The chip for [key] if the row already shows it (it springs to its new place), else a new one. */
    private fun chip(key: String, layout: Int): Chip =
        transition.chip(key) { LayoutInflater.from(activity).inflate(layout, row, false) } as Chip

    private fun typeChip(of: SearchType) {
        val name = activity.getString(TYPES.getValue(of))
        val selected = of == type
        val chip = chip("type:$of", R.layout.item_search_chip)
        if (folded) chip.setClearableText(name) else chip.text = name
        chip.contentDescription = if (selected) activity.getString(R.string.search_type_of, name) else name
        chip.isCheckedIconVisible = false
        chip.isChecked = selected
        chip.setOnClickListener {
            chip.isChecked = selected
            val next = if (folded) SearchType.ALL else of
            if (next == type) return@setOnClickListener
            val query = currentQuery()
            activity.switchToType(
                nextType = next,
                query = query.takeIf { it.isNotBlank() },
                autoSearch = query.isNotBlank(),
            )
        }
    }

    /** Single entry point to the unified Filters sheet; displays a live count when any filter is set. */
    private fun filtersButtonChip(f: AniMangaSearchResults) {
        val count = SearchStatePolicy.activeFilterCount(f)
        val label = activity.getString(R.string.search_filters)
        val chip = chip("filters", R.layout.item_search_chip)
        chip.text = if (count > 0) activity.labelWithActiveCount(label, count) else label
        chip.contentDescription = if (count > 0) "$label $count" else label
        chip.isCheckedIconVisible = false
        chip.chipIcon = AppCompatResources.getDrawable(activity, R.drawable.ic_round_tune_24)
        chip.isChipIconVisible = true
        chip.isChecked = count > 0
        val iconAttr = if (count > 0) {
            com.google.android.material.R.attr.colorOnSecondaryContainer
        } else {
            com.google.android.material.R.attr.colorOnSurfaceVariant
        }
        chip.chipIconTint = ColorStateList.valueOf(MaterialColors.getColor(chip, iconAttr))

        chip.setOnClickListener {
            chip.isChecked = SearchStatePolicy.activeFilterCount(f) > 0
            SearchFiltersSheet.show(activity, type, f, rescue, onChanged)
        }
    }

    /** Emits compact removable input chips ONLY for filters currently set on [f]. */
    private fun addActiveFilterChips(f: AniMangaSearchResults) {
        f.sort?.let { sortKey ->
            val label = activity.getString(
                R.string.search_filter_sort_chip,
                SearchFiltersSheet.sortLabel(activity, sortKey),
            )
            activeInputChip(
                text = label,
                onTap = { SearchFiltersSheet.openSort(activity, f, onChanged = onChanged) },
                onClear = {
                    f.sort = null
                    onChanged()
                },
            )
        }

        f.genres?.toList()?.forEach { genre ->
            activeInputChip(
                text = genre,
                onTap = { GenreTagSheet.show(activity, f, rescue, onChanged = onChanged) },
                onClear = {
                    f.genres?.remove(genre)
                    if (f.genres.isNullOrEmpty()) f.genres = null
                    onChanged()
                },
            )
        }

        f.tags?.toList()?.forEach { tag ->
            activeInputChip(
                text = tag,
                onTap = { GenreTagSheet.show(activity, f, rescue, onChanged = onChanged) },
                onClear = {
                    f.tags?.remove(tag)
                    if (f.tags.isNullOrEmpty()) f.tags = null
                    onChanged()
                },
            )
        }

        f.excludedGenres?.toList()?.forEach { genre ->
            activeInputChip(
                text = "\u2212$genre",
                onTap = { GenreTagSheet.show(activity, f, rescue, onChanged = onChanged) },
                onClear = {
                    f.excludedGenres?.remove(genre)
                    if (f.excludedGenres.isNullOrEmpty()) f.excludedGenres = null
                    onChanged()
                },
            )
        }

        f.excludedTags?.toList()?.forEach { tag ->
            activeInputChip(
                text = "\u2212$tag",
                onTap = { GenreTagSheet.show(activity, f, rescue, onChanged = onChanged) },
                onClear = {
                    f.excludedTags?.remove(tag)
                    if (f.excludedTags.isNullOrEmpty()) f.excludedTags = null
                    onChanged()
                },
            )
        }

        f.format?.let { fmt ->
            activeInputChip(
                text = SearchFiltersSheet.pretty(fmt),
                onTap = { SearchFiltersSheet.openFormat(activity, anime, f, onChanged = onChanged) },
                onClear = {
                    f.format = null
                    onChanged()
                },
            )
        }

        f.status?.let { st ->
            activeInputChip(
                text = SearchFiltersSheet.pretty(st),
                onTap = { SearchFiltersSheet.openStatus(activity, anime, f, onChanged = onChanged) },
                onClear = {
                    f.status = null
                    onChanged()
                },
            )
        }

        val year = if (anime) f.seasonYear else f.startYear
        year?.let { y ->
            activeInputChip(
                text = y.toString(),
                onTap = { SearchFiltersSheet.openYear(activity, anime, f, onChanged = onChanged) },
                onClear = {
                    if (anime) f.seasonYear = null else f.startYear = null
                    onChanged()
                },
            )
        }

        f.season?.let { season ->
            activeInputChip(
                text = SearchFiltersSheet.pretty(season),
                onTap = { SearchFiltersSheet.openSeason(activity, f, onChanged = onChanged) },
                onClear = {
                    f.season = null
                    onChanged()
                },
            )
        }

        f.onList?.let { onList ->
            val label = SearchFiltersSheet.listLabel(activity, onList) ?: return@let
            activeInputChip(
                text = label,
                onTap = { SearchFiltersSheet.openList(activity, f, onChanged = onChanged) },
                onClear = {
                    f.onList = null
                    onChanged()
                },
            )
        }

        f.source?.let { src ->
            activeInputChip(
                text = SearchFiltersSheet.pretty(src),
                onTap = { SearchFiltersSheet.openSource(activity, f, onChanged, anime) },
                onClear = {
                    f.source = null
                    onChanged()
                },
            )
        }

        f.countryOfOrigin?.let { code ->
            val label = SearchFiltersSheet.countryLabel(activity, code) ?: code
            activeInputChip(
                text = label,
                onTap = { SearchFiltersSheet.openCountry(activity, f, onChanged = onChanged) },
                onClear = {
                    f.countryOfOrigin = null
                    onChanged()
                },
            )
        }

        if (f.isAdult && Anilist.adult) {
            activeInputChip(
                text = activity.getString(R.string.adult),
                onTap = {
                    f.isAdult = false
                    onChanged()
                },
                onClear = {
                    f.isAdult = false
                    onChanged()
                },
            )
        }
    }

    private fun activeInputChip(text: String, onTap: () -> Unit, onClear: () -> Unit) {
        val chip = chip("set:$text", R.layout.item_search_input_chip)
        chip.text = text
        chip.contentDescription = text
        chip.closeIconContentDescription = activity.getString(R.string.remove_filter, text)
        chip.setOnClickListener { onTap() }
        chip.setOnCloseIconClickListener { onClear() }
    }

    companion object {
        private val TYPES = linkedMapOf(
            SearchType.ALL to R.string.all,
            SearchType.ANIME to R.string.anime,
            SearchType.MANGA to R.string.manga,
            SearchType.CHARACTER to R.string.characters,
            SearchType.STAFF to R.string.staff,
            SearchType.STUDIO to R.string.studios,
            SearchType.USER to R.string.users,
        )

        fun pretty(raw: String): String = SearchFiltersSheet.pretty(raw)
    }
}
