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
import ani.dantotsu.connections.ListEntry
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistLogin
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.connections.anilist.MixedSearchResults
import ani.dantotsu.connections.anilist.ScoreFormats
import ani.dantotsu.connections.anilist.SearchResults
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.connections.anilist.api.FeedResponse
import ani.dantotsu.connections.anilist.api.MediaRank
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.userScoreFormat
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.connections.discord.rpc.DesktopDiscordPresence
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mal.MALOAuth
import ani.dantotsu.connections.mal.MalListSync
import ani.dantotsu.connections.syncPendingDeletions
import ani.dantotsu.connections.syncPendingProgressUpdates
import ani.dantotsu.currContext
import ani.dantotsu.desktop.player.Mpv
import ani.dantotsu.desktop.player.Watching
import ani.dantotsu.desktop.reader.NovelReading
import ani.dantotsu.foryou.ForYou
import ani.dantotsu.foryou.ForYouRows
import ani.dantotsu.getAppString
import ani.dantotsu.notifications.AlertIntervals
import ani.dantotsu.notifications.DesktopAlerts
import ani.dantotsu.notifications.DesktopAnilistAlertChecker
import ani.dantotsu.notifications.DesktopCommentChecker
import ani.dantotsu.notifications.DesktopSubscriptionChecker
import ani.dantotsu.notifications.StoriesHelper
import ani.dantotsu.profile.User as ProfileUser
import ani.dantotsu.media.Author
import ani.dantotsu.media.Character
import ani.dantotsu.media.ListEdit
import ani.dantotsu.media.InfoSection
import ani.dantotsu.desktop.reader.Reading
import ani.dantotsu.media.Media
import ani.dantotsu.media.calendar.CalendarDubs
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.ReadTitle
import ani.dantotsu.media.manga.ReadingRecord
import ani.dantotsu.media.anime.player.PlayerButtons
import ani.dantotsu.media.RankingSearch
import ani.dantotsu.media.SearchFilterPolicy
import ani.dantotsu.media.SearchHistory
import ani.dantotsu.media.SearchStatePolicy
import ani.dantotsu.media.Studio
import ani.dantotsu.media.NewsItem
import ani.dantotsu.media.WatchOrder
import ani.dantotsu.media.WatchOrderItem
import ani.dantotsu.media.mangaupdates.MangaAnimeUtil
import ani.dantotsu.media.mediaNews
import ani.dantotsu.media.anime.Stream
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.anime.isNotYetReleased
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.deleteFromList
import ani.dantotsu.media.novel.NovelBook
import ani.dantotsu.media.novel.NovelTitle
import ani.dantotsu.media.novel.OnlineNovel
import ani.dantotsu.media.novel.OwnNovel
import ani.dantotsu.media.rankingWords
import ani.dantotsu.media.saveListEntry
import ani.dantotsu.media.totalProgress
import ani.dantotsu.media.user.ListSort
import ani.dantotsu.media.user.UserListFilter
import ani.dantotsu.media.watchOrders
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.AppMode
import ani.dantotsu.settings.AppModeState
import ani.dantotsu.settings.nextModeState
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.io.File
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
    SONGS(R.string.nav_themes),
    ANIME_LIST(R.string.anime_list, list = Kind.ANIME),
    MANGA_LIST(R.string.manga_list, list = Kind.MANGA),
    FEED(R.string.feed),
    ALERTS(R.string.nav_notifications),
    SEARCH(R.string.search);

    /** Empty without somebody signed in. */
    val needsAccount get() = this == HOME || this == FEED || this == ALERTS || list != null
}

/** What lies open over a tab. [key] tells whether two are the same page. */
sealed interface Opened {
    val key get() = when (this) {
        is Title -> "title ${media.id}"
        is Genre -> "genre $kind $name ${if (tag) "tag" else ""}${rank?.let { "${it.type} ${it.format}" }.orEmpty()}"
        is Person -> "character ${character.id}"
        is Staff -> "staff ${author.id}"
        is House -> "studio ${studio.id}"
        is Post -> "post $id"
        is Profile -> "profile $id"
        Settings -> "settings"
        is Watch -> "watch ${media.id}"
        is Read -> "read ${media.id}"
        is Novel -> "novel ${media.id}"
    }

    /** [cover] names the pressed cover, which grows into the page; one title can be in several rows. */
    data class Title(val media: Media, val cover: String) : Opened

    /** All titles of a genre, of a tag, or of the list in which a title holds a [rank]. */
    data class Genre(val name: String, val kind: Kind, val tag: Boolean = false, val rank: MediaRank? = null) : Opened
    data object Settings : Opened

    /** The player. What it plays is [AppState.watching]. */
    data class Watch(val media: Media) : Opened

    /** The reader. What is read in it is [AppState.reading]. */
    data class Read(val media: Media) : Opened

    /** The reader of novels. What is read in it is [AppState.novel]. */
    data class Novel(val media: Media) : Opened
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
    var more by mutableStateOf(true)
        private set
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

    fun remove(predicate: (T) -> Boolean) {
        val known = (load as? Load.Done)?.value ?: return
        load = Load.Done(known.filterNot(predicate))
    }

    fun replace(item: T) {
        val known = (load as? Load.Done)?.value ?: return
        val target = key(item)
        load = Load.Done(known.map { if (key(it) == target) item else it })
    }

    fun stop() {
        asking?.cancel()
    }
}

/** Somebody on AniList, with the titles they like most. */
class Profile(val user: Query.UserProfile, val followers: Int?, val following: Int?, val anime: List<Media>, val manga: List<Media>)

/** What the person's own list says about a title. No [status] when it isn't on it. */
data class Mine(val status: String?, val progress: Int, val score: Int, val private: Boolean, val favourite: Boolean, val favourites: Int? = null) {
    constructor(media: Media) : this(media.userStatus, media.userProgress ?: 0, media.userScore, media.isListPrivate, media.isFav, media.favourites)

    fun with(favourite: Boolean) = if (favourite == this.favourite) this else copy(favourite = favourite, favourites = favourites?.plus(if (favourite) 1 else -1))
}

private const val FOLDED_SIDEBAR = "desktop_sidebar_folded"
private const val PULLED_SIDEBAR = "desktop_sidebar_pulled"
private const val ZOOM = "desktop_zoom"

/** What the list under the search field offers: a [title] to open, or words to search for. [label] is what the list calls it. */
data class Suggestion(
    val words: String, val label: String = words, val searchedBefore: Boolean = false, val title: Media? = null,
    /** What tells it from others of nearly the same name. */
    val detail: String = "",
) {
    /** Among Apple's symbols. */
    val symbol get() = when {
        searchedBefore -> "clock"
        title != null -> if (title.manga != null) Tab.MANGA.symbol else Tab.ANIME.symbol
        words.isEmpty() -> "slider.horizontal.3"
        else -> "magnifyingglass"
    }
}

/** Who is signed in to AniList. The numbers are missing until AniList has answered. */
data class Account(val name: String, val picture: String?, val banner: String?, val episodes: Int?, val chapters: Int?)

/** Who is signed in to MyAnimeList. */
data class MalAccount(val name: String, val picture: String?)

/** What the home page shows: the rows that are turned on, in the person's order. */
data class HomeRow(val heading: String, val key: String, val media: List<Media>)

class AppState(private val scope: CoroutineScope, downloadFolder: File? = null) {
    var tab by mutableStateOf(Tab.ANIME)
        private set
    val rows = mutableStateMapOf<Kind, Load<Map<String, List<Media>>>>()

    /** The shown one last. */
    val opened = mutableStateListOf<Opened>()
    val details = mutableStateMapOf<Int, Load<Media>>()

    var calendarDubs by mutableStateOf<Load<CalendarDubs>?>(null)
        private set
    var week by mutableStateOf<Load<Map<LocalDate, List<Airing>>>?>(null)
        private set

    /** How far the page is swiped away with the trackpad, 0 to 1; then the page below it has taken its place. */
    var swiped by mutableFloatStateOf(0f)
        private set

    fun swipe(amount: Float, gone: Boolean) {
        swiped = if (gone) 0f else amount
        if (gone) back()
    }

