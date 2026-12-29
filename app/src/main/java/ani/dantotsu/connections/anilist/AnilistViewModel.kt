package ani.dantotsu.connections.anilist

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.foryou.ForYou
import ani.dantotsu.foryou.ForYouRows
import ani.dantotsu.media.Media
import ani.dantotsu.media.Character
import ani.dantotsu.media.Studio
import ani.dantotsu.media.Author
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import ani.dantotsu.connections.syncPendingProgressUpdates
import ani.dantotsu.connections.syncPendingDeletions
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

suspend fun getUserId(context: Context, block: () -> Unit) {
    // Only fetch Viewer once per session (logout clears Anilist.initialized = false).
    // Checking avatar == null caused duplicate Viewer fetches for accounts without an avatar
    // or during concurrent tab startup.
    if (!Anilist.initialized && PrefManager.getVal<String>(PrefName.AnilistToken) != "") {
        if (Anilist.query.getUserData()) {
            tryWithSuspend {
                if (MAL.token != null && !MAL.query.getUserData())
                    snackString(context.getString(R.string.error_loading_mal_user_data))
            }
        } else if (!Anilist.isRateLimited()) {
            snackString(context.getString(R.string.error_loading_anilist_user_data))
        }
    }
    block.invoke()
}

class AnilistHomeViewModel : ViewModel() {
    private val listImages: MutableLiveData<ArrayList<String?>> =
        MutableLiveData<ArrayList<String?>>(arrayListOf())

    fun getListImages(): LiveData<ArrayList<String?>> = listImages
    suspend fun setListImages() = listImages.postValue(Anilist.query.getBannerImages())

    private val animeContinue: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeContinue(): LiveData<ArrayList<Media>> = animeContinue

    private val animeFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeFav(): LiveData<ArrayList<Media>> = animeFav

    private val watchNext: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getWatchNext(): LiveData<ArrayList<Media>> = watchNext

    private val animePlanned: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimePlanned(): LiveData<ArrayList<Media>> = animePlanned

    private val mangaContinue: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaContinue(): LiveData<ArrayList<Media>> = mangaContinue

    private val mangaFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaFav(): LiveData<ArrayList<Media>> = mangaFav

    private val mangaPlanned: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaPlanned(): LiveData<ArrayList<Media>> = mangaPlanned

    private val recommendation: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getRecommendation(): LiveData<ArrayList<Media>> = recommendation

    private val becauseRows = MutableLiveData<List<ForYouRows.Because>>(emptyList())

    /** "Because you watched ..." rows, shown under [getRecommendation]. */
    fun getBecauseRows(): LiveData<List<ForYouRows.Because>> = becauseRows

    private val recommendationFailed = MutableLiveData(false)

    /** AniList gave no recommendations and none are saved. */
    fun getRecommendationFailed(): LiveData<Boolean> = recommendationFailed

