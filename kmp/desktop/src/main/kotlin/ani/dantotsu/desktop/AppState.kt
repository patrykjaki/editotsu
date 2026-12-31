package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.getAppString
import ani.dantotsu.media.Media
import ani.dantotsu.media.SearchHistory
import ani.dantotsu.media.SearchStatePolicy
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something that is asked for once and then kept. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
}

enum class Kind(val api: String, val label: Int, val popular: Int, val rails: List<HomeRail>) {
    ANIME("ANIME", R.string.anime, R.string.popular_anime, listOf(HomeRail.UPDATED, HomeRail.MOVIES, HomeRail.TOP_RATED, HomeRail.MOST_FAVOURITE)),
    MANGA("MANGA", R.string.manga, R.string.popular_manga, listOf(HomeRail.MANGA, HomeRail.MANHWA, HomeRail.NOVEL, HomeRail.TOP_RATED, HomeRail.MOST_FAVOURITE)),
}

/** Search stays last: the system's sidebar has its own field for it. */
enum class Tab(val label: Int, val kind: Kind? = null) {
    ANIME(R.string.anime, Kind.ANIME),
    MANGA(R.string.manga, Kind.MANGA),
    CALENDAR(R.string.release_calendar),
    SEARCH(R.string.search),
}

/** What lies open over a tab. */
sealed interface Opened {
    /** [cover] names the pressed cover, which grows into the page; one title can be in several rows. */
    data class Title(val media: Media, val cover: String) : Opened
    data class Genre(val name: String, val kind: Kind) : Opened
}

/** An episode and when it comes, in the person's own time. */
class Airing(val media: Media, val episode: String, val at: ZonedDateTime)

/** A list that AniList gives page by page. */
class Listing(private val scope: CoroutineScope, private val ask: suspend (page: Int) -> AniMangaSearchResults?) {
    var load by mutableStateOf<Load<List<Media>>>(Load.Loading)
        private set
    private var page = 0
    private var more = true
    private var asking: Job? = null

    init {
        next()
    }

    /** Safe to call on every scroll: one request at a time, none after the last page. */
    fun next() {
        if (!more || asking?.isActive == true) return
        asking = scope.launch {
            val known = (load as? Load.Done)?.value.orEmpty()
            if (page == 0) load = Load.Loading
            val answer = attempt { ask(page + 1) }
            if (answer != null) {
                page++
                more = answer.hasNextPage
                load = Load.Done((known + answer.results).distinctBy { it.id })
            } else if (page == 0) load = Load.Failed(whatWentWrong())
        }
    }

    fun stop() {
        asking?.cancel()
    }
}

private const val COVER_SIZE = "desktop_cover_size"

/** Something to look for: a title that can be opened, or only words to search with. */
data class Suggestion(val words: String, val media: Media? = null)

class AppState(private val scope: CoroutineScope) {
    var tab by mutableStateOf(Tab.ANIME)
        private set
    val rows = mutableStateMapOf<Kind, Load<Map<String, List<Media>>>>()

    /** The shown one last. */
    val opened = mutableStateListOf<Opened>()
    val details = mutableStateMapOf<Int, Load<Media>>()

    var week by mutableStateOf<Load<Map<LocalDate, List<Airing>>>?>(null)
        private set

    /** How far the page is swiped away with the trackpad, 0 to 1. */
    var swiped by mutableFloatStateOf(0f)
        private set

    fun swipe(amount: Float, gone: Boolean) {
        swiped = if (gone) 0f else amount
        if (gone) back()
    }

    /** How large covers are; 1 is the usual size. */
    var coverSize by mutableFloatStateOf(PrefManager.getCustomVal(COVER_SIZE, 1f))
        private set

    fun resizeCovers(factor: Float) {
        coverSize = (coverSize * factor).coerceIn(0.7f, 1.8f)
        PrefManager.setCustomVal(COVER_SIZE, coverSize)
    }

