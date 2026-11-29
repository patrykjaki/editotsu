package ani.dantotsu.media

import android.view.View
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.others.setDropdownText
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.chip.Chip

/**
 * Shared "Works" section controller for StudioActivity and AuthorActivity:
 * - Default: Popular grid ([MediaAdaptor] in a responsive [GridLayoutManager]).
 * - Newest / Oldest: folded year rows ([YearRowsAdapter] over [WorksOrganizer.buildYearRows]).
 * Uses the app's M3 dropdown chip + [ChoiceSheet.single] pattern.
 */
internal class WorksSectionController(
    private val activity: FragmentActivity,
    private val headerView: View,
    private val sortChip: Chip,
    private val recyclerView: RecyclerView,
    initialSort: WorksSort = WorksSort.POPULAR,
) {
    var currentSort: WorksSort = initialSort
        private set

    private var yearMedia: Map<String, List<Media>> = emptyMap()
    private val sortOptions = listOf(WorksSort.POPULAR, WorksSort.NEWEST, WorksSort.OLDEST)

    init {
        updateChipLabel()
        sortChip.setOnClickListener {
            updateChipLabel()
            val labels = sortOptions.map { ChoiceOption(sortLabel(it)) }
            ChoiceSheet.single(
                context = activity,
                title = activity.getString(R.string.works_sort_title),
                options = labels,
                selected = sortOptions.indexOf(currentSort).coerceAtLeast(0),
            ) { picked ->
                val next = sortOptions.getOrNull(picked) ?: return@single
                if (next == currentSort) return@single
                currentSort = next
                updateChipLabel()
                render()
            }
        }
    }

    fun submit(mediaByYear: Map<String, List<Media>>?) {
        yearMedia = mediaByYear.orEmpty()
        val hasAny = yearMedia.values.any { it.isNotEmpty() }
        headerView.isVisible = hasAny
        recyclerView.isVisible = hasAny
        if (hasAny) {
            render()
        }
    }

    private fun render() {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        when (currentSort) {
            WorksSort.POPULAR -> {
                val screenWidth = activity.resources.displayMetrics.run { widthPixels / density }
                val spanCount = (screenWidth / 124f).toInt().coerceAtLeast(2)
                val gridPad = 8f.px
                recyclerView.updatePadding(left = gridPad, right = gridPad)
                recyclerView.layoutManager = GridLayoutManager(activity, spanCount)
                val popular = WorksOrganizer.sortPopular(yearMedia, rescueMode).toMutableList()
                recyclerView.adapter = MediaAdaptor(0, popular, activity, matchParent = true)
            }

            WorksSort.NEWEST, WorksSort.OLDEST -> {
                recyclerView.updatePadding(left = 0, right = 0)
                recyclerView.layoutManager = LinearLayoutManager(activity)
                val folded = WorksOrganizer.buildYearRows(
                    yearMedia = yearMedia,
                    newestFirst = currentSort == WorksSort.NEWEST,
                    upcomingLabel = activity.getString(R.string.upcoming),
                    rescueMode = rescueMode,
                )
                recyclerView.adapter = YearRowsAdapter(folded, activity)
            }
        }
    }

    private fun updateChipLabel() {
        sortChip.setDropdownText(sortLabel(currentSort))
    }

    private fun sortLabel(sort: WorksSort): String = when (sort) {
        WorksSort.POPULAR -> activity.getString(R.string.works_sort_popular)
        WorksSort.NEWEST -> activity.getString(R.string.newest)
        WorksSort.OLDEST -> activity.getString(R.string.oldest)
    }
}
