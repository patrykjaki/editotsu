package ani.dantotsu.home

import android.app.Activity
import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistCacheCategory
import ani.dantotsu.connections.anilist.AnilistCacheSpec
import ani.dantotsu.databinding.ItemHomeRowBinding
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.SearchFilterPolicy
import ani.dantotsu.sections.OwnRow
import ani.dantotsu.sections.OwnRowState
import ani.dantotsu.sections.OwnRows
import ani.dantotsu.sections.RowSearch
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast

/** Reads and saves the rows someone made for Home, and the order of all rows. */
object OwnRowPrefs {
    var rows: List<OwnRow>
        get() = OwnRows.read(PrefManager.getVal(PrefName.HomeOwnRows))
        set(rows) = PrefManager.setVal(PrefName.HomeOwnRows, OwnRows.write(rows))

    fun order(): List<Int> =
        OwnRows.arrange(HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder)), rows)

    fun saveOrder(order: List<Int>) {
        val (builtIn, own) = OwnRows.split(order, rows)
        PrefManager.setVal(PrefName.HomeLayoutOrder, builtIn)
        if (own != rows) rows = own
    }

    fun remove(id: Int) {
        rows = rows.filterNot { it.id == id }
    }

    /** False, with a message, when there are as many as Home can have. */
    fun add(activity: Activity, row: OwnRow): Boolean {
        val more = OwnRows.add(rows, row)
        if (more == null) {
            toast(activity.getString(R.string.home_rows_full, OwnRows.MAX))
            return false
        }
        rows = more
        Refresh.activity[1]?.value = true
        return true
    }
}

fun AniMangaSearchResults.toRowSearch() = RowSearch(
    text = search?.trim()?.ifEmpty { null },
    sort = SearchFilterPolicy.normalizeSort(sort),
    genres = genres.orEmpty().toList(),
    excludedGenres = excludedGenres.orEmpty().toList(),
    tags = tags.orEmpty().toList(),
    excludedTags = excludedTags.orEmpty().toList(),
    format = format,
    status = status,
    source = source,
    country = countryOfOrigin,
    season = season,
    year = if (type == "ANIME") seasonYear else startYear,
    onList = onList,
    adult = isAdult,
)

private fun RowSearch.toFilters(anime: Boolean) = AniMangaSearchResults(
    type = if (anime) "ANIME" else "MANGA",
    isAdult = adult,
    onList = onList,
    perPage = TITLES,
    countryOfOrigin = country,
    sort = sort,
    genres = genres.toMutableList(),
    excludedGenres = excludedGenres.toMutableList(),
    tags = tags.toMutableList(),
    excludedTags = excludedTags.toMutableList(),
    status = status,
    source = source,
    format = format,
    seasonYear = year.takeIf { anime },
    startYear = year.takeUnless { anime },
    season = season,
    search = text,
    results = mutableListOf(),
    hasNextPage = false,
)

private const val TITLES = 25
private const val FRESH_MS = 6 * 60 * 60_000L

/** The titles of the own rows, while the app is open; the answers behind them are cached on the disk. */
class OwnRowsViewModel : ViewModel() {
    private val states = MutableLiveData<Map<OwnRow, OwnRowState<Media>>>(emptyMap())
    val shown: LiveData<Map<OwnRow, OwnRowState<Media>>> = states
    private var pulledAt: Long? = null

    /** One request for each search and one for the lists of a type, and none while the last answer is fresh. */
    suspend fun load(pulled: Boolean) {
        val rows = OwnRowPrefs.rows.map { it.copy(place = 0) }
        val now = System.currentTimeMillis()
        val again = pulled && OwnRows.reloadOnPull(pulledAt, now)
        if (again) pulledAt = now
        val done = states.value.orEmpty().filterKeys { it in rows }.toMutableMap()
        fun show(row: OwnRow, titles: List<Media>?) {
            done[row] = OwnRowState.next(done[row], titles)
            states.postValue(done.toMap())
        }
        states.postValue(done.toMap())
        rows.forEach { row -> row.search?.let { show(row, search(it, row.anime, again)) } }
        rows.filter { it.list != null }.groupBy { it.anime }.forEach { (anime, ofType) ->
            val lists = Anilist.query.customLists(anime, spec(AnilistCacheCategory.USER_LIST, "lists_$anime"), again)
            ofType.forEach { row -> show(row, lists?.let { it[row.list].orEmpty().take(TITLES) }) }
        }
    }