    private fun showsRecommended() =
        HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))[HomeLayoutDefaults.RECOMMENDED]

    /** What the shown rows were ranked without; compared when Home comes back. */
    private var leftOut: Set<Int>? = null

    /** Ranks again after titles were hidden or brought back on another screen. */
    fun followNotInterested() {
        val before = leftOut ?: return
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode) || ForYou.notInterested().ids == before) return
        viewModelScope.launch(Dispatchers.IO) { ForYou.saved()?.let(::postForYou) }
    }

    /** Takes a title that was just marked "Not interested" out of the rows; the result puts it back. */
    fun removeRecommended(media: Media): () -> Unit {
        val lists = listOfNotNull(recommendation.value) + becauseRows.value.orEmpty().map { it.items }
        val places = lists.mapNotNull { list ->
            list.indexOfFirst { it.id == media.id }.takeIf { it >= 0 }?.let { list to it }
        }
        fun show() {
            leftOut = ForYou.notInterested().ids
            recommendation.value?.let { recommendation.value = it }
            becauseRows.value?.let { becauseRows.value = it }
        }
        places.forEach { (list, place) -> list.removeAt(place) }
        show()
        return {
            val shown = listOfNotNull(recommendation.value) + becauseRows.value.orEmpty().map { it.items }
            if (places.all { (list, _) -> shown.any { it === list } }) {
                places.forEach { (list, place) -> list.add(place.coerceAtMost(list.size), media) }
                show()
            } else followNotInterested()
        }
    }

    private fun postForYou(rows: ForYouRows) {
        leftOut = ForYou.notInterested().ids
        recommendationPage = 1
        recommendationHasNextPage = true
        recommendationFailed.postValue(false)
        recommendation.postValue(rows.recommended)
        // the same rows again stay as they are, scrolled where they were
        fun content(because: List<ForYouRows.Because>?) = because?.map { row -> row.source to row.items.map { it.id } }
        if (content(rows.because) != content(becauseRows.value)) becauseRows.postValue(rows.because)
    }

    /** Ranks the saved recommendations again and shows them, or asks AniList for new ones when it is time. */
    suspend fun initForYou(pulled: Boolean) {
        if (!showsRecommended()) return
        try {
            val saved = ForYou.saved()
            val due = saved == null || ForYou.isDue(pulled)
            if (saved != null && (!due || recommendation.value == null)) postForYou(saved)
            if (!due) return
            val rows = ForYou.refresh() ?: saved
            if (rows != null) postForYou(rows) else recommendationFailed.postValue(recommendation.value == null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("Failed to load recommendations: ${e.message}")
            recommendationFailed.postValue(recommendation.value == null)
        }
    }

    // Upstream 8a5eeb40: paginated recommendation loading.
    var recommendationPage: Int = 1
    var recommendationHasNextPage: Boolean = true
    var recommendationLoading: Boolean = false

    suspend fun loadMoreRecommendations(): ArrayList<Media>? {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) return null
        if (!recommendationHasNextPage || recommendationLoading) return null
        recommendationLoading = true
        return try {
            val currentList = recommendation.value ?: arrayListOf()
            val existingIds = currentList.map { it.id }.toMutableSet()
            val addedMedia = arrayListOf<Media>()
            var attempts = 0
            while (addedMedia.isEmpty() && recommendationHasNextPage && attempts < 3) {
                attempts++
                val nextPage = recommendationPage + 1
                val (newMedia, hasNext) = ForYou.more(nextPage)
                recommendationPage = nextPage
                recommendationHasNextPage = hasNext
                val uniqueNew = newMedia.filter { it.id !in existingIds }
                if (uniqueNew.isNotEmpty()) {
                    addedMedia.addAll(uniqueNew)
                    existingIds.addAll(uniqueNew.map { it.id })
                }
            }
            if (addedMedia.isNotEmpty()) {
                currentList.addAll(addedMedia)
                recommendation.postValue(currentList)
            }
            addedMedia
        } catch (e: CancellationException) {
            // V4 Blocker 2: cancellation is not a load failure.
            throw e
        } catch (e: Exception) {
            Logger.log("Failed to load more recommendations: ${e.message}")
            null
        } finally {
            recommendationLoading = false
        }
    }

    private val userStatus: MutableLiveData<ArrayList<User>?> =
        MutableLiveData<ArrayList<User>?>(null)

    fun getUserStatus(): LiveData<ArrayList<User>?> = userStatus
    // Upstream 5ffa682b: pull-to-refresh bypasses the 15-min stories cache.
    // Upstream edb1a9eb: a failed fetch posts empty (not null) so the
    // stories rail resolves instead of spinning forever.
    // M6 HOLD Blocker 2: cancellation is not a fetch result — it
    // propagates and nothing is posted.
    suspend fun initUserStatus(forceRefresh: Boolean = false) {
        val fetched = fetchUserStatusLenient { Anilist.query.getUserStatus(forceRefresh) }
        if (showFetchedStories(shown = userStatus.value, fetched = fetched)) userStatus.postValue(fetched)
    }

    private val hidden: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getHidden(): LiveData<ArrayList<Media>> = hidden

    companion object {
        /** Skip background refetch if home cache was written within the last 2 minutes. */
        private const val HOME_FRESH_TTL_MS = 2 * 60_000L
    }

    /**
     * Loads the home tab data. Returns true if data is available (from fresh fetch or cache)
     * so callers only mark the tab loaded when content is actually shown.
     */
    suspend fun initHomePage(forceRefresh: Boolean = false): Boolean {
        recommendationPage = 1
        recommendationHasNextPage = true
        recommendationLoading = false
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            initHomePageFromMAL()
            return true
        }
        if (!forceRefresh) {
            val cachedWithAge = Anilist.query.loadHomePageCacheWithAge()
            if (cachedWithAge != null) {
                val (cachedRes, ageMs) = cachedWithAge
                Anilist.query.seedBannerImagesFromHome(cachedRes)
                postHomePageData(cachedRes)
                val rows = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))
                if (ageMs >= HOME_FRESH_TTL_MS || !HomeLayoutDefaults.hasEveryRow(cachedRes.keys, rows)) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val freshRes = Anilist.query.initHomePage()
                            if (freshRes.isNotEmpty()) {
                                Anilist.query.saveHomePageCache(freshRes)
                                withContext(Dispatchers.Main) {
                                    postHomePageData(freshRes)
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
                return true
            }
            // Show any older disk snapshot quietly while fresh data loads or waits on 429.
            val staleRes = Anilist.query.loadHomePageCacheStale()
            if (staleRes != null && staleRes.isNotEmpty()) {
                Anilist.query.seedBannerImagesFromHome(staleRes)
                postHomePageData(staleRes)
            }
        }
        val res = Anilist.query.initHomePage()
        if (res.isNotEmpty()) {
            Anilist.query.saveHomePageCache(res)
            postHomePageData(res)
            return true
        }
        return animeContinue.value != null || recommendation.value != null || mangaContinue.value != null
    }

    /** The rows and stories saved last time, without waiting for AniList. Only while nothing is shown yet. */
    fun showSavedHome() {
        if (userStatus.value == null) Anilist.query.savedUserStatus()?.let { userStatus.postValue(it) }
        if (recommendation.value == null && showsRecommended()) {
            viewModelScope.launch(Dispatchers.IO) { ForYou.saved()?.let(::postForYou) }
        }
        if (animeContinue.value != null || mangaContinue.value != null) return
        val saved = Anilist.query.loadHomePageCacheStale()?.takeIf { it.isNotEmpty() } ?: return
        postHomePageData(saved)
    }

    private fun postHomePageData(res: Map<String, ArrayList<Media>>) {
        res["currentAnime"]?.let { animeContinue.postValue(it) }
        res["favoriteAnime"]?.let { animeFav.postValue(it) }
        res["watchNext"]?.let { watchNext.postValue(it) }
        res["currentAnimePlanned"]?.let { animePlanned.postValue(it) }
        res["currentManga"]?.let { mangaContinue.postValue(it) }
        res["favoriteManga"]?.let { mangaFav.postValue(it) }
        res["currentMangaPlanned"]?.let { mangaPlanned.postValue(it) }
        res["hidden"]?.let { hidden.postValue(it) }
    }

    private suspend fun initHomePageFromMAL() {
        hidden.postValue(arrayListOf())
        // Watch next is hidden in rescue mode (MAL only) for now.
        watchNext.postValue(arrayListOf())
        becauseRows.postValue(emptyList())
        recommendationFailed.postValue(false)

        if (MAL.token == null) {
            tryWithSuspend {
                val res = MAL.jikan.getSeasonUpcoming(limit = 15)
                recommendation.postValue(ArrayList(res?.data?.map { Media(it, true) } ?: emptyList()))
            }
            animeFav.postValue(arrayListOf())
            mangaFav.postValue(arrayListOf())
            return
        }

        tryWithSuspend {
            val suggestions = MAL.query.getAnimeSuggestions(limit = 15)
            if (!suggestions?.data.isNullOrEmpty()) {
                recommendation.postValue(ArrayList(suggestions!!.data.map { Media(it.node, true) }))
            } else {
                val res = MAL.jikan.getSeasonUpcoming(limit = 15)
                recommendation.postValue(ArrayList(res?.data?.map { Media(it, true) } ?: emptyList()))
            }
        }

        tryWithSuspend {
            MAL.query.getUserAnimeList(status = "watching", limit = 20)?.data?.let { entries ->
                animeContinue.postValue(ArrayList(entries.map { Media(it, true) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserAnimeList(status = "plan_to_watch", limit = 20)?.data?.let { entries ->
                animePlanned.postValue(ArrayList(entries.map { Media(it, true) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserMangaList(status = "reading", limit = 20)?.data?.let { entries ->
                mangaContinue.postValue(ArrayList(entries.map { Media(it, false) }))
            }
        }
        tryWithSuspend {
            MAL.query.getUserMangaList(status = "plan_to_read", limit = 20)?.data?.let { entries ->
                mangaPlanned.postValue(ArrayList(entries.map { Media(it, false) }))
            }
        }

        val username = MAL.username
        if (!username.isNullOrBlank()) {
            tryWithSuspend {
                val favData = MAL.jikan.getUserFavorites(username)
                if (favData != null) {
                    val favAnime = favData.anime.map { fav ->
                        Media(
                            id = fav.malId,
                            idMAL = fav.malId,
                            name = fav.title,
                            nameRomaji = fav.title ?: "",
                            userPreferredName = fav.title ?: "",
                            cover = fav.images?.jpg?.largeImageUrl ?: fav.images?.jpg?.imageUrl,
                            isAdult = false,
                            anime = Anime(null, null, null),
                        )
                    }
                    animeFav.postValue(ArrayList(favAnime))

                    val favManga = favData.manga.map { fav ->
                        Media(
                            id = fav.malId,
                            idMAL = fav.malId,
                            name = fav.title,
                            nameRomaji = fav.title ?: "",
                            userPreferredName = fav.title ?: "",
                            cover = fav.images?.jpg?.largeImageUrl ?: fav.images?.jpg?.imageUrl,
                            isAdult = false,
                            manga = Manga(),
                        )
                    }
                    mangaFav.postValue(ArrayList(favManga))
                } else {
                    animeFav.postValue(arrayListOf())
                    mangaFav.postValue(arrayListOf())
                }
            }
        } else {
            animeFav.postValue(arrayListOf())
            mangaFav.postValue(arrayListOf())
        }
    }

    suspend fun loadMain(context: FragmentActivity) {
        Anilist.getSavedToken()
        MAL.getSavedToken()
        if (!BuildConfig.FLAVOR.contains("fdroid")) {
            if (PrefManager.getVal(PrefName.CheckUpdate))
                context.lifecycleScope.launch(Dispatchers.IO) {
                    AppUpdater.check(context, false)
                }
        }
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            if (MAL.token != null) tryWithSuspend { MAL.query.getUserData() }
            if (Anilist.genres == null) {
                Anilist.genres = arrayListOf(
                    "Action", "Adventure", "Comedy", "Drama", "Ecchi", "Fantasy",
                    "Horror", "Mecha", "Music", "Mystery", "Psychological", "Romance",
                    "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller",
                    "Shounen", "Shoujo", "Seinen", "Josei", "Isekai", "Harem",
                    "Gourmet", "Historical", "Martial Arts", "Military", "Parody",
                    "School", "Space", "Super Power", "Vampire",
                    "Boys Love", "Girls Love", "Kids", "Samurai"
                )
                PrefManager.setVal(PrefName.GenresList, Anilist.genres!!.toSet())
            }
            withContext(Dispatchers.Main) { genres.value = true }
        } else {
            syncPendingProgressUpdates()
            syncPendingDeletions()
            val ret = Anilist.query.getGenresAndTags()
            withContext(Dispatchers.Main) { genres.value = ret }
        }
    }

    val empty = MutableLiveData<Boolean>(null)

    var loaded: Boolean = false
    val genres: MutableLiveData<Boolean?> = MutableLiveData(null)
}

class AnilistSearch : ViewModel() {

    enum class SearchType {
        ALL, ANIME, MANGA, CHARACTER, STAFF, STUDIO, USER;

        companion object {

            fun SearchType.toAnilistString(): String {
                return when (this) {
                    ALL -> "ALL"
                    ANIME -> "ANIME"
                    MANGA -> "MANGA"
                    CHARACTER -> "CHARACTER"
                    STAFF -> "STAFF"
                    STUDIO -> "STUDIO"
                    USER -> "USER"
                }
            }

            fun fromString(string: String): SearchType {
                return when (string.uppercase()) {
                    "ALL" -> ALL
                    "ANIME" -> ANIME
                    "MANGA" -> MANGA
                    "CHARACTER" -> CHARACTER
                    "STAFF" -> STAFF
                    "STUDIO" -> STUDIO
                    "USER" -> USER
                    else -> throw IllegalArgumentException("Invalid search type")
                }
            }
        }
    }

    var searched = false
    var notSet = true
    lateinit var mixedSearchResults: MixedSearchResults

    /** A fresh All search, or the one already held if it's for the same words. */
    fun startMixedSearch(search: String?) {
        val held = ::mixedSearchResults.isInitialized && !search.isNullOrBlank() &&
            mixedSearchResults.search?.trim() == search.trim()
        if (!held) mixedSearchResults = MixedSearchResults(search = search)
    }

    /** Starts [type] with what All already found for the same words; the search fills in the rest. */
    fun seedFromMixed(type: SearchType, search: String?): Boolean {
        if (!::mixedSearchResults.isInitialized || search.isNullOrBlank()) return false
        val all = mixedSearchResults
        if (all.search?.trim() != search.trim()) return false
        return when (type) {
            SearchType.ALL -> false
            SearchType.ANIME -> aniMangaSearchResults.results.addAll(all.anime)
            SearchType.MANGA -> aniMangaSearchResults.results.addAll(all.manga)
            SearchType.CHARACTER -> characterSearchResults.results.addAll(all.characters)
            SearchType.STUDIO -> studioSearchResults.results.addAll(all.studios)
            SearchType.STAFF -> staffSearchResults.results.addAll(all.staff)
            SearchType.USER -> userSearchResults.results.addAll(all.users)
        }
    }

    private val mixedResult: MutableLiveData<MixedSearchResults?> =
        MutableLiveData<MixedSearchResults?>()

    lateinit var aniMangaSearchResults: AniMangaSearchResults
    private val aniMangaResult: MutableLiveData<AniMangaSearchResults?> =
        MutableLiveData<AniMangaSearchResults?>()

    lateinit var characterSearchResults: CharacterSearchResults
    private val characterResult: MutableLiveData<CharacterSearchResults?> =
        MutableLiveData<CharacterSearchResults?>()

    lateinit var studioSearchResults: StudioSearchResults
    private val studioResult: MutableLiveData<StudioSearchResults?> =
        MutableLiveData<StudioSearchResults?>()

    lateinit var staffSearchResults: StaffSearchResults
    private val staffResult: MutableLiveData<StaffSearchResults?> =
        MutableLiveData<StaffSearchResults?>()

    lateinit var userSearchResults: UserSearchResults
    private val userResult: MutableLiveData<UserSearchResults?> =
        MutableLiveData<UserSearchResults?>()

    fun <T> getSearch(type: SearchType): MutableLiveData<T?> {
        return when (type) {
            SearchType.ALL -> mixedResult as MutableLiveData<T?>
            SearchType.ANIME, SearchType.MANGA -> aniMangaResult as MutableLiveData<T?>
            SearchType.CHARACTER -> characterResult as MutableLiveData<T?>
            SearchType.STUDIO -> studioResult as MutableLiveData<T?>
            SearchType.STAFF -> staffResult as MutableLiveData<T?>
            SearchType.USER -> userResult as MutableLiveData<T?>
        }
    }

    suspend fun loadSearch(type: SearchType) {
        when (type) {
            SearchType.ALL -> loadMixedSearch(mixedSearchResults)
            SearchType.ANIME, SearchType.MANGA -> loadAniMangaSearch(aniMangaSearchResults)
            SearchType.CHARACTER -> loadCharacterSearch(characterSearchResults)
            SearchType.STUDIO -> loadStudiosSearch(studioSearchResults)
            SearchType.STAFF -> loadStaffSearch(staffSearchResults)
            SearchType.USER -> loadUserSearch(userSearchResults)
        }
    }

    suspend fun loadNextPage(type: SearchType) {
        when (type) {
            SearchType.ALL -> Unit
            SearchType.ANIME, SearchType.MANGA -> loadNextAniMangaPage(aniMangaSearchResults)
            SearchType.CHARACTER -> loadNextCharacterPage(characterSearchResults)
            SearchType.STUDIO -> loadNextStudiosPage(studioSearchResults)
            SearchType.STAFF -> loadNextStaffPage(staffSearchResults)
            SearchType.USER -> loadNextUserPage(userSearchResults)
        }
    }

    fun hasNextPage(type: SearchType): Boolean {
        return when (type) {
            SearchType.ALL -> false
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.hasNextPage
            SearchType.CHARACTER -> characterSearchResults.hasNextPage
            SearchType.STUDIO -> studioSearchResults.hasNextPage
            SearchType.STAFF -> staffSearchResults.hasNextPage
            SearchType.USER -> userSearchResults.hasNextPage
        }
    }

    fun resultsIsNotEmpty(type: SearchType): Boolean {
        return when (type) {
            SearchType.ALL -> !mixedSearchResults.isEmpty()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.isNotEmpty()
            SearchType.CHARACTER -> characterSearchResults.results.isNotEmpty()
            SearchType.STUDIO -> studioSearchResults.results.isNotEmpty()
            SearchType.STAFF -> staffSearchResults.results.isNotEmpty()
            SearchType.USER -> userSearchResults.results.isNotEmpty()
        }
    }

    fun size(type: SearchType): Int {
        return when (type) {
            SearchType.ALL -> mixedSearchResults.totalCount()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.size
            SearchType.CHARACTER -> characterSearchResults.results.size
            SearchType.STUDIO -> studioSearchResults.results.size
            SearchType.STAFF -> staffSearchResults.results.size
            SearchType.USER -> userSearchResults.results.size
        }
    }

    fun clearResults(type: SearchType) {
        when (type) {
            SearchType.ALL -> mixedSearchResults.clear()
            SearchType.ANIME, SearchType.MANGA -> aniMangaSearchResults.results.clear()
            SearchType.CHARACTER -> characterSearchResults.results.clear()
            SearchType.STUDIO -> studioSearchResults.results.clear()
            SearchType.STAFF -> staffSearchResults.results.clear()
            SearchType.USER -> userSearchResults.results.clear()
        }
    }

    private suspend fun loadMixedSearch(r: MixedSearchResults) {
        val search = r.search?.trim().orEmpty()
        if (search.isEmpty()) {
            mixedResult.postValue(MixedSearchResults(search = null))
            return
        }
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val result = coroutineScope {
                val animeJob = async {
                    tryWithSuspend {
                        MAL.jikan.search(query = search, endpoint = "anime", page = 1, sfw = true)
                            ?.data?.take(8)?.map { Media(it, true) }
                    }.orEmpty()
                }
                val mangaJob = async {
                    tryWithSuspend {
                        MAL.jikan.search(query = search, endpoint = "manga", page = 1, sfw = true)
                            ?.data?.take(8)?.map { Media(it, false) }
                    }.orEmpty()
                }
                val charJob = async {
                    tryWithSuspend {
                        MAL.jikan.searchCharacters(search, 1)?.data?.take(4)
                            ?.map { Character(it.malId, it.name, it.images?.jpg?.imageUrl, null, "", false) }
                    }.orEmpty()
                }
                val staffJob = async {
                    tryWithSuspend {
                        MAL.jikan.searchStaff(search, 1)?.data?.take(4)
                            ?.map { Author(it.malId, it.name ?: "", it.images?.jpg?.imageUrl, "STAFF") }
                    }.orEmpty()
                }
                val studioJob = async {
                    tryWithSuspend {
                        MAL.jikan.searchStudios(search, 1)?.data?.take(4)
                            ?.map { Studio(it.malId.toString(), it.name ?: "", false, it.favorites ?: 0, it.images?.jpg?.imageUrl) }
                    }.orEmpty()
                }
                val userJob = async {
                    tryWithSuspend {
                        MAL.jikan.searchUsers(search, 1)?.data?.take(4)?.map {
                            User(
                                id = it.username.hashCode().and(0x7FFFFFFF),
                                name = it.username ?: "",
                                pfp = it.images?.jpg?.imageUrl,
                                banner = "https://myanimelist.net/profile/${it.username ?: ""}",
                            )
                        }
                    }.orEmpty()
                }
                MixedSearchResults(
                    search = search,
                    anime = animeJob.await().toMutableList(),
                    manga = mangaJob.await().toMutableList(),
                    characters = charJob.await().toMutableList(),
                    staff = staffJob.await().toMutableList(),
                    studios = studioJob.await().toMutableList(),
                    users = userJob.await().toMutableList(),
                )
            }
            mixedResult.postValue(result)
            return
        }
        mixedResult.postValue(Anilist.query.searchAll(search, isAdult = false))
    }

    private suspend fun loadAniMangaSearch(r: AniMangaSearchResults) =
        fetchAniMangaSearch(r, page = r.page, allowMalTokenSearch = true)

    private suspend fun loadNextAniMangaPage(r: AniMangaSearchResults) =
        fetchAniMangaSearch(r, page = r.page + 1, allowMalTokenSearch = false)

    private suspend fun fetchAniMangaSearch(
        r: AniMangaSearchResults,
        page: Int,
        allowMalTokenSearch: Boolean,
    ) {
        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        if (rescueMode) {
            val isAnime = r.type == "ANIME"
            if (allowMalTokenSearch && !r.search.isNullOrBlank() && MAL.token != null) {
                val malRes = tryWithSuspend {
                    if (isAnime) MAL.query.searchAnime(r.search!!, limit = 25)
                    else MAL.query.searchManga(r.search!!, limit = 25)
                }
                aniMangaResult.postValue(
                    r.withResults(page, (malRes?.data?.map { Media(it.node, isAnime) } ?: emptyList()), malRes?.paging?.next != null)
                )
                return
            }

            val jikanEndpoint = if (isAnime) "anime" else "manga"
            val jikanStatus = when (r.status?.uppercase()) {
                "RELEASING", "AIRING" -> "airing"
                "FINISHED", "COMPLETE" -> "complete"
                "NOT_YET_RELEASED", "UPCOMING" -> "upcoming"
                else -> null
            }
            val (orderBy, sortDir) = when (r.sort) {
                Anilist.sortBy[0] -> "score" to "desc"
                Anilist.sortBy[1] -> "members" to "desc"
                Anilist.sortBy[2] -> "members" to "desc"
                Anilist.sortBy[3] -> "start_date" to "desc"
                Anilist.sortBy[4] -> "title" to "asc"
                Anilist.sortBy[5] -> "title" to "desc"
                else -> "members" to "desc"
            }
            val genresParam = r.genres?.mapNotNull { JIKAN_GENRE_MAP[it] }?.joinToString(",")
            val jikanFormat = r.format?.lowercase()?.let {
                when (it) {
                    "tv", "movie", "ova", "special", "ona", "music" -> it
                    "tv_short" -> "tv"
                    "manga", "novel", "light_novel", "oneshot", "doujin", "manhwa", "manhua" -> it.replace("_", "")
                    else -> null
                }
            }
            val year = if (isAnime) r.seasonYear else r.startYear
            val (startDate, endDate) = if (year != null) "$year-01-01" to "$year-12-31" else null to null
            val res = MAL.jikan.search(
                query = r.search ?: "",
                endpoint = jikanEndpoint,
                type = jikanFormat,
                page = page,
                status = jikanStatus,
                orderBy = orderBy,
                sort = sortDir,
                genres = genresParam,
                startDate = startDate,
                endDate = endDate,
                sfw = !r.isAdult,
            )
            aniMangaResult.postValue(
                r.withResults(page, (res?.data?.map { Media(it, isAnime) } ?: emptyList()), res?.pagination?.hasNextPage ?: false)
            )
            return
        }
        aniMangaResult.postValue(
            Anilist.query.searchAniManga(r, page)
        )
    }

    private suspend fun loadCharacterSearch(r: CharacterSearchResults) =
        fetchCharacterSearch(r.search, r.page)

    private suspend fun loadNextCharacterPage(r: CharacterSearchResults) =
        fetchCharacterSearch(r.search, r.page + 1)

    private suspend fun fetchCharacterSearch(search: String?, page: Int) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchCharacters(search, page) else null
            characterResult.postValue(
                CharacterSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Character(it.malId, it.name, it.images?.jpg?.imageUrl, null, "", false)
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        characterResult.postValue(Anilist.query.searchCharacters(page, search))
    }

    private suspend fun loadStudiosSearch(r: StudioSearchResults) =
        fetchStudiosSearch(r.search, r.page)

    private suspend fun loadNextStudiosPage(r: StudioSearchResults) =
        fetchStudiosSearch(r.search, r.page + 1)

    private suspend fun fetchStudiosSearch(search: String?, page: Int) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchStudios(search, page) else null
            studioResult.postValue(
                StudioSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Studio(it.malId.toString(), it.name ?: "", false, it.favorites ?: 0, it.images?.jpg?.imageUrl)
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        studioResult.postValue(Anilist.query.searchStudios(page, search))
    }

    private suspend fun loadStaffSearch(r: StaffSearchResults) =
        fetchStaffSearch(r.search, r.page)

    private suspend fun loadNextStaffPage(r: StaffSearchResults) =
        fetchStaffSearch(r.search, r.page + 1)

    private suspend fun fetchStaffSearch(search: String?, page: Int) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            val res = if (!search.isNullOrBlank()) MAL.jikan.searchStaff(search, page) else null
            staffResult.postValue(
                StaffSearchResults(
                    search = search,
                    page = page,
                    results = res?.data?.map {
                        Author(it.malId, it.name ?: "", it.images?.jpg?.imageUrl, "STAFF")
                    }?.toMutableList() ?: mutableListOf(),
                    hasNextPage = res?.pagination?.hasNextPage ?: false,
                )
            )
            return
        }
        staffResult.postValue(Anilist.query.searchStaff(page, search))
    }

    private suspend fun loadUserSearch(r: UserSearchResults) =
        fetchUserSearch(r.search, r.page, allowExactFallback = true)

    private suspend fun loadNextUserPage(r: UserSearchResults) =
        fetchUserSearch(r.search, r.page + 1, allowExactFallback = false)

    private suspend fun fetchUserSearch(search: String?, page: Int, allowExactFallback: Boolean) {
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
            if (!search.isNullOrBlank()) {
                val res = MAL.jikan.searchUsers(search, page)
                val resultsList = res?.data?.map {
                    User(
                        id = it.username.hashCode().and(0x7FFFFFFF),
                        name = it.username ?: "",
                        pfp = it.images?.jpg?.imageUrl,
                        banner = "https://myanimelist.net/profile/${it.username ?: ""}",
                    )
                }?.toMutableList() ?: mutableListOf()

                if (allowExactFallback && resultsList.isEmpty()) {
                    val exactProfile = MAL.jikan.getUserProfile(search)
                    if (exactProfile != null) {
                        resultsList.add(
                            User(
                                id = exactProfile.username.hashCode().and(0x7FFFFFFF),
                                name = exactProfile.username ?: "",
                                pfp = exactProfile.images?.jpg?.imageUrl,
                                banner = "https://myanimelist.net/profile/${exactProfile.username ?: ""}",
                            )
                        )
                    }
                }
                userResult.postValue(
                    UserSearchResults(
                        search = search,
                        page = page,
                        results = resultsList,
                        hasNextPage = res?.pagination?.hasNextPage ?: false,
                    )
                )
            } else {
                userResult.postValue(
                    UserSearchResults(
                        search = search,
                        page = page,
                        results = mutableListOf(),
                        hasNextPage = false,
                    )
                )
            }
            return
        }
        userResult.postValue(Anilist.query.searchUsers(page, search))
    }

    private companion object {
        val JIKAN_GENRE_MAP = mapOf(
            "Action" to 1, "Adventure" to 2, "Cars" to 3, "Comedy" to 4,
            "Mystery" to 7, "Drama" to 8, "Ecchi" to 9, "Fantasy" to 10,
            "Game" to 11, "Historical" to 13, "Horror" to 14, "Kids" to 15,
            "Magic" to 16, "Martial Arts" to 17, "Mecha" to 18, "Music" to 19,
            "Parody" to 20, "Samurai" to 21, "Romance" to 22, "School" to 23,
            "Sci-Fi" to 24, "Shoujo" to 25, "Girls Love" to 26, "Shounen" to 27,
            "Boys Love" to 28, "Space" to 29, "Sports" to 30, "Super Power" to 31,
            "Vampire" to 32, "Harem" to 35, "Slice of Life" to 36, "Supernatural" to 37,
            "Military" to 38, "Police" to 39, "Psychological" to 40, "Thriller" to 41,
            "Seinen" to 42, "Josei" to 43, "Gourmet" to 47, "Work" to 48,
            "Erotica" to 49, "Isekai" to 62,
        )
    }
}

class GenresViewModel : ViewModel() {
    var genres: MutableMap<String, String>? = null
    var done = false
    var doneListener: (() -> Unit)? = null
    suspend fun loadGenres(genre: ArrayList<String>, listener: (Pair<String, String>) -> Unit) {
        if (genres == null) {
            genres = mutableMapOf()
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                loadGenresFromJikan(genre, listener)
            } else {
                Anilist.query.getGenres(genre) {
                    genres!![it.first] = it.second
                    listener.invoke(it)
                    if (genres!!.size == genre.size) {
                        done = true
                        doneListener?.invoke()
                    }
                }
            }
        }
    }

    private suspend fun loadGenresFromJikan(genre: ArrayList<String>, listener: (Pair<String, String>) -> Unit) {
        val jikanGenreMap = mapOf(
            "Action" to 1, "Adventure" to 2, "Comedy" to 4,
            "Mystery" to 7, "Drama" to 8, "Ecchi" to 9, "Fantasy" to 10,
            "Horror" to 14, "Mecha" to 18, "Music" to 19,
            "Romance" to 22, "Sci-Fi" to 24, "Slice of Life" to 36,
            "Sports" to 30, "Supernatural" to 37, "Thriller" to 41,
            "Psychological" to 40, "Shounen" to 27, "Shoujo" to 25,
            "Seinen" to 42, "Josei" to 43, "Isekai" to 62,
            "Harem" to 35, "Gourmet" to 47, "Boys Love" to 28,
            "Girls Love" to 26, "Martial Arts" to 17, "Parody" to 20,
            "Super Power" to 31, "Military" to 38, "Historical" to 13,
            "Space" to 29, "Vampire" to 32, "School" to 23,
            "Kids" to 15, "Samurai" to 21,
        )
        for (g in genre) {
            val genreId = jikanGenreMap[g]
            if (genreId != null) {
                val res = tryWithSuspend {
                    MAL.jikan.search(
                        query = "",
                        endpoint = "anime",
                        page = 1,
                        limit = 1,
                        orderBy = "members",
                        sort = "desc",
                        genres = genreId.toString(),
                    )
                }
                val imageUrl = res?.data?.firstOrNull()?.let { media ->
                    media.images?.jpg?.largeImageUrl ?: media.images?.jpg?.imageUrl
                } ?: ""
                genres!![g] = imageUrl
                listener.invoke(g to imageUrl)
            } else {
                genres!![g] = ""
                listener.invoke(g to "")
            }
            if (genres!!.size == genre.size) {
                done = true
                doneListener?.invoke()
            }
        }
    }
}

class ProfileViewModel : ViewModel() {

    private val mangaFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getMangaFav(): LiveData<ArrayList<Media>> = mangaFav

    private val animeFav: MutableLiveData<ArrayList<Media>> =
        MutableLiveData<ArrayList<Media>>(null)

    fun getAnimeFav(): LiveData<ArrayList<Media>> = animeFav

    suspend fun setData(id: Int) {
        val res = Anilist.query.initProfilePage(id)
        val mangaList = res?.data?.favoriteManga?.favourites?.manga?.edges?.mapNotNull {
            it.node?.let { i -> Media(i) }
        }
        mangaFav.postValue(ArrayList(mangaList ?: arrayListOf()))
        val animeList = res?.data?.favoriteAnime?.favourites?.anime?.edges?.mapNotNull {
            it.node?.let { i -> Media(i) }
        }
        animeFav.postValue(ArrayList(animeList ?: arrayListOf()))

    }

    fun refresh() {
        mangaFav.postValue(mangaFav.value)
        animeFav.postValue(animeFav.value)

    }
}

/** The same search with one page of results from MyAnimeList. */
private fun AniMangaSearchResults.withResults(page: Int, results: List<Media>, hasNextPage: Boolean) =
    AniMangaSearchResults(
        type = type,
        isAdult = isAdult,
        search = search,
        sort = sort,
        genres = genres,
        status = status,
        format = format,
        seasonYear = seasonYear,
        startYear = startYear,
        page = page,
        results = results.toMutableList(),
        hasNextPage = hasNextPage,
    )