    /** The pages in the sidebar, in the order they were pulled into. */
    var tabs by mutableStateOf(SidebarTabs.load().shown)
        private set

    /** The parts of a title's page in order, without the hidden ones. */
    var titleParts by mutableStateOf(InfoSection.order() - InfoSection.hidden())
        private set

    fun readParts() {
        titleParts = InfoSection.order() - InfoSection.hidden()
    }

    var homeTop by mutableStateOf(HomeTop.saved())
        private set
    var homePicture by mutableStateOf(HomeTop.picture())
        private set

    fun choose(top: HomeTop, picture: File? = null) {
        picture?.let(HomeTop::keep)
        HomeTop.save(top)
        homePicture = HomeTop.picture()
        homeTop = top
    }

    fun reloadHome() {
        if (account != null) loadHome(quietly = true)
    }

    fun readTabs() {
        tabs = SidebarTabs.load().shown
    }

    /** The sidebar was pulled into this order; what isn't in it was taken out. */
    fun arrange(shown: List<Tab>) {
        SidebarTabs.save(shown)
        readTabs()
    }

    /** The sidebar on Windows shows only its icons, also where there is room for the names. */
    var foldedSidebar by mutableStateOf(PrefManager.getCustomVal(FOLDED_SIDEBAR, false))
        private set

    fun foldSidebar() {
        foldedSidebar = !foldedSidebar
        PrefManager.setCustomVal(FOLDED_SIDEBAR, foldedSidebar)
    }

    /** WinUI's sidebar lets its rows be pulled. WinUI itself has nothing for that, so it is an experiment. */
    var pullsSidebar by mutableStateOf(PrefManager.getCustomVal(PULLED_SIDEBAR, false))
        private set

    fun pullSidebar(on: Boolean) {
        pullsSidebar = on
        PrefManager.setCustomVal(PULLED_SIDEBAR, on)
    }

    /** How large pages are; 1 is the usual size. The sidebar and the panel stay as they are. */
    var zoom by mutableFloatStateOf(PrefManager.getCustomVal(ZOOM, 1f))
        private set

    fun zoomBy(factor: Float) {
        zoom = (zoom * factor).coerceIn(0.7f, 1.8f)
        PrefManager.setCustomVal(ZOOM, zoom)
    }

    /** Two fingers are changing the size right now. */
    var pinching by mutableStateOf(false)
        private set
    private var pinchEnds: Job? = null

    fun pinch(factor: Float) {
        novel?.let { return it.pinch(factor) }
        reading?.let { return it.zoom.by(factor) }
        zoom = (zoom * factor).coerceIn(0.7f, 1.8f)
        pinching = true
        pinchEnds?.cancel()
        pinchEnds = scope.launch {
            delay(PINCH_ENDS_MS)
            pinching = false
            zoomBy(1f)
        }
    }

    var look by mutableStateOf(Look.saved())
        private set

    fun change(new: Look) {
        // As in the Android app: pure black is only for dark.
        look = if (new.mode == Look.LIGHT) new.copy(black = false) else new
        PrefManager.setVal(PrefName.UseMaterialYou, look.theme == Look.SYSTEM)
        val own = Look.ownColour(look.theme)
        PrefManager.setVal(PrefName.UseCustomTheme, own != null)
        if (own != null) PrefManager.setVal(PrefName.CustomThemeInt, own)
        else if (look.theme != Look.SYSTEM) PrefManager.setVal(PrefName.Theme, look.theme)
        PrefManager.setVal(PrefName.DarkMode, look.mode)
        PrefManager.setVal(PrefName.UseOLED, look.black)
    }

    /** The part of the settings that is on screen; null for the first one, or for the list of them in a narrow window. */
    var settingsPart by mutableStateOf<Part?>(null)

    /** From a link on a web page; it is added only when the person says so. */
    var offeredRepository by mutableStateOf<OfferedRepository?>(null)

    fun openSettings(part: Part? = null) {
        settingsPart = part
        show(Opened.Settings)
    }

    /** What was found for the titles that were opened, so that going back to one finds it as it was. */
    private val watched = HashMap<Int, WatchTitle>()
    val sections = mutableStateMapOf<Int, Int>()

    fun episodesOf(media: Media): WatchTitle {
        val existing = watched[media.id]
        if (existing != null && existing.media.isNotYetReleased() == media.isNotYetReleased()) return existing
        return WatchTitle(media, scope).also { watched[media.id] = it }
    }

    /** What the player plays. It ends with the page. */
    var watching by mutableStateOf<Watching?>(null)
        private set

    /** Whether the window takes the whole screen. The window follows it, and tells when somebody changed it there. */
    var fullScreen by mutableStateOf(false)
    private var fullBefore = false

    /** Somebody wants to play a torrent of their own. */
    var ownTorrent by mutableStateOf<AsksForOwnTorrent?>(null)

    /** [given] plays instead of what the source has. */
    internal fun smartNext(info: CopyInfo) {
        when (info.kind) {
            Medium.Anime -> smartDownloadNextAnime(info.mediaId, info.title, info.source, info.key, info.adult, scope)
            Medium.Manga -> smartDownloadNextManga(info.mediaId, info.title, info.source, info.key, info.adult, scope)
            else -> Unit
        }
    }

    fun watch(media: Media, episode: String, given: Stream? = null) {
        if (!Mpv.isThere) return snackString("mpv isn't installed")
        songPlayer.stop()
        watching?.close()
        fullBefore = fullScreen
        // Another file of the same torrent is the same title with another episode.
        if (media.isUnlinkedPlayback()) watched.remove(media.id)
        watching = Watching(media, episodesOf(media), scope) { progressSent(media) }.also { it.open(episode, given = given) }
        show(Opened.Watch(media))
    }

    /** The video has the window for itself. Before it, one chooses on a page like any other. */
    val onVideo get() = watching?.onVideo == true

    private val read = HashMap<Int, ReadTitle>()

    fun chaptersOf(media: Media): ReadTitle = read.getOrPut(media.id) { ReadTitle(media, scope) }

    /** What is being read. It ends with the page. */
    var reading by mutableStateOf<Reading?>(null)
        private set

    internal val downloads by lazy {
        Downloads(scope, downloadFolder ?: configuredDownloadsRoot()).also { all ->
            val together = Together()
            scope.launch { all.library.collect { downloaded = together.part(it) } }
        }
    }
    internal val songPlayer = SongPlayer(scope) { downloads }

    private var downloaded by mutableStateOf<Float?>(null)

    val updates = Updates(scope, ::closeAll)

    /**
     * How far the downloads are, or a new version of the app, from 0 to 1, and 0 while that isn't known. Null while there are none, and
     * offline, where they only wait.
     */
    val downloading get() = updates.part ?: downloaded.takeUnless { offlineMode }

