package ani.dantotsu.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.settings.saving.PrefManager
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.reader.NovelReaderPage
import ani.dantotsu.media.Media
import ani.dantotsu.desktop.player.PlayerPage
import ani.dantotsu.desktop.reader.ReaderPage
import ani.dantotsu.messages
import ani.dantotsu.snackString
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Room for the floating sidebar. Pictures go under it; what is read or pressed starts after it. */
val DESKTOP_START = SIDEBAR_WIDTH + 32.dp

/** Where a page starts depends on what is beside it: the sidebar, another column, or nothing as on a phone. */
val LocalPageStart = compositionLocalOf { DESKTOP_START }
val pageStart: Dp @Composable get() = LocalPageStart.current

val PAGE_END = 24.dp

/** Where a page without a picture on top starts: below the back button. */
val PAGE_TOP @Composable get() = if (LocalHeaderAbove.current) 16.dp else if (LocalFluent.current) LocalTopRoom.current + 12.dp else 60.dp / LocalZoom.current

/** As in GNOME's apps: sidebar and header bar are beside and above the page, and nothing of the window lies over it. */
val LocalHeaderAbove = staticCompositionLocalOf { false }

private data class Shown(val tab: Tab, val opened: Opened?, val depth: Int) {
    val key = if (opened == null) tab.name else "$depth ${opened.key}"
}

private const val STAYS_READY_MS = 250L

/** The page on screen. While it is swiped away, the way to the page below goes exactly as far as the fingers, and on from there. */
@Composable
private fun rememberPages(state: AppState): Transition<Shown> {
    val now = Shown(state.tab, state.opened.lastOrNull(), state.opened.size)
    val pages = remember { SeekableTransitionState(now) }
    val way = rememberTransition(pages)
    LaunchedEffect(now) {
        pages.animateTo(now)
        val below = Shown(state.tab, state.opened.getOrNull(now.depth - 2), now.depth - 1)
        snapshotFlow { state.swiped }.collectLatest { far ->
            // Gone for good, the next page of this effect ends it.
            if (now.depth == 0 || state.opened.size != now.depth) return@collectLatest
            if (far > 0f) {
                // What swings back at its end makes the whole way much longer than the page's own.
                if (pages.targetState != below) {
                    pages.seekTo(0f, below)
                    withFrameNanos {}
                }
                pages.seekTo(far * (SWIPE_MS * 1_000_000f / way.totalDurationNanos.coerceAtLeast(1)).coerceAtMost(1f), below)
            } else if (pages.targetState != now) {
                // The fingers can be on their way out again. Turning round here and once more would leave the page below unseen
                // until the very end, so it stays ready for a moment.
                pages.seekTo(0f, below)
                delay(STAYS_READY_MS)
                pages.snapTo(now)
            }
        }
    }
    return way
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(state: AppState, systemSidebar: Boolean) {
    if (LocalHeaderAbove.current) return CompositionLocalProvider(LocalPageStart provides FLUENT_PAGE_START) { Pages(state, systemSidebar, Modifier, wide = false) }
    if (!LocalFluent.current) return Pages(state, systemSidebar, Modifier, wide = false)
    val window = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(window.base)) {
        val sidebar = fluentSidebarWidth(maxWidth, state.alone, state.foldedSidebar)
        val video = state.alone
        val wide = sidebar > FLUENT_ICONS
        MaterialTheme(remember(window) { window.raised() }, typography = MaterialTheme.typography) {
            CompositionLocalProvider(LocalPageStart provides FLUENT_PAGE_START, LocalTopRoom provides TITLE_BAR) {
                Pages(state, systemSidebar, Modifier.padding(start = sidebar, top = if (video && !state.fullScreen && LocalTitleBar.current.ours) TITLE_BAR else 0.dp).fluentPage(alone = video), wide)
            }
        }
        if (!video) FluentSidebar(state, sidebar)
        // On the whole screen there is no title bar.
        if (!state.fullScreen) FluentTitleBar(video)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Pages(state: AppState, systemSidebar: Boolean, modifier: Modifier, wide: Boolean) = Surface(modifier.fillMaxSize().noticesKeys(), color = MaterialTheme.colorScheme.surface) { Shrinks {
    val fluent = LocalFluent.current
    val behindGlass = rememberHazeState()
    val calm = LocalCalm.current
    val pictures = rememberHazeState()
    Box(if (systemSidebar) Modifier else Modifier.hazeSource(behindGlass)) { Zooms(state.zoom) {
        Glow(state.artwork, Modifier.hazeSource(pictures))
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            // Keeps where a page was scrolled to while another is open over it.
            val pages = rememberSaveableStateHolder()
            rememberPages(state).AnimatedContent(
                Modifier.fillMaxSize(),
                transitionSpec = {
                    val sameTab = initialState.tab == targetState.tab
                    val forward = if (sameTab) targetState.depth.compareTo(initialState.depth) else 0
                    if (forward < 0 && state.swiped > 0f && !calm) swipedAway() else pageChange(forward, calm)
                },
                contentKey = { it.key },
            ) { shown ->
                CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalPage provides this, LocalPictures provides pictures, LocalApp provides state) {
                    pages.SaveableStateProvider(shown.key) {
                        when (val opened = shown.opened) {
                            is Opened.Title -> TitlePage(state, opened)
                            is Opened.Genre -> GenrePage(state, opened)
                            is Opened.Person -> CharacterPage(state, opened.character)
                            is Opened.Staff -> StaffPage(state, opened.author)
                            is Opened.House -> StudioPage(state, opened)
                            is Opened.Post -> PostPage(state, opened)
                            is Opened.Profile -> ProfilePage(state, opened)
                            Opened.Settings -> SettingsPage(state)
                            // Kept by the page: while it leaves, the app has let go of it already.
                            is Opened.Watch -> remember { state.watching }?.let { PlayerPage(state, it) }
                            is Opened.Read -> remember { state.reading }?.let { ReaderPage(state, it) }
                            is Opened.Novel -> remember { state.novel }?.let { NovelReaderPage(state, it) }
                            null -> TabPage(state, shown.tab, ownField = !systemSidebar && !wide)
                        }
                    }
                }
            }
        }
    } }
    Box {
        if (!systemSidebar && !fluent) {
            if (!state.alone) Sidebar(state, behindGlass)
            if (state.opened.isNotEmpty() && !state.alone) BackButton(state, behindGlass)
        }
        state.editing?.let { media ->
            val known = state.details[media.id]
            val mine = state.mine[media.id]
            if (known is Load.Done && mine != null) key(media.id) { ListEditor(known.value, mine, state) { state.editing = null } }
            else if (known is Load.Failed) LaunchedEffect(media) {
                snackString(known.message)
                state.editing = null
            }
        }
        state.ownTorrent?.let { asked -> key(asked) { OwnTorrentSheet(state, asked) { state.ownTorrent = null } } }
        var showWelcome by remember {
            mutableStateOf(
                !PrefManager.getCustomVal("desktop_first_start_done", false) &&
                    state.account == null &&
                    System.getProperty("java.awt.headless") != "true",
            )
        }
        if (showWelcome) {
            val dismiss = {
                PrefManager.setCustomVal("desktop_first_start_done", true)
                showWelcome = false
            }
            Sheet(rememberSheet(dismiss), {}) {
                Text("Welcome to Editotsu", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Choose how Editotsu looks on your computer. You can change everything later in Settings.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Choice(
                    listOf("System", "Light", "Dark"),
                    state.look.mode,
                    { mode -> state.change(state.look.copy(mode = mode)) },
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp, Alignment.End)) {
                    Capsule(text(R.string.login_with_anilist), true) {
                        dismiss()
                        state.signIn()
                    }
                    Capsule("Get started", true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                        dismiss()
                    }
                }
            }
        }
        if (state.bulk.pending.isNotEmpty()) {
            Surface(Modifier.align(Alignment.BottomCenter).padding(20.dp), shape = cardShape(20.dp),
                color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text("${text(R.string.update_progress)}  +1 × ${state.bulk.pending.size}")
                    Capsule(text(R.string.undo), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { state.bulk.undo() }
                }
            }
        }
        val snackbars = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { messages.collect { snackbars.showSnackbar(it) } }
        if (state.bulk.pending.isEmpty()) SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(start = if (fluent || LocalHeaderAbove.current) 0.dp else SIDEBAR_WIDTH).widthIn(max = 480.dp))
    }
} }

