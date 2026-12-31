package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistLogin
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.connections.anilist.ScoreFormats
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.connections.anilist.api.FeedResponse
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.userScoreFormat
import ani.dantotsu.connections.syncPendingDeletions
import ani.dantotsu.connections.syncPendingProgressUpdates
import ani.dantotsu.currContext
import ani.dantotsu.foryou.ForYou
import ani.dantotsu.getAppString
import ani.dantotsu.media.Author
import ani.dantotsu.media.Character
import ani.dantotsu.media.Media
import ani.dantotsu.media.SearchHistory
import ani.dantotsu.media.SearchStatePolicy
import ani.dantotsu.media.Studio
import ani.dantotsu.media.deleteFromList
import ani.dantotsu.media.saveListEntry
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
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
enum class Tab(val label: Int, val kind: Kind? = null, val list: Kind? = null) {
    HOME(R.string.home),
    ANIME(R.string.anime, Kind.ANIME),
    MANGA(R.string.manga, Kind.MANGA),
    CALENDAR(R.string.release_calendar),
    ANIME_LIST(R.string.anime_list, list = Kind.ANIME),
    MANGA_LIST(R.string.manga_list, list = Kind.MANGA),
    FEED(R.string.feed),
    ALERTS(R.string.nav_notifications),
    SEARCH(R.string.search);

    /** Empty without somebody signed in. */
    val needsAccount get() = this == HOME || this == FEED || this == ALERTS || list != null
}

/** What lies open over a tab. */
sealed interface Opened {
    /** [cover] names the pressed cover, which grows into the page; one title can be in several rows. */
    data class Title(val media: Media, val cover: String) : Opened
    data class Genre(val name: String, val kind: Kind) : Opened
    data class Person(val character: Character) : Opened
    data class Staff(val author: Author) : Opened
    data class House(val studio: Studio) : Opened

    data class Profile(val id: Int, val name: String, val face: String? = null) : Opened

    /** A post and its replies. [known] is the post as the feed had it. */
    data class Post(val id: Int, val known: Activity? = null) : Opened
}

/** An episode and when it comes, in the person's own time. */
class Airing(val media: Media, val episode: String, val at: ZonedDateTime)

/** One page of a [Listing], and whether another follows. */
class Batch<T>(val items: List<T>, val more: Boolean)

/** A list that AniList gives page by page. [key] tells its items apart. */
class Listing<T>(private val scope: CoroutineScope, private val key: (T) -> Any, private val ask: suspend (page: Int) -> Batch<T>?) {
    var load by mutableStateOf<Load<List<T>>>(Load.Loading)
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
                more = answer.more
                load = Load.Done((known + answer.items).distinctBy(key))
            } else if (page == 0) load = Load.Failed(whatWentWrong())
        }
    }

    fun stop() {
        asking?.cancel()
    }
}

/** Somebody on AniList, with the titles they like most. */
class Profile(val user: Query.UserProfile, val followers: Int?, val following: Int?, val anime: List<Media>, val manga: List<Media>)

/** What the person's own list says about a title. No [status] when it isn't on it. */
data class Mine(val status: String?, val progress: Int, val score: Int, val private: Boolean, val favourite: Boolean) {
    constructor(media: Media) : this(media.userStatus, media.userProgress ?: 0, media.userScore, media.isListPrivate, media.isFav)
}

private const val COVER_SIZE = "desktop_cover_size"

/** Something to search for. [label] is what the list under the field calls it. */
data class Suggestion(val words: String, val kind: Kind, val label: String = words, val searchedBefore: Boolean = false)

/** Who is signed in to AniList. The numbers are missing until AniList has answered. */
data class Account(val name: String, val picture: String?, val banner: String?, val episodes: Int?, val chapters: Int?)