    /** What Home says one is watching, for menus outside the window, so without adult titles. Null while that isn't known. */
    val continuing: HomeRow? get() {
        val none = HomeRow("", "", emptyList())
        if (account == null) return none
        val rows = (home as? Load.Done)?.value ?: return null
        return rows.firstOrNull { it.key == HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING) }?.let { row -> row.copy(media = row.media.filterNot { it.isAdult }) } ?: none
    }

    fun read(media: Media, chapter: MangaChapter, saved: List<MangaChapter>? = null) {
        reading?.close()
        fullBefore = fullScreen
        reading = Reading(media, if (saved == null) chaptersOf(media) else ReadTitle(media, scope), scope, saved) { progressSent(media) }.also { it.open(chapter) }
        show(Opened.Read(media))
    }

    private val novels = HashMap<Int, NovelTitle>()

    fun novelOf(media: Media): NovelTitle = novels.getOrPut(media.id) { NovelTitle(media, scope) }

    /** The novel that is being read. It ends with the page. */
    var novel by mutableStateOf<NovelReading?>(null)
        private set

    fun read(media: Media, chapter: ShowResponse) {
        val title = novelOf(media)
        read(media, OnlineNovel(title), title.order.indexOf(chapter))
    }

    /** A novel that lies on this computer, where one was in it. */
    fun read(media: Media, book: OwnNovel) = read(media, book, book.lastFile())

    internal fun read(media: Media, book: NovelBook, file: Int) {
        novel?.close()
        fullBefore = fullScreen
        novel = NovelReading(media, book, scope).also { it.open(file) }
        show(Opened.Novel(media))
    }

    private fun progressSent(media: Media) {
        mine[media.id]?.let { mine[media.id] = it.copy(status = media.userStatus ?: it.status, progress = media.userProgress ?: it.progress) }
    }

    /** Tells the lists that all chapters up to [number] were read. */
    fun readUpTo(media: Media, number: Int) {
        scope.launch {
            ReadingRecord(media).tell(number) { snackString(it) }
            progressSent(media)
        }
    }

    /** Pages of a manga or a novel are in the window, and nothing else. */
    val reads get() = reading != null || novel != null

    /** Nothing but the video, or what is being read, is in the window. */
    val alone get() = onVideo || reads

    /** Before the app ends: everything remembers how far one was. */
    fun closeAll() {
        stopAlertPolling()
        DesktopDiscordPresence.shutdown()
        bulk.cancel()
        songPlayer.stop()
        watching?.close()
        reading?.close()
        novel?.close()
    }

    private fun stopReading() {
        if (reading != null && opened.none { it is Opened.Read }) { reading?.close(); reading = null; fullScreen = fullBefore }
        if (novel != null && opened.none { it is Opened.Novel }) { novel?.close(); novel = null; fullScreen = fullBefore }
    }

    private fun stopWatching() {
        if (watching == null || opened.any { it is Opened.Watch }) return
        watching?.close()
        watching = null
        fullScreen = fullBefore
    }

    /** The title whose list editor is open. */
    internal var pointedCover: PreviewTarget? = null
    internal var preview by mutableStateOf<PreviewTarget?>(null)
    var editing by mutableStateOf<Media?>(null)

    /** Nothing about the list is guessed: the editor comes once the title's own facts are there. */
    fun edit(media: Media) {
        editing = media
        if (mine[media.id] == null || details[media.id] !is Load.Done) loadDetails(media)
    }

    val panel = SidePanel()

    /** Whether a title's panel shows the order of its series instead of the facts; null until one of them was chosen. */
    var ordersInPanel by mutableStateOf<Boolean?>(null)

    /** The order comes first for a title with something before or after it. */
    fun showsOrder(media: Media) = InfoSection.WATCH_ORDER in titleParts && ordersInPanel ?: (media.prequel != null || media.sequel != null)

    /** Whether a small card tells more about the cover under the mouse. */
    var taste by mutableStateOf(Taste.saved())
        private set

    fun readTaste() {
        taste = Taste.saved()
        pace = taste.time
    }

    /** The picture whose colours the page has. */
    var artwork by mutableStateOf<String?>(null)

    var genres by mutableStateOf<Load<List<String>>?>(null)
        private set

    /** A picture of a title from each genre. */
    val genrePictures = mutableStateMapOf<String, String>()
    private val inGenre = mutableMapOf<Opened.Genre, Listing<Media>>()

    var query by mutableStateOf("")
        private set
    var searchIn by mutableStateOf(SearchIn.ALL)
        private set

    /** What anime and manga are narrowed by. The words are in [query]. */
    var filters by mutableStateOf(noFilters(Kind.ANIME))
        private set
    var everything by mutableStateOf<Load<MixedSearchResults>?>(null)
        private set
    var foundFaces by mutableStateOf<Listing<Face>?>(null)
        private set
    var found by mutableStateOf<Listing<Media>?>(null)
        private set
    private var searching: Job? = null
    private var beforeSearch = Tab.ANIME

    /** Goes to a page, unless it is the one on screen already. */
    private fun show(new: Opened) {
        if (opened.lastOrNull()?.key == new.key) return
        editing = null
        opened += new
    }

    fun select(new: Tab) {
        editing = null
        opened.clear()
        stopWatching()
        stopReading()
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

    var hideAlertDot by mutableStateOf(!PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot))
        private set

    /** What the sidebar badge shows: 0 when the user chose to hide the notification dot. */
    val shownUnread: Int get() = if (hideAlertDot) 0 else unread

    var mutedAlertTypes by mutableStateOf(PrefManager.getVal<Set<String>>(PrefName.AnilistFilteredTypes))
        private set

    var subscriptionsVersion by mutableIntStateOf(0)
        private set

    var stories by mutableStateOf<List<ProfileUser>?>(null)
        private set
    var storiesLoading by mutableStateOf(false)
        private set
    var storiesVersion by mutableIntStateOf(0)
        private set
    var viewingStories by mutableStateOf<StoriesViewerState?>(null)
        private set
    private var storiesJob: Job? = null

    fun changeHideAlertDot(hide: Boolean) {
        hideAlertDot = hide
        PrefManager.setVal(PrefName.ShowNotificationRedDot, !hide)
    }

    fun alertFiltersChanged() {
        mutedAlertTypes = PrefManager.getVal(PrefName.AnilistFilteredTypes)
    }

    fun subscriptionsChanged() {
        subscriptionsVersion++
        rescheduleAlerts()
    }

    fun refreshUnreadCount() {
        unread = DesktopAlerts.totalUnread(CommentsOptIn.isEnabled())
    }

    fun markAlertsSeen(kind: AlertKind) {
        when (kind) {
            AlertKind.ALL -> {
                PrefManager.setVal(PrefName.UnreadUserNotifications, 0)
                PrefManager.setVal(PrefName.UnreadMediaNotifications, 0)
                PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 0)
                PrefManager.setVal(PrefName.UnreadCommentNotifications, 0)
                Anilist.unreadNotificationCount = 0
            }
            AlertKind.USER -> PrefManager.setVal(PrefName.UnreadUserNotifications, 0)
            AlertKind.MEDIA -> PrefManager.setVal(PrefName.UnreadMediaNotifications, 0)
            AlertKind.SUBSCRIPTIONS -> PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 0)
            AlertKind.COMMENTS -> PrefManager.setVal(PrefName.UnreadCommentNotifications, 0)
        }
        refreshUnreadCount()
    }

    fun loadStories(forceRefresh: Boolean = false) {
        if (account == null || offline) {
            stories = emptyList()
            storiesLoading = false
            return
        }
        if (stories == null && !forceRefresh) {
            Anilist.query.savedUserStatus()?.let { stories = it }
        }
        storiesJob?.cancel()
        storiesLoading = true
        storiesJob = scope.launch {
            val fetched = withContext(Dispatchers.IO) { StoriesHelper.fetchLenient(forceRefresh) }
            if (StoriesHelper.shouldReplace(stories, fetched)) {
                stories = fetched
            }
            storiesLoading = false
            storiesVersion++
        }
    }

    fun openStories(users: List<ProfileUser>, index: Int) {
        viewingStories = StoriesViewerState(users, index)
    }

    fun closeStories() {
        viewingStories = null
        stories = stories?.let(StoriesHelper::sort)
        storiesVersion++
    }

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
                scope.launch { refreshUnreadCount() }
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
        show(post)
        loadPost(post)
    }

    val profiles = mutableStateMapOf<Int, Load<Profile>>()
    val stats = mutableStateMapOf<Int, Load<Query.StatisticsUser>>()
    private val postsOf = mutableStateMapOf<Int, Listing<Activity>>()

    fun openProfile(id: Int, name: String, face: String? = null) {
        show(Opened.Profile(id, name, face))
        if (profiles[id].isMissing) loadProfile(id)
    }

    /** One's own profile lies over every tab, so none of them is where one is then. */
    val inSettings get() = opened.lastOrNull() == Opened.Settings
    val onOwnProfile get() = account != null && opened.any { it is Opened.Profile && it.id == Anilist.userid }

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

    internal var social: SocialWriter = AnilistSocialWriter

    fun postsOf(id: Int): Listing<Activity> = postsOf.getOrPut(id) { posts { page -> Anilist.query.getFeed(id, page = page) } }

    internal fun setPostsOf(id: Int, listing: Listing<Activity>) {
        postsOf[id] = listing
    }

    fun reloadPostsOf(id: Int) {
        postsOf[id]?.stop()
        postsOf[id] = posts { page -> Anilist.query.getFeed(id, page = page) }
    }

    fun removeActivity(id: Int) {
        feeds.values.forEach { it.remove { post -> post.id == id } }
        postsOf.values.forEach { it.remove { post -> post.id == id } }
        replies.remove(id)
    }

    fun replaceActivity(updated: Activity) {
        feeds.values.forEach { it.replace(updated) }
        postsOf.values.forEach { it.replace(updated) }
        (replies[updated.id] as? Load.Done)?.value?.let { (_, answers) ->
            replies[updated.id] = Load.Done(updated to answers)
        }
    }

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
                if (!user.isFollowing && user.isFollowRequested == true) social.cancelFollowRequest(user.id).also { if (it) user.isFollowRequested = false }
                else social.toggleFollow(user.id)?.let {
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
            val ok = attempt { social.toggleLike(id, type) } == true
            if (!ok) snackString(R.string.activity_like_failed)
            answer(ok)
        }
    }

    val characters = mutableStateMapOf<Int, Load<Character>>()
    val authors = mutableStateMapOf<Int, Load<Author>>()
    val studios = mutableStateMapOf<String, Load<Studio>>()

    fun open(character: Character) {
        show(Opened.Person(character))
        if (characters[character.id].isMissing) loadCharacter(character)
    }

    fun open(author: Author) {
        show(Opened.Staff(author))
        if (authors[author.id].isMissing) loadAuthor(author)
    }

    fun open(studio: Studio) {
        show(Opened.House(studio))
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

    /** The order has the number of most titles; the others are searched for by name, as on the phone. */
    fun openStop(item: WatchOrderItem) {
        val id = item.anilistId.trim().toIntOrNull()?.takeIf { it > 0 }
        if (id != null) openTitle(id, "order $id") else searchAnywhere(item.name, SearchIn.ANIME)
    }

    /** By title number: feed and alerts know little more than that. */
    fun openTitle(id: Int, cover: String) {
        (details[id] as? Load.Done)?.let { return open(it.value, cover) }
        scope.launch { attempt { Anilist.query.getMedia(id) }?.let { open(it, cover) } ?: snackString(whatWentWrong()) }
    }

    val mine = mutableStateMapOf<Int, Mine>()

    /** Saves with the Android app's own code: what a tracker doesn't take waits and is sent again later. */
    /** [score] as it was typed. */
    fun save(media: Media, edit: ListEdit, score: String, hidden: Boolean, saved: (Boolean) -> Unit) {
        scope.launch {
            val raw = ScoreFormats.editedRaw(media.userScore, score, userScoreFormat())
            val ok = attempt { saveListEntry(media, edit.copy(score = raw, malScore = raw ?: media.userScore.takeIf { it > 0 })) } == true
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

    private val sending = mutableSetOf<Int>()

    /** Shown at once; it goes back if AniList doesn't take it. */
    fun toggleFavourite(media: Media) {
        if (!sending.add(media.id)) return
        val known = (details[media.id] as? Load.Done)?.value
        val now = !(known ?: media).isFav
        fun show(on: Boolean) = setOfNotNull(media, known).forEach {
            if (it.isFav != on) it.favourites = it.favourites?.plus(if (on) 1 else -1)
            it.isFav = on
        }.also { mine[media.id]?.let { known -> mine[media.id] = known.with(on) } }
        show(now)
        scope.launch {
            val type = if (media.manga != null) AnilistMutations.FavType.MANGA else AnilistMutations.FavType.ANIME
            val ok = attempt { Anilist.mutation.toggleFav(type, media.id) } == true
            sending -= media.id
            if (ok) return@launch Refresh.all()
            show(!now)
            snackString(whatWentWrong())
        }
    }

    private var bulkOwner: Int? = null
    internal val bulk = BulkProgress(scope) { changes ->
        val owner = bulkOwner ?: return@BulkProgress
        var succeeded = 0
        for ((media, before) in changes) {
            if (owner != Anilist.userid || offline) break
            if (advanceOne(media, before, owner)) succeeded++
        }
        if (succeeded > 0) Refresh.all()
        snackString("${text(if (succeeded == changes.size) R.string.list_updated else R.string.list_update_failed)} ($succeeded/${changes.size})")
    }

    internal fun scheduleProgress(changes: List<Advance>) {
        if (offline || bulk.busy) return
        bulkOwner = Anilist.userid ?: return
        bulk.schedule(changes)
    }

    /** Recheck status and progress before changing a title that may have moved elsewhere. */
    private suspend fun advanceOne(media: Media, expected: Mine?, owner: Int?): Boolean {
        if (!sending.add(media.id)) return false
        try {
            val entry = attempt { Anilist.query.listEntry(media.id) } as? ListEntry.Found ?: return false
            if (owner != Anilist.userid || offline) return false
            if (expected != null && (entry.progress != expected.progress || entry.status != expected.status || !canAdvance(expected, media))) return false
            val next = entry.progress + 1
            if (next > (media.totalProgress() ?: Int.MAX_VALUE)) return false
            val status = if (entry.status == "REPEATING") "REPEATING" else "CURRENT"
            if (attempt { saveListEntry(media, next, status, null, null, null) } != true) return false
            if (expected == null) changed(media) else mine[media.id] = (mine[media.id] ?: expected).copy(progress = next)
            return true
        } finally { sending -= media.id }
    }

    fun advance(media: Media) {
        if (bulk.busy || offline) return
        val owner = Anilist.userid ?: return
        scope.launch { snackString(if (advanceOne(media, null, owner)) R.string.list_updated else R.string.list_update_failed) }
    }

    /** What the search field that is always there offers while one writes. */
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
        private set
    private var suggesting: Job? = null
    /** What the page on screen is about, if it is only one of the two. */
    private val kindHere get() = tab.kind ?: tab.list ?: searchIn.kind.takeIf { tab == Tab.SEARCH }
    private val kindToSuggest get() = kindHere ?: Kind.ANIME

    /** Opens the title itself, or searches for the words. */
    fun take(index: Int) {
        val taken = suggestions.getOrNull(index) ?: return
        suggesting?.cancel()
        suggestions = emptyList()
        when {
            taken.title != null -> {
                FoundTitles.remember(taken.words.ifEmpty { taken.label }, taken.title)
                open(taken.title, "suggested ${taken.title.id}")
            }
            taken.words.isEmpty() -> browse(kindToSuggest)
            else -> searchAnywhere(taken.words)
        }
    }

    private val knownTitles get() = (rows.values.flatMap { (it as? Load.Done)?.value.orEmpty().values } + lists.values.flatMap { (it as? Load.Done)?.value.orEmpty().values }).flatten()

    private fun titled(title: Media) = Suggestion(
        "", title.userPreferredName, title = title,
        detail = listOfNotNull(title.format?.let(::words), (title.anime?.seasonYear ?: title.startDate?.year)?.toString()).joinToString("  "),
    )

    /** An earlier search as the title it led to, else as the title on one's pages that begins like it, else as words to search for again. */
    private fun endedAt(search: String): Suggestion {
        val title = FoundTitles.all().find { it.words.equals(search, ignoreCase = true) }?.title
            ?: knownTitles.filter { title -> listOfNotNull(title.userPreferredName, title.name, title.nameRomaji).any { it.startsWith(search, ignoreCase = true) } }.minByOrNull { it.userPreferredName.length }
        return title?.let(::titled) ?: Suggestion(search, searchedBefore = true)
    }

    /** The latest searches while the field is empty, then titles: known ones at once, the others when AniList has answered. */
    fun suggest(text: String) {
        suggesting?.cancel()
        val kind = kindToSuggest
        val words = text.trim()
        val recent = PrefManager.getVal<List<SearchHistory>>(kind.searches).sortedByDescending { it.time }.map { it.search }
        if (words.isEmpty()) {
            // An emptied field ends the search, unless filters still say what is wanted.
            if (tab == Tab.SEARCH) if (searchIn.kind != null && SearchStatePolicy.hasActiveFilters(filters)) search(text = "") else select(beforeSearch)
            val found = FoundTitles.all().filter { kindHere == null || (it.title.manga != null) == (kind == Kind.MANGA) }
            val times = PrefManager.getVal<List<SearchHistory>>(kind.searches).filter { word -> found.none { it.words.equals(word.search, ignoreCase = true) } }
                .map { it.time to endedAt(it.search) } + found.map { it.at to titled(it.title) }
            suggestions = times.sortedByDescending { it.first }.map { it.second }.distinctBy { it.title?.id ?: it.words }.take(5) + Suggestion("", "Browse with filters")
            return
        }
        val before = recent.filter { it.startsWith(words, ignoreCase = true) && !it.equals(words, ignoreCase = true) }.take(2)
        fun show(titles: List<Media>) {
            val ordered = titles.distinctBy { it.id }.sortedBy { it.nearTo(words) }
            // A name that is also a title opens the title.
            val searches = before.filter { search -> ordered.none { it.userPreferredName.equals(search, ignoreCase = true) } }
            val (main, other) = ordered.partition { (it.manga != null) == (kind == Kind.MANGA) }
            val room = SUGGESTED - searches.size
            // Both kinds; more of the one that the page is about.
            val beside = other.take(if (kindHere == null) room / 2 else room / 3)
            val first = main.take(room - beside.size)
            suggestions = (searches.map(::endedAt) + (first + other.take(room - first.size)).map { titled(it) }).distinctBy { it.title?.id ?: it.words } + Suggestion(words, "Show all results")
        }
        val known = knownTitles.filter { it.nearTo(words) < FAR }
        show(known)
        suggesting = scope.launch {
            delay(TYPING_MS)
            // AniList says no for a moment when it was asked too often. Typing on ends the waiting.
            repeat(SUGGEST_TRIES) {
                val found = attempt { Anilist.query.searchAll(words) } ?: return@repeat delay(SUGGEST_AGAIN_MS)
                // The answer knows more about a title than the rows do.
                val fresh = (found.anime + found.manga).associateBy { it.id }
                show(known.map { fresh[it.id] ?: it } + fresh.values)
                return@launch
            }
        }
    }

    /** False when there were none. */
    fun stopSuggesting(): Boolean {
        suggesting?.cancel()
        return suggestions.isNotEmpty().also { suggestions = emptyList() }
    }

    /** Opens the results for [text] and remembers it. */
    fun searchAnywhere(text: String, where: SearchIn = if (tab == Tab.SEARCH) searchIn else (tab.kind ?: tab.list)?.search ?: SearchIn.ALL) {
        suggesting?.cancel()
        suggestions = emptyList()
        if (text.isBlank()) return
        val kind = where.kind ?: kindToSuggest
        PrefManager.setVal(kind.searches, SearchStatePolicy.addHistoryEntry(PrefManager.getVal<List<SearchHistory>>(kind.searches), text, System.currentTimeMillis()))
        if (tab != Tab.SEARCH) beforeSearch = tab
        select(Tab.SEARCH)
        search(text = text, where = where, wait = 0, again = true)
    }

    /** All titles of [kind], to be narrowed by the filters. */
    fun browse(kind: Kind) {
        suggesting?.cancel()
        suggestions = emptyList()
        if (tab != Tab.SEARCH) beforeSearch = tab
        select(Tab.SEARCH)
        search(text = "", where = kind.search, wait = 0, again = true)
    }

    fun filter(new: AniMangaSearchResults) {
        filters = new
        search(wait = FILTER_MS, again = true)
    }

    var account by mutableStateOf<Account?>(null)
        private set
    var malAccount by mutableStateOf<MalAccount?>(null)
        private set
    var anilistExpiryDays by mutableStateOf<Long?>(null)
        private set
    var tokenExpired by mutableStateOf(false)
        private set
    var dismissedExpiryBanner by mutableStateOf(false)
    var listSyncOpen by mutableStateOf(false)
    var home by mutableStateOf<Load<List<HomeRow>>?>(null)
        private set
    val lists = mutableStateMapOf<Kind, Load<Map<String, List<Media>>>>()

    /** What each list is narrowed and sorted by. */
    val listFilters = mutableStateMapOf(*Kind.entries.map { kind ->
        val sort = ListSort.fromPref(PrefManager.getVal(if (kind == Kind.ANIME) PrefName.AnimeListSortOrder else PrefName.MangaListSortOrder))
        kind to UserListFilter(sort = sort, listSorts = ListSort.decode(PrefManager.getVal(kind.listSorts)).toMutableMap())
    }.toTypedArray())

    fun filterList(kind: Kind, new: UserListFilter) {
        if (new.listSorts != listFilters[kind]?.listSorts) PrefManager.setVal(kind.listSorts, ListSort.encode(new.listSorts))
        listFilters[kind] = new
    }

    fun signIn() = Anilist.loginIntent(checkNotNull(currContext()))

    fun signInMal() = MAL.loginIntent(checkNotNull(currContext()))

    /** The browser has sent the person back with [link]. */
    fun signedIn(link: String) {
        scope.launch {
            if (!withContext(Dispatchers.IO) {
                if (!AnilistLogin.finish(link)) return@withContext false
                moveTokenToSecretStore()
                true
            }) return@launch
            tokenExpired = false
            dismissedExpiryBanner = false
            forgetPages()
            select(Tab.HOME)
            loadAccount()
        }
    }

    /** Finishes a MyAnimeList OAuth redirect without ever logging the callback link or tokens. */
    fun signedInMal(link: String) {
        when (val parsed = MALOAuth.parseCallback(link)) {
            is MALOAuth.CallbackResult.Denied -> {
                val verifier = MALOAuth.SessionStore.consumeSession(parsed.state)
                snackString(if (verifier == null) R.string.mal_login_session_invalid else R.string.mal_login_cancelled)
            }
            is MALOAuth.CallbackResult.Invalid -> snackString(R.string.mal_login_uri_not_found)
            is MALOAuth.CallbackResult.Success -> {
                val verifier = MALOAuth.SessionStore.consumeSession(parsed.state)
                if (verifier == null) {
                    snackString(R.string.mal_login_session_invalid)
                    return
                }
                snackString(R.string.logging_in_mal)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { MAL.exchangeAuthorizationCode(parsed.code, verifier) }
                    if (!ok) {
                        snackString(R.string.mal_login_failed)
                        return@launch
                    }
                    if (Anilist.token.isNullOrBlank() && Anilist.userid == null) {
                        rescueMode = true
                        PrefManager.setVal(PrefName.RescueMode, true)
                    }
                    withContext(Dispatchers.IO) { runCatching { MAL.query.getUserData(quick = true) } }
                    showMalAccount()
                    sendWhatWaits()
                    scheduleDailyListSync()
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { MAL.query.getUserData() } }
                        showMalAccount()
                    }
                }
            }
        }
    }

    fun signOut() {
        bulk.cancel()
        stopAlertPolling()
        PrefManager.setVal(PrefName.LastAnilistNotificationId, 0)
        Anilist.query.clearUserStatusCache()
        dailySyncJob?.cancel()
        dailySyncJob = null
        scope.launch {
            withContext(Dispatchers.IO) {
                secretStore?.delete(KEYCHAIN_ANILIST_TOKEN)
                Anilist.removeSavedToken()
            }
            account = null
            anilistExpiryDays = null
            tokenExpired = false
            dismissedExpiryBanner = false
            listSyncOpen = false
            forgetPages()
            select(Tab.ANIME)
        }
    }

    fun signOutMal() {
        dailySyncJob?.cancel()
        dailySyncJob = null
        listSyncOpen = false
        scope.launch {
            withContext(Dispatchers.IO) { MAL.removeSavedToken() }
            malAccount = null
        }
    }

    internal fun showMalAccount() {
        malAccount = if (MAL.token.isNullOrBlank()) null else MalAccount(MAL.username.orEmpty(), MAL.avatar)
    }

    private suspend fun restoreMalLogin() {
        val ok = withContext(Dispatchers.IO) { MAL.getSavedToken() }
        if (!ok) return
        showMalAccount()
        if (MAL.username.isNullOrBlank()) {
            withContext(Dispatchers.IO) { runCatching { MAL.query.getUserData(quick = true) } }
            showMalAccount()
        }
        sendWhatWaits()
        scheduleDailyListSync()
    }

    private fun moveTokenToSecretStore() {
        val store = secretStore ?: return
        val token = Anilist.token?.takeIf { it.isNotEmpty() } ?: return
        if (store.set(KEYCHAIN_ANILIST_TOKEN, token)) {
            PrefManager.removeVal(PrefName.AnilistToken)
        }
    }

    private fun restoreLogin() {
        val store = secretStore
        if (store == null) {
            Anilist.getSavedToken()
            return
        }
        val plain = PrefManager.getVal(PrefName.AnilistToken, null as String?)?.takeIf { it.isNotEmpty() }
        if (plain != null && store.set(KEYCHAIN_ANILIST_TOKEN, plain)) {
            PrefManager.removeVal(PrefName.AnilistToken)
        }
        val saved = store.get(KEYCHAIN_ANILIST_TOKEN)?.takeIf { it.isNotEmpty() } ?: plain
        if (saved == null) {
            Anilist.getSavedToken()
            return
        }
        Anilist.token = saved
        if (Anilist.userid == null) Anilist.userid = PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
        if (Anilist.username == null) Anilist.username = PrefManager.getNullableVal<String>(PrefName.AnilistUserName, null)?.ifEmpty { null }
        if (Anilist.avatar == null) Anilist.avatar = PrefManager.getVal<String>(PrefName.AnilistAvatar).ifEmpty { null }
        if (Anilist.episodesWatched == null) Anilist.episodesWatched = PrefManager.getVal<Int>(PrefName.AnilistEpisodesWatched).takeIf { it >= 0 }
        if (Anilist.chapterRead == null) Anilist.chapterRead = PrefManager.getVal<Int>(PrefName.AnilistChaptersRead).takeIf { it >= 0 }
    }

    /** All of them say something about the account: scores, progress, adult titles. */
    private fun forgetPages() {
        home = null
        homeMedia = null
        LastHome.forget()
        week = null
        genres = null
        lists.clear()
        rows.clear()
        details.clear()
        inGenre.clear()
        watchOrders.clear()
        news.clear()
        adaptations.clear()
        feeds.clear()
        profiles.clear()
        stats.clear()
        postsOf.clear()
        alerts = null
        storiesJob?.cancel()
        stories = null
        storiesLoading = false
        viewingStories = null
        unread = 0
        mine.clear()
    }

    private var alertPollJob: Job? = null
    private var subscriptionPollJob: Job? = null
    private var commentPollJob: Job? = null
    private var dailySyncJob: Job? = null

    private val offline get() = PrefManager.getVal<Boolean>(PrefName.OfflineMode)

    var incognito by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.Incognito))
        private set
    var rescueMode by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.RescueMode))
        private set
    var offlineMode by mutableStateOf(PrefManager.getVal<Boolean>(PrefName.OfflineMode))
        private set
    var accountTrayOpen by mutableStateOf(false)
    var confirmingSignOut by mutableStateOf(false)

    fun toggleMode(toggled: AppMode) {
        val prev = AppModeState(incognito = incognito, rescue = rescueMode, offline = offlineMode)
        val next = nextModeState(prev, toggled)
        if (next.incognito != prev.incognito) {
            incognito = next.incognito
            PrefManager.setVal(PrefName.Incognito, next.incognito)
            if (next.incognito) DesktopDiscordPresence.teardown()
        }
        if (next.rescue != prev.rescue) {
            rescueMode = next.rescue
            PrefManager.setVal(PrefName.RescueMode, next.rescue)
            if (!next.rescue) {
                sendWhatWaits()
                if (!offline) scope.launch(Dispatchers.IO) { syncPendingDeletions() }
            }
        }
        if (next.offline != prev.offline) {
            changeOffline(next.offline)
        }
    }

    fun changeOffline(on: Boolean) {
        offlineMode = on
        PrefManager.setVal(PrefName.OfflineMode, on)
        if (on) {
            stopAlertPolling()
            DesktopDiscordPresence.teardown()
            dailySyncJob?.cancel()
            bulk.cancel()
            downloads.pauseAll()
            settingsPart = Part.DOWNLOADS
        } else {
            downloads.resumeQueued()
            rescheduleAlerts()
            scheduleDailyListSync()
            loadTab()
        }
    }

    internal fun updateDailyListSync(on: Boolean) {
        if (!on) {
            dailySyncJob?.cancel()
            dailySyncJob = null
        } else {
            scheduleDailyListSync()
        }
    }

    private fun scheduleDailyListSync() {
        if (offline || !PrefManager.getVal<Boolean>(PrefName.ListSyncAuto)) return
        if (Anilist.token.isNullOrBlank() || MAL.token.isNullOrBlank()) return
        if (dailySyncJob?.isActive == true) return
        dailySyncJob = scope.launch(Dispatchers.IO) {
            while (PrefManager.getVal<Boolean>(PrefName.ListSyncAuto) && !offline &&
                !Anilist.token.isNullOrBlank() && !MAL.token.isNullOrBlank()
            ) {
                val now = System.currentTimeMillis()
                val last = PrefManager.getCustomVal(LAST_LIST_SYNC_KEY, 0L)
                if (now - last >= DAILY_LIST_SYNC_MS) {
                    val main = if (PrefManager.getVal<Int>(PrefName.ListSyncMain) == 1) MalListSync.Side.MAL else MalListSync.Side.ANILIST
                    var stopped = false
                    var written = 0
                    for (isAnime in listOf(true, false)) {
                        val changes = runCatching { MalListSync.load(isAnime, main) }.getOrNull()
                        if (changes == null) {
                            stopped = true
                            break
                        }
                        val res = runDailyListSync(changes) { MalListSync.tryWrite(it, main) }
                        written += res.written
                        if (res.stoppedEarly) {
                            stopped = true
                            break
                        }
                    }
                    if (!stopped) {
                        PrefManager.setCustomVal(LAST_LIST_SYNC_KEY, System.currentTimeMillis())
                        Logger.log("Desktop daily list sync: wrote $written entries")
                    }
                }
                delay(15 * 60 * 1000L)
            }
        }
    }

    var systemAlerts by mutableStateOf(PrefManager.getCustomVal(SYSTEM_NOTIFICATIONS_KEY, !System.getProperty("os.name").startsWith("Mac")))
        private set
    var askingAlerts by mutableStateOf(false)
        private set

    fun changeSystemAlerts(on: Boolean) {
        if (askingAlerts || on == systemAlerts) return
        if (!on) {
            systemAlerts = false
            PrefManager.setCustomVal(SYSTEM_NOTIFICATIONS_KEY, false)
            return
        }
        askingAlerts = true
        scope.launch {
            try {
                systemAlerts = withContext(Dispatchers.IO) { runCatching { windowSystem.requestAlerts() }.getOrDefault(false) }
                PrefManager.setCustomVal(SYSTEM_NOTIFICATIONS_KEY, systemAlerts)
                if (!systemAlerts) snackString(R.string.notifications_off_for_app)
            } finally { askingAlerts = false }
        }
    }

    private fun stopAlertPolling() {
        alertPollJob?.cancel()
        alertPollJob = null
        subscriptionPollJob?.cancel()
        subscriptionPollJob = null
        commentPollJob?.cancel()
        commentPollJob = null
    }

    fun rescheduleAlerts() {
        stopAlertPolling()
        startAlertPolling()
    }

    private fun startAlertPolling() {
        if (offline || System.getProperty("java.awt.headless") == "true") return
        val deliver: (String, String, String) -> Unit = { id, title, body ->
            if (systemAlerts && !offline) windowSystem.notify(id, title, body)
        }

        val subMinutes = AlertIntervals.minutesFor(AlertIntervals.subscriptions, PrefName.SubscriptionNotificationInterval)
        if (subMinutes > 0 && subscriptionPollJob?.isActive != true) {
            val intervalMs = subMinutes * 60_000L
            subscriptionPollJob = scope.launch {
                val last = PrefManager.getCustomVal(LAST_SUB_CHECK_KEY, 0L)
                var wait = (intervalMs - (System.currentTimeMillis() - last)).coerceIn(30_000L, intervalMs)
                while (!offline) {
                    delay(wait)
                    if (offline) break
                    DesktopSubscriptionChecker.check(deliver)
                    PrefManager.setCustomVal(LAST_SUB_CHECK_KEY, System.currentTimeMillis())
                    refreshUnreadCount()
                    wait = intervalMs
                }
            }
        }

        if (Anilist.token.isNullOrEmpty()) return

        val anilistMinutes = AlertIntervals.minutesFor(AlertIntervals.anilist, PrefName.AnilistNotificationInterval)
        if (anilistMinutes > 0 && alertPollJob?.isActive != true) {
            val intervalMs = anilistMinutes * 60_000L
            alertPollJob = scope.launch {
                val last = PrefManager.getCustomVal(LAST_ANILIST_CHECK_KEY, 0L)
                var wait = if (last == 0L) 15_000L else (intervalMs - (System.currentTimeMillis() - last)).coerceIn(15_000L, intervalMs)
                while (!Anilist.token.isNullOrEmpty() && !offline) {
                    delay(wait)
                    if (offline) break
                    DesktopAnilistAlertChecker.check(deliver)
                    PrefManager.setCustomVal(LAST_ANILIST_CHECK_KEY, System.currentTimeMillis())
                    refreshUnreadCount()
                    wait = intervalMs
                }
            }
        }

        val commentMinutes = AlertIntervals.minutesFor(AlertIntervals.comments, PrefName.CommentNotificationInterval)
        if (commentMinutes > 0 && CommentsOptIn.isEnabled() && commentPollJob?.isActive != true) {
            val intervalMs = commentMinutes * 60_000L
            commentPollJob = scope.launch {
                val last = PrefManager.getCustomVal(LAST_COMMENT_CHECK_KEY, 0L)
                var wait = (intervalMs - (System.currentTimeMillis() - last)).coerceIn(30_000L, intervalMs)
                while (!Anilist.token.isNullOrEmpty() && !offline && CommentsOptIn.isEnabled()) {
                    delay(wait)
                    if (offline || !CommentsOptIn.isEnabled()) break
                    DesktopCommentChecker.check(deliver)
                    PrefManager.setCustomVal(LAST_COMMENT_CHECK_KEY, System.currentTimeMillis())
                    refreshUnreadCount()
                    wait = intervalMs
                }
            }
        }
    }

    internal fun showAccount() {
        account = if (Anilist.token.isNullOrEmpty()) null else Account(
            Anilist.username.orEmpty(), Anilist.avatar, Anilist.bg, Anilist.episodesWatched, Anilist.chapterRead,
        )
        anilistExpiryDays = if (Anilist.token.isNullOrEmpty()) null else Anilist.getTokenExpiryDays()
        if (account == null) {
            tokenExpired = false
        } else if (anilistExpiryDays?.let { it <= 0L } == true) {
            tokenExpired = true
        }
        refreshUnreadCount()
        startAlertPolling()
    }

    private fun checkTokenRejected() {
        if (account != null && Anilist.lastError?.contains("Invalid token", ignoreCase = true) == true) {
            tokenExpired = true
        }
    }

    /** The page is there already with what was saved; only the name, the picture and the numbers are renewed. */
    private suspend fun loadAccountQuietly() {
        attempt { Anilist.query.getUserData() }
        checkTokenRejected()
        sendWhatWaits()
        showAccount()
    }

    /** Progress that couldn't be sent when it was made. */
    private fun sendWhatWaits() {
        if (!Anilist.token.isNullOrEmpty() || !MAL.token.isNullOrEmpty()) syncPendingProgressUpdates()
    }

    private suspend fun loadAccount() {
        showAccount()
        attempt { Anilist.query.getUserData() }
        checkTokenRejected()
        sendWhatWaits()
        showAccount()
        if (account != null && tab.needsAccount) loadTab()
    }

    /** What AniList said last about Home; recommendations that come later are only for this one. */
    private var homeMedia: Map<String, List<Media>>? = null

    /** The lists are shown as soon as they are there. New recommendations take two more long answers, so they follow. */
    fun loadHome(quietly: Boolean = false) = load({ home = it }, quietly) {
        val media = Anilist.query.initHomePage().takeIf { it.isNotEmpty() } ?: return@load null
        homeMedia = media
        val wanted = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))[HomeLayoutDefaults.RECOMMENDED]
        if (wanted && ForYou.isDue(false)) scope.launch {
            val rows = attempt { ForYou.refresh()?.let { homeRows(media, it) } } ?: return@launch
            if (homeMedia === media) home = Load.Done(rows)
        }
        homeRows(media, if (wanted) attempt { ForYou.saved() } else null)
    }

    private fun homeRows(media: Map<String, List<Media>>, picks: ForYouRows?): List<HomeRow> {
        val names = checkNotNull(currContext()).resources.getStringArray(R.array.home_layouts)
        val shown = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))
        return HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder)).filter { shown[it] }.flatMap { row ->
            if (row == HomeLayoutDefaults.RECOMMENDED) picks?.let { rows ->
                listOf(HomeRow(names[row], "recommended", rows.recommended)) + rows.because.map {
                    HomeRow(text(if (it.source.isAnime) R.string.because_you_watched else R.string.because_you_read, it.source.title), "because ${it.source.id}", it.items)
                }
            }.orEmpty() else listOfNotNull(HomeLayoutDefaults.keyOf(row)?.let { HomeRow(names[row], it, media[it].orEmpty()) })
        }.filter { it.media.isNotEmpty() }.also { rows -> Anilist.userid?.let { LastHome.save(rows, it) } }
    }

    fun loadList(kind: Kind, quietly: Boolean = false) = load({ lists[kind] = it }, quietly) {
        Anilist.userid?.let { Anilist.query.getMediaListsOrNull(kind == Kind.ANIME, it, ListSort.DEFAULT.prefKey) }?.filterValues { it.isNotEmpty() }
    }

    private fun loadTab() {
        tab.kind?.let(::loadRows)
        if (tab == Tab.CALENDAR) loadWeek()
        if (account != null) {
            if (tab == Tab.HOME) { loadHome(); loadStories() }
            if (tab == Tab.FEED) { loadFeed(); loadStories() }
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

    /** The title that starts by itself as soon as an extension has its next episode. */
    var startsAlone by mutableStateOf<Int?>(null)

    fun play(media: Media, cover: String) {
        startsAlone = media.id
        open(media, cover)
    }

    fun open(media: Media, cover: String) {
        if (tab == Tab.SEARCH && opened.isEmpty() && query.isNotBlank()) FoundTitles.remember(query, media)
        show(Opened.Title(media, cover))
        if (details[media.id].isMissing) loadDetails(media)
    }

    fun openGenre(name: String, kind: Kind) = show(Opened.Genre(name, kind))

    fun openTag(name: String, kind: Kind) = show(Opened.Genre(name, kind, tag = true))

    fun openRanking(rank: MediaRank, kind: Kind) = show(Opened.Genre(rankingWords(rank), kind, rank = rank))

    /** The orders to watch a title's series in, by its id. */
    val watchOrders = mutableStateMapOf<Int, Load<List<WatchOrder>>>()

    fun loadWatchOrder(media: Media) = load({ watchOrders[media.id] = if (it is Load.Failed) Load.Failed(text(R.string.watch_order_failed)) else it }) { watchOrders(media) }

    /** News items for a title, by its id. */
    val news = mutableStateMapOf<Int, Load<List<NewsItem>>>()

    fun loadNews(media: Media) = load({ news[media.id] = it }) { mediaNews(media) }

    /** Anime adaptation notes for a manga title, by its id. */
    val adaptations = mutableStateMapOf<Int, Load<MangaAnimeUtil.AnimeAdaptation>>()

    fun loadAdaptation(media: Media) = load({ adaptations[media.id] = it }) {
        MangaAnimeUtil.getAnimeAdaptation(MangaAnimeUtil.getSeriesFromMedia(media))
    }

    fun loadDetails(media: Media) = load({
        details[media.id] = it
        if (it is Load.Done) mine[media.id] = Mine(it.value)
    }) {
        Anilist.query.mediaDetails(media).takeIf { it.relations != null }
    }

    /** What the rows don't know about a title, for the small card beside its cover. */
    class Told(val story: String?, val genres: List<String>, val year: Int?)

    val told = mutableStateMapOf<Int, Told>()
    private val near = LinkedHashSet<Int>()

    /** A cover is on screen, so its card may be wanted soon. */
    fun saw(media: Media) {
        if (media.description == null && media.id !in told) near += media.id
    }

    /** Asks for this title and for the covers seen last, all at once: AniList allows few questions a minute. */
    fun tell(media: Media) {
        if (media.description != null || media.id in told || !near.remove(media.id)) return
        val ids = listOf(media.id) + near.toList().takeLast(49)
        near -= ids.toSet()
        scope.launch {
            val answer = attempt {
                Anilist.executeQuery<Query.Page>("{Page(perPage:50){media(id_in:[${ids.joinToString(",")}]){id description(asHtml:false) genres seasonYear startDate{year}}}}")?.data?.page?.media
            }
            if (answer == null) near += ids
            else answer.forEach { told[it.id] = Told(it.description, it.genres.orEmpty(), it.seasonYear ?: it.startDate?.year) }
        }
    }

    /** False when there was nothing to go back from. */
    fun back(): Boolean {
        // Out of full screen first, where the video or the reader brought the window there.
        if (alone && fullScreen && !fullBefore) { fullScreen = false; return true }
        if (opened.lastOrNull() is Opened.Read && reading?.mayLeave() == false) return true
        return (opened.removeLastOrNull() != null).also { stopWatching(); stopReading() }
    }

    internal var refreshNumber by mutableStateOf(0)
        private set

    /** Asks again for what is on screen. */
    fun refresh() {
        if (onVideo || refreshBusy()) return
        refreshNumber++
        when (val shown = opened.lastOrNull()) {
            is Opened.Title -> loadDetails(shown.media)
            is Opened.Watch -> watching?.reload()
            is Opened.Genre, Opened.Settings, is Opened.Read, is Opened.Novel -> Unit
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

    fun usualZoom() = zoomBy(1 / zoom)

    fun loadDubs() = load({ calendarDubs = it }) { CalendarDubs.load() }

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

    fun titlesOf(of: Opened.Genre): Listing<Media> = inGenre.getOrPut(of) {
        val kind = of.kind.api
        val one = mutableListOf(of.name)
        if (of.rank == null) return@getOrPut titles { page -> Anilist.query.searchAniManga(kind, page, PER_PAGE, sort = Anilist.sortBy[1], genres = one.takeIf { !of.tag }, tags = one.takeIf { of.tag }) }
        val by = RankingSearch.extras(of.rank, kind)
        val year = by["seasonYear"]?.toInt()
        titles { page -> Anilist.query.searchAniManga(kind, page, PER_PAGE, sort = by["sortBy"], format = by["format"], season = by["season"], seasonYear = year, startYear = year) }
    }

    private fun titles(ask: suspend (page: Int) -> AniMangaSearchResults?) =
        Listing<Media>(scope, { it.id }) { page -> ask(page)?.let { Batch(it.results, it.hasNextPage) } }

    /** [again] also when nothing changed about the words. */
    fun search(text: String = query, where: SearchIn = searchIn, wait: Long = TYPING_MS, again: Boolean = false) {
        if (text == query && where == searchIn && !again) return
        query = text
        searchIn = where
        where.kind?.takeIf { it.api != filters.type }?.let { kind ->
            // Formats, states and seasons aren't the same for both.
            filters = filters.copy(type = kind.api, format = null, status = null, source = null, season = null, seasonYear = null, startYear = null)
        }
        searching?.cancel()
        found?.stop()
        foundFaces?.stop()
        val words = text.trim()
        if (words.isEmpty() && where.kind == null) {
            found = null
            foundFaces = null
            everything = null
            return
        }
        searching = scope.launch {
            delay(wait)
            val chosen = filters.copy(search = words.ifEmpty { null }, sort = filters.sort ?: SearchFilterPolicy.DEFAULT_SORT.takeIf { words.isEmpty() }, perPage = PER_PAGE)
            when (where) {
                SearchIn.ALL -> load({ everything = it }) { Anilist.query.searchAll(words) }
                SearchIn.ANIME, SearchIn.MANGA -> found = titles { page -> Anilist.query.searchAniManga(chosen, page) }
                SearchIn.CHARACTERS -> foundFaces = faces({ Anilist.query.searchCharacters(it, words) }) { it.face(this@AppState) }
                SearchIn.STAFF -> foundFaces = faces({ Anilist.query.searchStaff(it, words) }) { it.face(this@AppState) }
                SearchIn.STUDIOS -> foundFaces = faces({ Anilist.query.searchStudios(it, words) }) { it.face(this@AppState) }
                SearchIn.USERS -> foundFaces = faces({ Anilist.query.searchUsers(it, words) }) { it.face(this@AppState) }
            }
        }
    }

    private fun <T> faces(ask: suspend (page: Int) -> SearchResults<T>?, face: (T) -> Face) =
        Listing<Face>(scope, { it.id }) { page -> ask(page)?.let { Batch(it.results.map(face), it.hasNextPage) } }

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
        PlayerButtons.offered = PlayerButtons.entries - PlayerButtons.Lock - PlayerButtons.WatchParty
        ani.dantotsu.connections.comments.CommentsOptIn.resetOnce()
        restoreLogin()
        showAccount()
        // As it was the last time, until AniList has answered.
        val last = Anilist.userid?.takeIf { account != null }?.let(LastHome::read)
        home = last?.let { Load.Done(it) }
        tab = SidebarTabs.start.takeIf { account != null || !it.needsAccount } ?: Tab.ANIME
        if (offline) openSettings(Part.DOWNLOADS) else {
            select(tab)
            if (last != null) loadHome(quietly = true)
            if (account != null) scope.launch { loadAccountQuietly() }
        }
        scope.launch {
            Refresh.changes.collect {
                if (offline) return@collect
                if (home is Load.Done) loadHome(quietly = true)
                lists.keys.toList().forEach { loadList(it, quietly = true) }
            }
        }
        // What couldn't be sent the last time.
        if (!offline) scope.launch { restoreMalLogin() }
        if (!offline) scope.launch(Dispatchers.IO) {
            syncPendingProgressUpdates()
            syncPendingDeletions()
        }
    }

    private companion object {
        /** Nobody says when the fingers are gone; without a word from them for this long, they are. */
        const val PINCH_ENDS_MS = 200L
        const val KEYCHAIN_ANILIST_TOKEN = "anilist_token"
        private const val LAST_SUB_CHECK_KEY = "desktop_last_sub_check"
        private const val LAST_ANILIST_CHECK_KEY = "desktop_last_anilist_check"
        private const val LAST_COMMENT_CHECK_KEY = "desktop_last_comment_check"
        private const val LAST_LIST_SYNC_KEY = "desktop_last_list_sync_ms"
        private const val DAILY_LIST_SYNC_MS = 24 * 60 * 60 * 1000L

        /** AniList allows few requests per minute, so typing doesn't send one per letter. */
        const val TYPING_MS = 600L

        /** How often suggestions are asked for, and how long between. */
        private const val SUGGEST_TRIES = 4
        private const val SUGGEST_AGAIN_MS = 5_000L

        /** Two genres pressed one after the other are one search. */
        const val FILTER_MS = 350L
        const val PER_PAGE = 50
        const val SUGGESTED = 6
        const val DAYS = 7L
    }
}

/** 0 for a title that starts with [words], more the further inside a name they are, [FAR] without them. */
private fun Media.nearTo(words: String): Int = listOfNotNull(userPreferredName, name, nameRomaji).minOf { name ->
    when {
        name.startsWith(words, ignoreCase = true) -> 0
        name.contains(" $words", ignoreCase = true) -> 1
        name.contains(words, ignoreCase = true) -> 2
        else -> FAR
    }
}

private const val FAR = 3

private fun noFilters(kind: Kind) = AniMangaSearchResults(kind.api, isAdult = false, results = mutableListOf(), hasNextPage = false)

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

private val Kind.listSorts get() = if (this == Kind.MANGA) PrefName.MangaListSorts else PrefName.AnimeListSorts

private val Kind.searches get() = if (this == Kind.MANGA) PrefName.SortedMangaSH else PrefName.SortedAnimeSH