    /** The picture whose colours the page has. */
    var artwork by mutableStateOf<String?>(null)

    var genres by mutableStateOf<Load<List<String>>?>(null)
        private set

    /** A picture of a title from each genre. */
    val genrePictures = mutableStateMapOf<String, String>()
    private val inGenre = mutableMapOf<Pair<String, Kind>, Listing>()

    var query by mutableStateOf("")
        private set
    var searchKind by mutableStateOf(Kind.ANIME)
        private set
    var found by mutableStateOf<Listing?>(null)
        private set
    private var searching: Job? = null
    private var beforeSearch = Tab.ANIME

    init {
        loadRows(Kind.ANIME)
    }

    fun select(new: Tab) {
        opened.clear()
        tab = new
        new.kind?.let { if (rows[it].isMissing) loadRows(it) }
        if (new == Tab.CALENDAR && week.isMissing) loadWeek()
    }

    /** What the search field that is always there offers while one writes. */
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    private var suggesting: Job? = null
    private val kindToSuggest get() = tab.kind ?: searchKind

    /** The latest searches while the field is empty, then titles: known ones at once, the others when AniList has answered. */
    fun suggest(text: String) {
        suggesting?.cancel()
        val kind = kindToSuggest
        val words = text.trim()
        val recent = PrefManager.getVal<List<SearchHistory>>(kind.searches).sortedByDescending { it.time }.map { it.search }
        if (words.isEmpty()) {
            if (tab == Tab.SEARCH) select(beforeSearch)
            suggestions = recent.take(6).map { Suggestion(it) }
            return
        }
        val before = recent.filter { it.startsWith(words, ignoreCase = true) && !it.equals(words, ignoreCase = true) }.take(2).map { Suggestion(it) }
        fun show(titles: List<Media>) {
            suggestions = before + titles.distinctBy { it.id }.take(7 - before.size).map { Suggestion(it.userPreferredName, it) }
        }
        val known = (rows[kind] as? Load.Done)?.value.orEmpty().values.flatten()
            .filter { title -> listOf(title.userPreferredName, title.name.orEmpty(), title.nameRomaji).any { it.contains(words, ignoreCase = true) } }
        show(known)
        suggesting = scope.launch {
            delay(TYPING_MS)
            attempt { Anilist.query.searchAniManga(kind.api, 1, PER_PAGE, search = words) }?.let { show(it.results) }
        }
    }

    /** Opens the results for [text] and remembers it. */
    fun searchAnywhere(text: String) {
        val kind = kindToSuggest
        suggesting?.cancel()
        suggestions = emptyList()
        if (text.isBlank()) return
        PrefManager.setVal(kind.searches, SearchStatePolicy.addHistoryEntry(PrefManager.getVal<List<SearchHistory>>(kind.searches), text, System.currentTimeMillis()))
        if (tab != Tab.SEARCH) beforeSearch = tab
        select(Tab.SEARCH)
        search(text = text, kind = kind, wait = 0)
    }

    /** False when it was a title, which opens at once. */
    fun take(suggestion: Suggestion): Boolean {
        suggestion.media?.let {
            suggesting?.cancel()
            suggestions = emptyList()
            open(it, "suggested ${it.id}")
        } ?: searchAnywhere(suggestion.words)
        return suggestion.media == null
    }

    fun loadRows(kind: Kind) = load({ rows[kind] = it }) {
        when (kind) {
            Kind.ANIME -> Anilist.query.loadAnimeList()
            Kind.MANGA -> Anilist.query.loadMangaList()
        }.takeIf { it.isNotEmpty() }
    }

    fun open(media: Media, cover: String) {
        opened += Opened.Title(media, cover)
        if (details[media.id].isMissing) loadDetails(media)
    }

    fun openGenre(name: String, kind: Kind) {
        opened += Opened.Genre(name, kind)
    }

