package ani.dantotsu.media

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.LifecycleOwner
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.connections.anilist.CharacterSearchResults
import ani.dantotsu.connections.anilist.MixedSearchResults
import ani.dantotsu.connections.anilist.StaffSearchResults
import ani.dantotsu.connections.anilist.StudioSearchResults
import ani.dantotsu.connections.anilist.UserSearchResults
import ani.dantotsu.databinding.ActivitySearchBinding

/**
 * Shared contract implemented by [SearchFragment], whether hosted inside standalone
 * [SearchActivity] or embedded as a tab in [ani.dantotsu.MainActivity].
 */
interface SearchHost {
    val hostActivity: AppCompatActivity
    val hostLifecycleOwner: LifecycleOwner
    val binding: ActivitySearchBinding
    val embedded: Boolean
    val searchType: SearchType
    var style: Int
    val mixedResult: MixedSearchResults
    val aniMangaResult: AniMangaSearchResults
    val characterResult: CharacterSearchResults
    val studioResult: StudioSearchResults
    val staffResult: StaffSearchResults
    val userResult: UserSearchResults
    var updateChips: () -> Unit

    fun search(debounceMs: Long = 400L)
    fun showIdle()
    fun recycler()
    fun loadGenres(onEach: (Pair<String, String>) -> Unit): Map<String, String>?
    fun switchToType(
        nextType: SearchType,
        query: String? = null,
        genre: String? = null,
        sortBy: String? = null,
        autoSearch: Boolean = true,
    )
}
