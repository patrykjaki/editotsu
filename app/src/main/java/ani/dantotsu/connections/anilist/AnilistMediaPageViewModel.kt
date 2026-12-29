package ani.dantotsu.connections.anilist

import androidx.annotation.StringRes
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** A row of titles on the Anime or Manga page: its name in AniList's answer and MyAnimeList's ranking for it. */
enum class HomeRail(val key: String, val malRanking: String, @StringRes val title: Int) {
    UPDATED("recentUpdates", "airing", R.string.updated),
    MOVIES("trendingMovies", "bypopularity", R.string.trending_movies),
    MANGA("trendingManga", "manga", R.string.trending_manga),
    MANHWA("trendingManhwa", "manhwa", R.string.trending_manhwa),
    NOVEL("trendingNovel", "novels", R.string.trending_novel),
    TOP_RATED("topRated", "all", R.string.top_rated),
    MOST_FAVOURITE("mostFav", "favorite", R.string.most_favourite),
}

/** The Anime or Manga page: the trending carousel, its rails, and the endless popular list. */
abstract class AnilistMediaPageViewModel(val type: String, val rails: List<HomeRail>) : ViewModel() {
    protected val isAnime = type == "ANIME"
    protected val rescueMode: Boolean get() = PrefManager.getVal(PrefName.RescueMode)
    protected val adultOnly: Boolean get() = PrefManager.getVal(PrefName.AdultOnly)

    protected abstract fun peekCache(onList: Boolean): Pair<Map<String, ArrayList<Media>>, Boolean>?
    protected abstract suspend fun fetch(onList: Boolean, forceRefresh: Boolean): Map<String, ArrayList<Media>>
    protected abstract suspend fun loadTrendingFromMAL()

    /** What the popular list shows; kept here so it survives the page being made again. */
    val popularShown = AniMangaSearchResults(
        type,
        isAdult = false,
        onList = false,
        results = mutableListOf(),
        hasNextPage = true,
        sort = Anilist.sortBy[1],
    )
    var loaded: Boolean = false

    protected val trendingData = MutableLiveData<MutableList<Media>>(null)
    val trending: LiveData<MutableList<Media>> = trendingData

    private val popularData = MutableLiveData<AniMangaSearchResults?>(null)
    val popular: LiveData<AniMangaSearchResults?> = popularData

    private val railData = rails.associateWith { MutableLiveData<MutableList<Media>>(null) }
    fun rail(rail: HomeRail): LiveData<MutableList<Media>> = railData.getValue(rail)

    /** False when nothing could be loaded; what is shown stays. */
    suspend fun loadPopular(onList: Boolean): Boolean {
        return showPopular(
            if (rescueMode) popularFromMAL(page = 1, onList = onList)
            else Anilist.query.searchAniManga(
                type,
                onList = if (onList) null else false,
                sort = Anilist.sortBy[1],
                adultOnly = adultOnly,
            )
        )
    }

    /** False when the page could not be loaded. */
    suspend fun loadNextPage(): Boolean {
        val next = popularShown.page + 1
        return showPopular(
            if (rescueMode) popularFromMAL(next, popularShown.onList)
            else Anilist.query.searchAniManga(popularShown, next, adultOnly)
        )
    }

    private fun showPopular(found: AniMangaSearchResults?): Boolean {
        if (found != null) popularData.postValue(found)
        return found != null
    }

    private suspend fun ranking(name: String, limit: Int, offset: Int = 0) =
        if (isAnime) MAL.query.getAnimeRanking(name, limit, offset) else MAL.query.getMangaRanking(name, limit, offset)

    private suspend fun popularFromMAL(page: Int, onList: Boolean?): AniMangaSearchResults? {
        val limit = 50
        val answer = ranking("bypopularity", limit, offset = (page - 1) * limit) ?: return null
        val found = answer.data.map { Media(it.node, isAnime) }
        return AniMangaSearchResults(
            type = type,
            isAdult = false,
            page = page,
            onList = onList,
            results = (if (onList == false) found.filter { it.userStatus == null } else found).toMutableList(),
            hasNextPage = answer.paging?.next != null,
        )
    }

    protected open fun showTrending(list: MutableList<Media>) = trendingData.postValue(list)

    private fun show(lists: Map<String, ArrayList<Media>>, onList: Boolean) {
        railData.forEach { (rail, data) -> lists[rail.key]?.let(data::postValue) }
        lists["trending"]?.let(::showTrending)
        lists["popular"]?.let {
            popularData.postValue(
                AniMangaSearchResults(
                    type = type,
                    isAdult = adultOnly,
                    onList = onList,
                    results = it,
                    hasNextPage = true,
                    page = 1,
                    sort = Anilist.sortBy[1],
                )
            )
        }
    }