    fun loadDetails(media: Media) = load({ details[media.id] = it }) {
        Anilist.query.mediaDetails(media).takeIf { it.relations != null }
    }

    /** False when there was nothing to go back from. */
    fun back(): Boolean = opened.removeLastOrNull() != null

    /** Asks again for what is on screen. */
    fun refresh() {
        when (val shown = opened.lastOrNull()) {
            is Opened.Title -> loadDetails(shown.media)
            is Opened.Genre -> Unit
            null -> tab.kind?.let(::loadRows) ?: if (tab == Tab.CALENDAR) loadWeek() else Unit
        }
    }

    fun usualCoverSize() = resizeCovers(1 / coverSize)

    fun loadWeek() = load({ week = it }) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun start(day: Long) = today.plusDays(day).atStartOfDay(zone).toEpochSecond()
        val days = Anilist.query.recentlyUpdated(start(0), start(DAYS))
            .mapNotNull { media ->
                val parts = media.relation?.split(',')?.takeIf { it.size == 2 }
                val at = parts?.last()?.toLongOrNull() ?: return@mapNotNull null
                Airing(media, parts.first(), Instant.ofEpochSecond(at).atZone(zone))
            }
            .distinctBy { it.media.id to it.episode }
            .groupBy { it.at.toLocalDate() }
        // A day without anything stays in its place; a week without anything means that it failed.
        if (days.isEmpty()) null else (0 until DAYS).map(today::plusDays).associateWith { days[it].orEmpty() }
    }

    /** Safe to call whenever the row is shown. */
    fun loadGenres() {
        if (genres.isMissing) load({ genres = it }, ::askGenres)
    }

    private suspend fun askGenres(): List<String>? {
        Anilist.query.getGenresAndTags()
        // as in the Android app: the adult genre only for accounts that show adult content
        return Anilist.genres?.filter { Anilist.adult || !it.equals("hentai", true) }?.takeIf { it.isNotEmpty() }?.also { names ->
            scope.launch {
                attempt {
                    Anilist.query.getGenres(ArrayList(names)) { (name, picture) -> scope.launch { genrePictures[name] = picture } }
                }
            }
        }
    }

    fun titlesOf(genre: String, kind: Kind): Listing = inGenre.getOrPut(genre to kind) {
        Listing(scope) { page ->
            Anilist.query.searchAniManga(kind.api, page, PER_PAGE, sort = Anilist.sortBy[1], genres = mutableListOf(genre))
        }
    }

    fun search(text: String = query, kind: Kind = searchKind, wait: Long = TYPING_MS) {
        if (text == query && kind == searchKind) return
        query = text
        searchKind = kind
        searching?.cancel()
        found?.stop()
        if (text.isBlank()) {
            found = null
            return
        }
        searching = scope.launch {
            delay(wait)
            found = Listing(scope) { page -> Anilist.query.searchAniManga(kind.api, page, PER_PAGE, search = text.trim()) }
        }
    }

    private fun <T> load(show: (Load<T>) -> Unit, ask: suspend () -> T?) {
        show(Load.Loading)
        scope.launch { show(attempt(ask)?.let { Load.Done(it) } ?: Load.Failed(whatWentWrong())) }
    }

    private companion object {
        /** AniList allows few requests per minute, so typing doesn't send one per letter. */
        const val TYPING_MS = 600L
        const val PER_PAGE = 50
        const val DAYS = 7L
    }
}

private val Load<*>?.isMissing get() = this == null || this is Load.Failed

/** The app's queries say with null that they failed; anything thrown is the same to a page. */
private suspend fun <T> attempt(ask: suspend () -> T?): T? = withContext(Dispatchers.IO) {
    try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.log(e)
        null
    }
}

private fun whatWentWrong() = Anilist.lastError ?: getAppString(R.string.anilist_down)

private val Kind.searches get() = if (this == Kind.MANGA) PrefName.SortedMangaSH else PrefName.SortedAnimeSH