    private suspend fun search(search: RowSearch, anime: Boolean, again: Boolean): List<Media>? {
        // adult titles were switched off after the row was made
        if (!Anilist.adult && SearchFilterPolicy.searchesAdult(search.adult, search.genres)) return emptyList()
        return Anilist.query.searchAniManga(
            search.toFilters(anime), page = 1, cacheSpec = spec(AnilistCacheCategory.SEARCH, "search_${anime}_$search"), bypassCache = again,
        )?.results
    }

    /** An answer belongs to the account that asked. */
    private fun spec(category: AnilistCacheCategory, key: String) = AnilistCacheSpec(
        category = category,
        freshTtlMs = FRESH_MS,
        persistToDisk = true,
        cacheKeyOverride = "own_row_${Anilist.userid}_$key",
    )
}

/** The views of the own rows on Home. */
class OwnHomeRows(
    private val activity: FragmentActivity,
    private val page: ViewGroup,
    private val model: OwnRowsViewModel,
    /** Puts the titles into a row, the way every row of Home does. */
    private val fill: (RecyclerView, RecyclerView.Adapter<*>) -> Unit,
    /** Lets a new row be dragged by its title. */
    private val onAdded: (ItemHomeRowBinding) -> Unit,
) {
    private val views = LinkedHashMap<Int, ItemHomeRowBinding>()
    private val filled = HashMap<Int, OwnRowState<Media>>()

    val anyShown get() = views.values.any { it.root.isVisible }

    fun observe(owner: LifecycleOwner) = model.shown.observe(owner) { show() }

    fun view(id: Int): ViewGroup? = views[id]?.root

    fun idOf(view: ViewGroup): Int? = views.entries.firstOrNull { it.value.root === view }?.key

    /** Makes the views fit the saved rows. AniList is what fills them, so without it there are none. */
    fun sync() {
        val rows = OwnRowPrefs.rows
        (views.keys - rows.map { it.id }.toSet()).forEach { id ->
            page.removeView(views.remove(id)?.root)
            filled -= id
        }
        rows.filter { it.id !in views }.forEach { row ->
            val b = ItemHomeRowBinding.inflate(LayoutInflater.from(activity), page, false)
            // every row has the same view ids, so the page would restore them all to one place
            b.homeRowRecycler.isSaveEnabled = false
            page.addView(b.root)
            views[row.id] = b
            onAdded(b)
        }
        show()
    }

    private fun show() {
        val states = model.shown.value.orEmpty()
        val rescue: Boolean = PrefManager.getVal(PrefName.RescueMode)
        OwnRowPrefs.rows.forEach { row ->
            val b = views[row.id] ?: return@forEach
            b.root.isVisible = !rescue
            b.homeRowTitle.text = row.name
            val state = states[row.copy(place = 0)] ?: OwnRowState.Loading
            b.homeRowSkeleton.isVisible = state == OwnRowState.Loading
            b.homeRowEmpty.isVisible = state == OwnRowState.Empty || state == OwnRowState.Failed
            b.homeRowEmpty.setText(if (state == OwnRowState.Failed) R.string.home_row_failed else R.string.nothing_here)
            b.homeRowRecycler.isVisible = state is OwnRowState.Items
            b.homeRowMore.isVisible = state is OwnRowState.Items
            if (state !is OwnRowState.Items || filled[row.id] === state) return@forEach
            filled[row.id] = state
            val titles = ArrayList(state.items)
            fill(b.homeRowRecycler, MediaAdaptor(0, titles, activity))
            b.homeRowMore.contentDescription = row.name
            b.homeRowMore.setSafeOnClickListener {
                MediaListViewActivity.passedMedia = titles
                activity.startActivity(Intent(activity, MediaListViewActivity::class.java).putExtra("title", row.name))
            }
        }
    }
}
