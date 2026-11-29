package ani.dantotsu.media.user

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.tryWithSuspend

class ListViewModel : ViewModel() {
    var grid = MutableLiveData(PrefManager.getVal<Boolean>(PrefName.ListGrid))

    private val lists = MutableLiveData<MutableMap<String, ArrayList<Media>>>()
    private val unfilteredLists = MutableLiveData<MutableMap<String, ArrayList<Media>>>()
    val filter = UserListFilter()

    fun getLists(): LiveData<MutableMap<String, ArrayList<Media>>> = lists

    private fun isRescueMode(): Boolean = PrefManager.getVal(PrefName.RescueMode)

    fun activeFilterCount(): Int =
        UserListFilterPolicy.activeCount(filter, rescue = isRescueMode(), adultEnabled = Anilist.adult)

    fun hasActiveFilters(): Boolean =
        UserListFilterPolicy.hasAnyFilter(filter, rescue = isRescueMode(), adultEnabled = Anilist.adult)

    suspend fun loadLists(anime: Boolean, userId: Int, sortOrder: String? = null) {
        if (isRescueMode()) {
            loadListsFromMAL(anime)
            return
        }
        tryWithSuspend {
            val res = Anilist.query.getMediaLists(anime, userId, sortOrder)
            unfilteredLists.postValue(res)
            lists.postValue(
                UserListFilterPolicy.apply(res, filter, rescue = false, adultEnabled = Anilist.adult),
            )
        }
    }

    private suspend fun loadListsFromMAL(anime: Boolean) {
        tryWithSuspend {
            val statuses = if (anime) {
                listOf(
                    "watching" to "Watching",
                    "completed" to "Completed",
                    "plan_to_watch" to "Planned",
                    "on_hold" to "Paused",
                    "dropped" to "Dropped",
                )
            } else {
                listOf(
                    "reading" to "Reading",
                    "completed" to "Completed",
                    "plan_to_read" to "Planned",
                    "on_hold" to "Paused",
                    "dropped" to "Dropped",
                )
            }

            val result = mutableMapOf<String, ArrayList<Media>>()
            for ((malStatus, label) in statuses) {
                var offset = 0
                val limit = 1000
                val mediaList = ArrayList<Media>()
                var hasNext = true
                while (hasNext) {
                    val response = if (anime) {
                        MAL.query.getUserAnimeList(status = malStatus, limit = limit, offset = offset)
                    } else {
                        MAL.query.getUserMangaList(status = malStatus, limit = limit, offset = offset)
                    }

                    response?.data?.let { entries ->
                        mediaList.addAll(entries.map { Media(it, anime) })
                    }
                    if (response?.paging?.next != null) {
                        offset += limit
                    } else {
                        hasNext = false
                    }
                }
                if (mediaList.isNotEmpty()) {
                    result[label] = mediaList
                }
            }
            unfilteredLists.postValue(result)
            lists.postValue(
                UserListFilterPolicy.apply(result, filter, rescue = true, adultEnabled = Anilist.adult),
            )
        }
    }

    fun applyFilter() {
        val raw = unfilteredLists.value ?: return
        lists.postValue(
            UserListFilterPolicy.apply(raw, filter, rescue = isRescueMode(), adultEnabled = Anilist.adult),
        )
    }

    fun resetFilters(keepQuery: Boolean = false) {
        filter.clearFilters(keepQuery = keepQuery)
        applyFilter()
    }

    fun filterLists(genre: String) {
        filter.genres.clear()
        if (genre != "All") filter.genres.add(genre)
        applyFilter()
    }

    fun filterListsByTag(tag: String) {
        filter.tags.clear()
        if (tag != "All") filter.tags.add(tag)
        applyFilter()
    }

    fun getAllTags(): List<String> {
        val allMedia = unfilteredLists.value?.values?.flatten() ?: return emptyList()
        // MAX MERGE M3: same spoiler rule as details chips — when masked,
        // spoiler tags are not offered as filter options.
        val hideSpoilers = PrefManager.getVal<Boolean>(PrefName.HideSpoilerTags)
        return allMedia.flatMap { media ->
            media.tags.filterIndexed { index, _ ->
                !hideSpoilers || media.tagsIsSpoiler.getOrNull(index) != true
            }
        }.distinct().sorted()
    }

    fun getAllGenres(): List<String> {
        val allMedia = unfilteredLists.value?.values?.flatten() ?: return emptyList()
        val listGenres = allMedia.flatMap { it.genres }.distinct().sorted()
        return if (listGenres.isNotEmpty()) listGenres else PrefManager.getVal<Set<String>>(PrefName.GenresList).sorted()
    }

    fun getAvailableFormats(anime: Boolean): List<String> {
        val canonical = if (anime) Anilist.animeFormats else Anilist.mangaFormats
        val raw = unfilteredLists.value ?: return canonical
        return UserListFilterPolicy.availableFormats(raw, canonical)
    }

    fun getAvailableStatuses(anime: Boolean): List<String> {
        val canonical = if (anime) Anilist.animeStatus else Anilist.mangaStatus
        val raw = unfilteredLists.value ?: return canonical
        return UserListFilterPolicy.availableStatuses(raw, canonical)
    }

    fun getMaxYear(): Int? = unfilteredLists.value?.let(UserListFilterPolicy::maxYear)

    fun searchLists(search: String) {
        if (filter.query == search) return
        filter.query = search
        applyFilter()
    }

    fun unfilterLists() {
        resetFilters(keepQuery = false)
    }
}
