package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.shared.AnilistBrowse
import ani.dantotsu.shared.AnilistException
import ani.dantotsu.shared.BrowseRows
import ani.dantotsu.shared.MediaCard
import ani.dantotsu.shared.MediaDetails
import ani.dantotsu.shared.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something that is asked for once and then kept. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
}

enum class Tab(val label: String, val kind: MediaKind?) {
    ANIME("Anime", MediaKind.ANIME), MANGA("Manga", MediaKind.MANGA), SEARCH("Search", null)
}

class AppState(private val anilist: AnilistBrowse, private val scope: CoroutineScope) {
    var tab by mutableStateOf(Tab.ANIME)
        private set
    val rows = mutableStateMapOf<MediaKind, Load<BrowseRows>>()

    /** The open titles, the shown one last. */
    val opened = mutableStateListOf<MediaCard>()
    val details = mutableStateMapOf<Int, Load<MediaDetails>>()

    var query by mutableStateOf("")
        private set
    var searchKind by mutableStateOf(MediaKind.ANIME)
        private set
    var found by mutableStateOf<Load<List<MediaCard>>?>(null)
        private set
    private var searching: Job? = null

    init {
        loadRows(MediaKind.ANIME)
    }

    fun select(new: Tab) {
        opened.clear()
        tab = new
        new.kind?.let { if (rows[it] == null) loadRows(it) }
    }

    private var beforeSearch = Tab.ANIME

    /** From a search field that is always there: writing opens the results, clearing it goes back to where one was. */
    fun searchAnywhere(text: String) {
        if (tab != Tab.SEARCH) beforeSearch = tab
        if (text.isBlank()) select(beforeSearch) else if (tab != Tab.SEARCH || opened.isNotEmpty()) select(Tab.SEARCH)
        search(text = text)
    }

    fun loadRows(kind: MediaKind) = load({ rows[kind] = it }) { anilist.rows(kind) }

    fun open(card: MediaCard) {
        if (opened.lastOrNull()?.id == card.id) return
        opened += card
        if (details[card.id] !is Load.Done) loadDetails(card.id)
    }

    fun loadDetails(id: Int) = load({ details[id] = it }) { anilist.details(id) ?: throw AnilistException(busy = false) }

    /** False when there was nothing to go back from. */
    fun back(): Boolean = opened.removeLastOrNull() != null

    fun search(text: String = query, kind: MediaKind = searchKind, atOnce: Boolean = false) {
        if (!atOnce && text == query && kind == searchKind) return
        query = text
        searchKind = kind
        searching?.cancel()
        if (text.isBlank()) {
            found = null
            return
        }
        searching = scope.launch {
            if (!atOnce) delay(TYPING_MS)
            run({ found = it }) { anilist.search(kind, text.trim()) }
        }
    }

    private fun <T> load(show: (Load<T>) -> Unit, ask: suspend () -> T) {
        scope.launch { run(show, ask) }
    }

    private suspend fun <T> run(show: (Load<T>) -> Unit, ask: suspend () -> T) {
        show(Load.Loading)
        show(
            try {
                Load.Done(ask())
            } catch (e: CancellationException) {
                throw e
            } catch (e: AnilistException) {
                Load.Failed(if (e.busy) "AniList is busy. Try again in ${e.seconds ?: 60} seconds." else "AniList didn't answer.")
            } catch (e: Exception) {
                Load.Failed("Couldn't reach AniList.")
            }
        )
    }

    private companion object {
        /** AniList allows few requests per minute, so typing doesn't send one per letter. */
        const val TYPING_MS = 600L
    }
}