/** What the home page shows: the rows that are turned on, in the person's order. */
data class HomeRow(val heading: String, val key: String, val media: List<Media>)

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

    var look by mutableStateOf(Look.saved())
        private set

    fun change(new: Look) {
        // As in the Android app: pure black is only for dark.
        look = if (new.mode == Look.LIGHT) new.copy(black = false) else new
        PrefManager.setVal(PrefName.Theme, look.theme)
        PrefManager.setVal(PrefName.DarkMode, look.mode)
        PrefManager.setVal(PrefName.UseOLED, look.black)
    }

    var showsSettings by mutableStateOf(false)

    /** The title whose list editor is open. */
    var editing by mutableStateOf<Int?>(null)

    /** The picture whose colours the page has. */
    var artwork by mutableStateOf<String?>(null)

    var genres by mutableStateOf<Load<List<String>>?>(null)
        private set

    /** A picture of a title from each genre. */
    val genrePictures = mutableStateMapOf<String, String>()
    private val inGenre = mutableMapOf<Pair<String, Kind>, Listing<Media>>()

    var query by mutableStateOf("")
        private set
    var searchKind by mutableStateOf(Kind.ANIME)
        private set
    var found by mutableStateOf<Listing<Media>?>(null)
        private set
    private var searching: Job? = null
    private var beforeSearch = Tab.ANIME

    fun select(new: Tab) {
        opened.clear()
        tab = new
        val load: Load<*>? = when (new) {
            Tab.HOME -> home
            Tab.CALENDAR -> week
            Tab.FEED -> feed?.load
            // Always asked again: new ones are what one comes for.
            Tab.ALERTS -> null
            else -> new.kind?.let(rows::get) ?: new.list?.let(lists::get)
        }
        if (load.isMissing) loadTab()
    }

    /** Posts of the people one follows, or of everyone. */
    var everyone by mutableStateOf(false)
    private val feeds = mutableStateMapOf<Boolean, Listing<Activity>>()
    val feed get() = feeds[everyone]
    var alerts by mutableStateOf<Listing<Notification>?>(null)
        private set

    /** Alerts that weren't seen yet. */
    var unread by mutableIntStateOf(0)
        private set

    fun loadFeed() {
        val global = everyone
        feeds[global]?.stop()
        feeds[global] = posts { page -> Anilist.query.getFeed(null, global, page) }
    }

    /** AniList counts them as read once this page was asked for. */
    private fun loadAlerts() {
        alerts?.stop()
        alerts = Listing(scope, { it.id }) { page ->
            Anilist.userid?.let { Anilist.query.getNotifications(it, page) }?.data?.page?.let {
                scope.launch { unread = 0 }
                Batch(it.notifications, it.pageInfo.hasNextPage == true)
            }
        }
    }

    val replies = mutableStateMapOf<Int, Load<Pair<Activity, List<ActivityReply>>>>()

    fun loadPost(post: Opened.Post) = load({ replies[post.id] = it }) {
        val activity = post.known ?: Anilist.query.getFeed(null, activityId = post.id)?.data?.page?.activities?.firstOrNull() ?: return@load null
        val answers = if (activity.replyCount == 0) emptyList() else Anilist.query.getReplies(post.id)?.data?.page?.activityReplies ?: return@load null
        activity to answers
    }

    fun openPost(id: Int, known: Activity? = null) {
        val post = Opened.Post(id, known)
        opened += post
        loadPost(post)
    }

    val profiles = mutableStateMapOf<Int, Load<Profile>>()
    val stats = mutableStateMapOf<Int, Load<Query.StatisticsUser>>()
    private val postsOf = mutableStateMapOf<Int, Listing<Activity>>()

    fun openProfile(id: Int, name: String, face: String? = null) {
        opened += Opened.Profile(id, name, face)
        if (profiles[id].isMissing) loadProfile(id)
    }

    fun openOwnProfile() {
        Anilist.userid?.let { openProfile(it, account?.name.orEmpty()) }
    }

    fun loadProfile(id: Int) = load({ profiles[id] = it }) {
        val found = Anilist.query.getUserProfile(id)?.data ?: return@load null
        val user = found.user ?: return@load null
        val loved = Anilist.query.initProfilePage(id)?.data
        Profile(
            user, found.followerPage?.pageInfo?.total, found.followingPage?.pageInfo?.total,
            loved?.favoriteAnime?.favourites?.anime?.edges.orEmpty().mapNotNull { it.node?.let(::Media) },
            loved?.favoriteManga?.favourites?.manga?.edges.orEmpty().mapNotNull { it.node?.let(::Media) },
        )
    }

    fun loadStats(id: Int) = load({ stats[id] = it }) { Anilist.query.getUserStatistics(id)?.data?.user }

    fun postsOf(id: Int): Listing<Activity> = postsOf.getOrPut(id) { posts { page -> Anilist.query.getFeed(id, page = page) } }

    private fun posts(ask: suspend (page: Int) -> FeedResponse?) = Listing<Activity>(scope, { it.id }) { page ->
        ask(page)?.data?.page?.let { found ->
            // as in the Android app: adult titles only for accounts that show them
            Batch(found.activities.filter { Anilist.adult || it.media?.isAdult != true }, found.pageInfo?.hasNextPage == true)
        }
    }

    /** Follows, stops following, or takes back a request. */
    fun follow(user: Query.UserProfile, done: () -> Unit) {
        scope.launch {
            val ok = attempt {
                if (!user.isFollowing && user.isFollowRequested == true) Anilist.mutation.cancelFollowRequest(user.id).also { if (it) user.isFollowRequested = false }
                else Anilist.mutation.toggleFollow(user.id)?.data?.toggleFollow?.let {
                    user.isFollowing = it.isFollowing
                    user.isFollowRequested = it.isFollowRequested
                    true
                }
            }
            if (ok != true) snackString(whatWentWrong())
            done()
        }
    }

    /** [answer] hears whether AniList took it. */
    fun like(id: Int, type: String, answer: (Boolean) -> Unit) {
        scope.launch {
            val ok = attempt { Anilist.mutation.toggleLike(id, type) } != null
            if (!ok) snackString(R.string.activity_like_failed)
            answer(ok)
        }
    }

    val characters = mutableStateMapOf<Int, Load<Character>>()
    val authors = mutableStateMapOf<Int, Load<Author>>()
    val studios = mutableStateMapOf<String, Load<Studio>>()

    fun open(character: Character) {
        opened += Opened.Person(character)
        if (characters[character.id].isMissing) loadCharacter(character)
    }

    fun open(author: Author) {
        opened += Opened.Staff(author)
        if (authors[author.id].isMissing) loadAuthor(author)
    }

    fun open(studio: Studio) {
        opened += Opened.House(studio)
        if (studios[studio.id].isMissing) loadStudio(studio)
    }

    fun loadCharacter(character: Character) = load({ characters[character.id] = it }) {
        Anilist.query.getCharacterDetails(character).takeIf { it.roles != null }
    }

    fun loadAuthor(author: Author) = load({ authors[author.id] = it }) {
        Anilist.query.getAuthorDetails(author.copy()).takeIf { !it.yearMedia.isNullOrEmpty() || !it.character.isNullOrEmpty() || it.about != null }
    }

    /** The best known works first; the biggest studios have more than AniList gives in one go. */
    fun loadStudio(studio: Studio) = load({ studios[studio.id] = it }) {
        Anilist.query.getStudioDetails(studio.copy()) { known -> scope.launch { if (studios[studio.id] is Load.Loading) studios[studio.id] = Load.Done(known) } }
            .takeIf { !it.yearMedia.isNullOrEmpty() }
    }

    /** By title number: feed and alerts know little more than that. */
    fun openTitle(id: Int, cover: String) {
        (details[id] as? Load.Done)?.let { return open(it.value, cover) }
        scope.launch { attempt { Anilist.query.getMedia(id) }?.let { open(it, cover) } ?: snackString(whatWentWrong()) }
    }

    val mine = mutableStateMapOf<Int, Mine>()

    /** Saves with the Android app's own code: what a tracker doesn't take waits and is sent again later. */
    fun save(media: Media, status: String, progress: Int?, score: String, private: Boolean, hidden: Boolean, saved: (Boolean) -> Unit) {
        scope.launch {
            val raw = ScoreFormats.editedRaw(media.userScore, score, userScoreFormat())
            val ok = attempt { saveListEntry(media, progress, status, raw, raw ?: media.userScore.takeIf { it > 0 }, private) } == true
            snackString(if (ok) R.string.list_updated else R.string.list_update_failed)
            if (ok && hidden != isHidden(media)) hide(media, hidden)
            saved(ok)
            if (ok) changed(media)
        }
    }

    private val hiddenOnHome get() = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())

    fun isHidden(media: Media) = media.id.toString() in hiddenOnHome

    private fun hide(media: Media, hidden: Boolean) =
        PrefManager.setCustomVal("removeList", hiddenOnHome.run { if (hidden) plus(media.id.toString()) else minus(media.id.toString()) })

    fun remove(media: Media, removed: (Boolean) -> Unit) {
        media.deleteFromList(
            scope,
            onSuccess = {
                snackString(R.string.deleted_from_list)
                scope.launch {
                    removed(true)
                    changed(media)
                }
            },
            onError = { problem ->
                snackString(text(R.string.delete_fail_reason, problem.message.orEmpty()))
                scope.launch { removed(false) }
            },
            onNotFound = {
                snackString(R.string.no_list_id)
                scope.launch { removed(false) }
            },
        )
    }

    /** AniList fills in some of it, like the progress of a completed title, so it is asked what it has now. */
    private suspend fun changed(media: Media) {
        attempt { Anilist.query.mediaDetails(media) }
        mine[media.id] = Mine(media)
        Refresh.all()
    }

    fun toggleFavourite(media: Media) {
        scope.launch {
            val type = if (media.manga != null) AnilistMutations.FavType.MANGA else AnilistMutations.FavType.ANIME
            if (attempt { Anilist.mutation.toggleFav(type, media.id) } != true) return@launch snackString(whatWentWrong())
            media.isFav = !media.isFav
            mine[media.id] = Mine(media)
            Refresh.all()
        }
    }

    /** What the search field that is always there offers while one writes. */
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    private var suggesting: Job? = null
    private val kindToSuggest get() = tab.kind ?: tab.list ?: searchKind

    /** The latest searches while the field is empty, then titles: known ones at once, the others when AniList has answered. */
    fun suggest(text: String) {
        suggesting?.cancel()
        val kind = kindToSuggest
        val words = text.trim()
        val recent = PrefManager.getVal<List<SearchHistory>>(kind.searches).sortedByDescending { it.time }.map { it.search }
        if (words.isEmpty()) {
            if (tab == Tab.SEARCH) select(beforeSearch)
            suggestions = recent.take(6).map { Suggestion(it, kind, searchedBefore = true) }
            return
        }
        val before = recent.filter { it.startsWith(words, ignoreCase = true) && !it.equals(words, ignoreCase = true) }.take(2)
        val other = Kind.entries.first { it != kind }
        fun show(titles: List<Media>) {
            val names = titles.map { it.userPreferredName }.filter { name -> before.none { it.equals(name, ignoreCase = true) } }.distinct()
            suggestions = before.map { Suggestion(it, kind, searchedBefore = true) } +
                names.take(6 - before.size).map { Suggestion(it, kind) } +
                Suggestion(words, other, "$words in ${text(other.label)}")
        }
        val known = (rows[kind] as? Load.Done)?.value.orEmpty().values.flatten()
            .filter { title -> listOf(title.userPreferredName, title.name.orEmpty(), title.nameRomaji).any { it.contains(words, ignoreCase = true) } }
        show(known)
        suggesting = scope.launch {
            delay(TYPING_MS)
            attempt { Anilist.query.searchAniManga(kind.api, 1, PER_PAGE, search = words) }?.let { show(known + it.results) }
        }
    }

    /** Opens the results for [text] and remembers it. */
    fun searchAnywhere(text: String, kind: Kind = kindToSuggest) {
        suggesting?.cancel()
        suggestions = emptyList()
        if (text.isBlank()) return
        PrefManager.setVal(kind.searches, SearchStatePolicy.addHistoryEntry(PrefManager.getVal<List<SearchHistory>>(kind.searches), text, System.currentTimeMillis()))
        if (tab != Tab.SEARCH) beforeSearch = tab
        select(Tab.SEARCH)
        search(text = text, kind = kind, wait = 0)
    }

    var account by mutableStateOf<Account?>(null)
        private set
    var home by mutableStateOf<Load<List<HomeRow>>?>(null)
        private set
    val lists = mutableStateMapOf<Kind, Load<Map<String, List<Media>>>>()

    fun signIn() = Anilist.loginIntent(checkNotNull(currContext()))

    /** The browser has sent the person back with [link]. */
    fun signedIn(link: String) {
        scope.launch {
            if (!withContext(Dispatchers.IO) { AnilistLogin.finish(link) }) return@launch
            forgetPages()
            select(Tab.HOME)
            loadAccount()
        }
    }

    fun signOut() {
        scope.launch {
            withContext(Dispatchers.IO) { Anilist.removeSavedToken() }
            account = null
            forgetPages()
            select(Tab.ANIME)
        }
    }

    /** All of them say something about the account: scores, progress, adult titles. */
    private fun forgetPages() {
        home = null
        week = null
        genres = null
        lists.clear()
        rows.clear()
        details.clear()
        inGenre.clear()
        feeds.clear()
        profiles.clear()
        stats.clear()
        postsOf.clear()
        alerts = null
        unread = 0
        mine.clear()
    }

    private fun showAccount() {
        account = if (Anilist.token.isNullOrEmpty()) null else Account(
            Anilist.username.orEmpty(), Anilist.avatar, Anilist.bg, Anilist.episodesWatched, Anilist.chapterRead,
        )
        unread = Anilist.unreadNotificationCount
    }

    /** The page is there already with what was saved; only the name, the picture and the numbers are renewed. */
    private suspend fun loadAccountQuietly() {
        attempt { Anilist.query.getUserData() }
        showAccount()
    }

    private suspend fun loadAccount() {
        showAccount()
        attempt { Anilist.query.getUserData() }
        showAccount()
        if (account != null && tab.needsAccount) loadTab()
    }

    fun loadHome(quietly: Boolean = false) = load({ home = it }, quietly) {
        val names = checkNotNull(currContext()).resources.getStringArray(R.array.home_layouts)
        val shown = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))
        val media = Anilist.query.initHomePage().takeIf { it.isNotEmpty() } ?: return@load null
        val picks = if (shown[HomeLayoutDefaults.RECOMMENDED]) attempt { if (ForYou.isDue(false)) ForYou.refresh() ?: ForYou.saved() else ForYou.saved() } else null
        HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder)).filter { shown[it] }.flatMap { row ->
            if (row == HomeLayoutDefaults.RECOMMENDED) picks?.let { rows ->
                listOf(HomeRow(names[row], "recommended", rows.recommended)) + rows.because.map {
                    HomeRow(text(if (it.source.isAnime) R.string.because_you_watched else R.string.because_you_read, it.source.title), "because ${it.source.id}", it.items)
                }
            }.orEmpty() else listOfNotNull(HomeLayoutDefaults.keyOf(row)?.let { HomeRow(names[row], it, media[it].orEmpty()) })
        }.filter { it.media.isNotEmpty() }
    }

    fun loadList(kind: Kind, quietly: Boolean = false) = load({ lists[kind] = it }, quietly) {
        Anilist.userid?.let { Anilist.query.getMediaListsOrNull(kind == Kind.ANIME, it) }?.filterValues { it.isNotEmpty() }
    }

    private fun loadTab() {
        tab.kind?.let(::loadRows)
        if (tab == Tab.CALENDAR) loadWeek()
        if (account != null) {
            if (tab == Tab.HOME) loadHome()
            if (tab == Tab.FEED) loadFeed()
            if (tab == Tab.ALERTS) loadAlerts()
            tab.list?.let(::loadList)
        }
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

    fun loadDetails(media: Media) = load({
        details[media.id] = it
        if (it is Load.Done) mine[media.id] = Mine(it.value)
    }) {
        Anilist.query.mediaDetails(media).takeIf { it.relations != null }
    }

    /** False when there was nothing to go back from. */
    fun back(): Boolean = opened.removeLastOrNull() != null

    /** Asks again for what is on screen. */
    fun refresh() {
        when (val shown = opened.lastOrNull()) {
            is Opened.Title -> loadDetails(shown.media)
            is Opened.Genre -> Unit
            is Opened.Person -> loadCharacter(shown.character)
            is Opened.Staff -> loadAuthor(shown.author)
            is Opened.House -> loadStudio(shown.studio)
            is Opened.Post -> loadPost(shown.copy(known = null))
            is Opened.Profile -> {
                postsOf.remove(shown.id)?.stop()
                stats.remove(shown.id)
                loadProfile(shown.id)
            }
            null -> loadTab()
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
        if (genres.isMissing) load({ genres = it }, ask = ::askGenres)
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

    fun titlesOf(genre: String, kind: Kind): Listing<Media> = inGenre.getOrPut(genre to kind) {
        titles { page -> Anilist.query.searchAniManga(kind.api, page, PER_PAGE, sort = Anilist.sortBy[1], genres = mutableListOf(genre)) }
    }

    private fun titles(ask: suspend (page: Int) -> AniMangaSearchResults?) =
        Listing<Media>(scope, { it.id }) { page -> ask(page)?.let { Batch(it.results, it.hasNextPage) } }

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
            found = titles { page -> Anilist.query.searchAniManga(kind.api, page, PER_PAGE, search = text.trim()) }
        }
    }

    /** [quietly] keeps what is on screen until the new answer is there, and if there is none. */
    private fun <T> load(show: (Load<T>) -> Unit, quietly: Boolean = false, ask: suspend () -> T?) {
        if (!quietly) show(Load.Loading)
        scope.launch {
            val answer = attempt(ask)
            if (answer != null) show(Load.Done(answer)) else if (!quietly) show(Load.Failed(whatWentWrong()))
        }
    }

    // Last, so that everything above is there.
    init {
        Anilist.getSavedToken()
        showAccount()
        select(if (account != null) Tab.HOME else Tab.ANIME)
        if (account != null) scope.launch { loadAccountQuietly() }
        scope.launch {
            Refresh.changes.collect {
                if (home is Load.Done) loadHome(quietly = true)
                lists.keys.toList().forEach { loadList(it, quietly = true) }
            }
        }
        // What couldn't be sent the last time.
        scope.launch(Dispatchers.IO) {
            syncPendingProgressUpdates()
            syncPendingDeletions()
        }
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