@Composable
private fun TabPage(state: AppState, tab: Tab, ownField: Boolean) = when (tab) {
    Tab.ANIME, Tab.MANGA -> {
        val kind = checkNotNull(tab.kind)
        Loaded(state.rows[kind], { state.loadRows(kind) }, waiting = { WaitingRows() }) { BrowsePage(kind, it, state) }
    }
    Tab.CALENDAR -> CalendarPage(state)
    Tab.HOME -> HomePage(state)
    Tab.ANIME_LIST, Tab.MANGA_LIST -> ListPage(checkNotNull(tab.list), state)
    Tab.FEED -> FeedPage(state)
    Tab.ALERTS -> AlertsPage(state)
    Tab.SEARCH -> SearchPage(state, ownField)
}

@Composable
private fun BrowsePage(kind: Kind, rows: Map<String, List<Media>>, state: AppState) {
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().tells(rememberHold(list)) { it.y }, list, contentPadding = PaddingValues(bottom = 24.dp)) {
        val trending = rows["trending"].orEmpty().filter { it.banner != null }.take(8)
        if (trending.isNotEmpty()) item("trending") { Trending(trending, list, state) }
        val sections = kind.rails.map { it.title to it.key } + (kind.popular to "popular")
        sections.forEachIndexed { index, (title, key) ->
            item(key) { CoverRow(text(title), rows[key].orEmpty(), "$kind $key", state::open) }
            if (index == 0) item("genres") { GenreRow(state, kind) }
        }
    }
}

@Composable
fun PageHeading(text: String) =
    Text(text, Modifier.padding(start = pageStart, end = pageEnd, top = PAGE_TOP), style = MaterialTheme.typography.headlineMedium)

@Composable
fun KindChips(chosen: Kind, choose: (Kind) -> Unit) =
    Choice(Kind.entries.map { text(it.label) }, chosen.ordinal, { choose(Kind.entries[it]) }, Modifier.padding(start = pageStart, top = 12.dp, bottom = 12.dp))

/** Material's own loading sign, which changes from shape to shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Working(size: Dp = 64.dp) = LoadingIndicator(Modifier.size(size))

/** Fades from waiting to the answer. */
@Composable
fun <T> Loaded(
    load: Load<T>?, retry: () -> Unit, modifier: Modifier = Modifier,
    waiting: @Composable () -> Unit = { Middle { Working() } },
    content: @Composable (T) -> Unit,
) = Fading(load ?: Load.Loading, { it::class }, modifier) {
    when (it) {
        is Load.Done -> content(it.value)
        is Load.Failed -> Middle {
            Text(it.message, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(retry) { Text(text(R.string.retry)) }
        }
        Load.Loading -> waiting()
    }
}

/** In the middle of what is left beside the sidebar. */
@Composable
fun Middle(content: @Composable () -> Unit) = Box(besidePanel.fillMaxSize().padding(start = (pageStart - FLUENT_PAGE_START).coerceAtLeast(0.dp)), Alignment.Center) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}
