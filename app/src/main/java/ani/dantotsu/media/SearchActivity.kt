package ani.dantotsu.media

import android.os.Bundle
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager

/**
 * Standalone search activity used by deep links, genre tiles, season chips, and See-All shortcuts.
 * Hosts [SearchFragment] so embedded tab search in [ani.dantotsu.MainActivity] and standalone
 * launches share one implementation.
 */
class SearchActivity : AppCompatActivity() {

    private lateinit var searchFragment: SearchFragment

    val aniMangaResult: AniMangaSearchResults get() = searchFragment.aniMangaResult
    val updateChips: () -> Unit get() = searchFragment.updateChips

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        val container = FrameLayout(this).apply { id = R.id.searchFragmentContainer }
        setContentView(container)
        initActivity(this)

        val existing = supportFragmentManager.findFragmentById(R.id.searchFragmentContainer) as? SearchFragment
        searchFragment = existing ?: SearchFragment.newInstance(intent.extras, embedded = false).also {
            supportFragmentManager.beginTransaction()
                .replace(R.id.searchFragmentContainer, it)
                .commitNow()
        }
    }

    fun switchToType(
        nextType: SearchType,
        query: String? = null,
        genre: String? = null,
        sortBy: String? = null,
        autoSearch: Boolean = true,
    ) = searchFragment.switchToType(nextType, query, genre, sortBy, autoSearch)
}
