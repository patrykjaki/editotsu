package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.messages
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Room for the floating sidebar. Pictures go under it; what is read or pressed starts after it. */
val DESKTOP_START = SIDEBAR_WIDTH + 32.dp

/** Where a page starts depends on what is beside it: the sidebar, another column, or nothing as on a phone. */
val LocalPageStart = compositionLocalOf { DESKTOP_START }
val pageStart: Dp @Composable get() = LocalPageStart.current

val PAGE_END = 24.dp

/** Where a page without a picture on top starts: below the back button. */
val PAGE_TOP = 60.dp

private data class Shown(val tab: Tab, val opened: Opened?, val depth: Int) {
    val key = when (opened) {
        null -> tab.name
        is Opened.Title -> "$depth title ${opened.media.id}"
        is Opened.Genre -> "$depth genre ${opened.name}"
        is Opened.Person -> "$depth character ${opened.character.id}"
        is Opened.Staff -> "$depth staff ${opened.author.id}"
        is Opened.House -> "$depth studio ${opened.studio.id}"
        is Opened.Post -> "$depth post ${opened.id}"
        is Opened.Profile -> "$depth profile ${opened.id}"
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(state: AppState, systemSidebar: Boolean) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    val behindGlass = rememberHazeState()
    val calm = LocalCalm.current
    val pictures = rememberHazeState()
    Box(if (systemSidebar) Modifier else Modifier.hazeSource(behindGlass)) {
        Glow(state.artwork, Modifier.hazeSource(pictures))
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            // Keeps where a page was scrolled to while another is open over it.
            val pages = rememberSaveableStateHolder()
            AnimatedContent(
                Shown(state.tab, state.opened.lastOrNull(), state.opened.size),
                // Goes along with the fingers, a little slower and only so far.
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = state.swiped * size.width * 0.3f
                    alpha = 1f - state.swiped * 0.5f
                },
                transitionSpec = {
                    val sameTab = initialState.tab == targetState.tab
                    pageChange(if (sameTab) targetState.depth.compareTo(initialState.depth) else 0, calm)
                },
                contentKey = { it.key },
            ) { shown ->
                CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalPage provides this, LocalPictures provides pictures) {
                    pages.SaveableStateProvider(shown.key) {
                        when (val opened = shown.opened) {
                            is Opened.Title -> TitlePage(state, opened)
                            is Opened.Genre -> GenrePage(state, opened)
                            is Opened.Person -> CharacterPage(state, opened.character)
                            is Opened.Staff -> StaffPage(state, opened.author)
                            is Opened.House -> StudioPage(state, opened)
                            is Opened.Post -> PostPage(state, opened)
                            is Opened.Profile -> ProfilePage(state, opened)
                            null -> TabPage(state, shown.tab, ownField = !systemSidebar)
                        }
                    }
                }
            }
        }
    }
    Box {
        if (!systemSidebar) {
            Sidebar(state, behindGlass)
            if (state.opened.isNotEmpty()) BackButton(state, behindGlass)
        }
        val snackbars = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { messages.collect { snackbars.showSnackbar(it) } }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(start = SIDEBAR_WIDTH).widthIn(max = 480.dp))
    }
}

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
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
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
private fun SearchPage(state: AppState, ownField: Boolean) = Column(Modifier.fillMaxSize()) {
    if (ownField) SearchField(state) else PageHeading(text(R.string.search))
    KindChips(state.searchKind) { state.search(kind = it) }
    state.found?.let { MediaGrid(it, "search", state::open) }
}

@Composable
fun PageHeading(text: String) =
    Text(text, Modifier.padding(start = pageStart, end = PAGE_END, top = PAGE_TOP), style = MaterialTheme.typography.headlineMedium)

@Composable
fun KindChips(chosen: Kind, choose: (Kind) -> Unit) =
    Choice(Kind.entries.map { text(it.label) }, chosen.ordinal, { choose(Kind.entries[it]) }, Modifier.padding(start = pageStart, top = 12.dp, bottom = 12.dp))

@Composable
private fun SearchField(state: AppState) {
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    OutlinedTextField(
        value = state.query,
        onValueChange = { state.search(text = it) },
        modifier = Modifier.padding(start = pageStart, end = PAGE_END, top = 24.dp).widthIn(max = 640.dp).fillMaxWidth().focusRequester(field),
        placeholder = { Text(text(R.string.search)) },
        leadingIcon = { Icon(Icons.Search, contentDescription = null) },
        singleLine = true,
        shape = CircleShape,
    )
}

/** Material's own loading sign, which changes from shape to shape. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Working() = LoadingIndicator(Modifier.size(64.dp))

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
fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().padding(start = SIDEBAR_WIDTH), Alignment.Center) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}