    /** Fills the page, from the cache first unless [forceRefresh]; false when there is nothing to show. */
    open suspend fun loadAll(onList: Boolean, forceRefresh: Boolean = false): Boolean {
        if (rescueMode) {
            loadAllFromMAL(onList)
            return true
        }
        val cached = if (forceRefresh) null else peekCache(onList)
        if (cached != null) {
            val (lists, isFresh) = cached
            show(lists, onList)
            if (!isFresh) viewModelScope.launch(Dispatchers.IO) {
                try {
                    val fresh = fetch(onList, forceRefresh = true)
                    if (fresh.isNotEmpty()) show(fresh, onList)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            return true
        }
        val lists = fetch(onList, forceRefresh)
        if (lists.isEmpty()) return railData.getValue(rails.first()).value != null || trendingData.value != null
        show(lists, onList)
        return true
    }

    private suspend fun loadAllFromMAL(onList: Boolean) {
        tryWithSuspend { loadTrendingFromMAL() }
        railData.forEach { (rail, data) ->
            tryWithSuspend {
                ranking(rail.malRanking, 15)?.data?.let { found ->
                    data.postValue(found.map { Media(it.node, isAnime) }.toMutableList())
                }
            }
        }
        // Nothing to show: an empty last page ends the loading.
        if (tryWithSuspend { loadPopular(onList) } != true && popularShown.results.isEmpty()) {
            popularData.postValue(AniMangaSearchResults(type, isAdult = false, onList = onList, results = mutableListOf(), hasNextPage = false))
        }
    }
}

class AnilistMangaViewModel : AnilistMediaPageViewModel(
    "MANGA",
    listOf(HomeRail.MANGA, HomeRail.MANHWA, HomeRail.NOVEL, HomeRail.TOP_RATED, HomeRail.MOST_FAVOURITE),
) {
    override fun peekCache(onList: Boolean) = Anilist.query.peekMangaListCache(onList)
    override suspend fun fetch(onList: Boolean, forceRefresh: Boolean) =
        Anilist.query.loadMangaList(onList, forceRefresh = forceRefresh)

    override suspend fun loadTrendingFromMAL() {
        val found = MAL.jikan.getTopManga(filter = "publishing", limit = 10)
        trendingData.postValue(found?.data?.map { Media(it, false) }?.toMutableList())
    }
}

class AnilistAnimeViewModel : AnilistMediaPageViewModel(
    "ANIME",
    listOf(HomeRail.UPDATED, HomeRail.MOVIES, HomeRail.TOP_RATED, HomeRail.MOST_FAVOURITE),
) {
    private val seasonCache = ConcurrentHashMap<String, MutableList<Media>>()

    /** The season [trending] holds, set before each post, so the season buttons can follow it. */
    @Volatile
    var shownSeason = THIS_SEASON
        private set

    override fun peekCache(onList: Boolean) = Anilist.query.peekAnimeListCache(onList)
    override suspend fun fetch(onList: Boolean, forceRefresh: Boolean) =
        Anilist.query.loadAnimeList(onList, forceRefresh = forceRefresh)

    override suspend fun loadTrendingFromMAL() {
        loadTrending(THIS_SEASON)
    }

    private fun cacheKey(season: Int) = "$season:$rescueMode:$adultOnly"

    override fun showTrending(list: MutableList<Media>) {
        seasonCache[cacheKey(THIS_SEASON)] = list
        shownSeason = THIS_SEASON
        super.showTrending(list)
    }

    override suspend fun loadAll(onList: Boolean, forceRefresh: Boolean): Boolean {
        if (forceRefresh) seasonCache.clear()
        return super.loadAll(onList, forceRefresh)
    }

    /** Loads season [i] (0 previous, 1 current, 2 next); false when nothing could be shown for it. */
    suspend fun loadTrending(i: Int): Boolean {
        val key = cacheKey(i)
        val list = seasonCache[key] ?: if (rescueMode) seasonFromMAL(i) else seasonFromAnilist(i)
        if (list.isNullOrEmpty()) return false
        seasonCache[key] = list
        // A newer chip tap cancelled this load: keep the result, don't show it.
        currentCoroutineContext().ensureActive()
        shownSeason = i
        trendingData.postValue(list)
        return true
    }

    private suspend fun seasonFromMAL(i: Int): MutableList<Media>? {
        val found = when (i) {
            0 -> Anilist.currentSeasons[0].let { (season, year) ->
                MAL.jikan.getSeason(year, season.lowercase(), limit = 12)
            }
            2 -> MAL.jikan.getSeasonUpcoming(limit = 12)
            else -> MAL.jikan.getSeasonNow(limit = 12)
        }
        return found?.data?.map { Media(it, true) }?.toMutableList()
    }

    private suspend fun seasonFromAnilist(i: Int): MutableList<Media>? {
        val (season, year) = Anilist.currentSeasons[i]
        return Anilist.query.searchAniManga(
            type,
            perPage = 12,
            sort = Anilist.sortBy[2],
            season = season,
            seasonYear = year,
            hd = true,
            adultOnly = adultOnly,
        )?.results
    }

    private companion object {
        const val THIS_SEASON = 1
    }
}
