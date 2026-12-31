package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import ani.dantotsu.shared.BrowseRows
import ani.dantotsu.shared.MediaCard
import ani.dantotsu.shared.MediaKind
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/** Room for the floating sidebar. Pictures go under it; what is read or pressed starts after it. */
val PAGE_START = SIDEBAR_WIDTH + 32.dp
val PAGE_END = 24.dp

@Composable
fun App(state: AppState, systemSidebar: Boolean) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
    val behindGlass = rememberHazeState()
    Box {
        Box(if (systemSidebar) Modifier.fillMaxSize() else Modifier.fillMaxSize().hazeSource(behindGlass)) {
            // Keeps where a page was scrolled to while a title is open over it.
            val pages = rememberSaveableStateHolder()
            val title = state.opened.lastOrNull()
            if (title != null) key(title.id) { TitlePage(state, title) }
            else pages.SaveableStateProvider(state.tab.name) {
                when (val kind = state.tab.kind) {
                    null -> SearchPage(state, ownField = !systemSidebar)
                    else -> Loaded(state.rows[kind], retry = { state.loadRows(kind) }) { BrowsePage(it, state::open) }
                }
            }
        }
        if (!systemSidebar) {
            Sidebar(state, behindGlass)
            if (state.opened.isNotEmpty()) BackButton(state, behindGlass)
        }
    }
}

@Composable
private fun BrowsePage(rows: BrowseRows, open: (MediaCard) -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        rows.trending.media.firstOrNull { it.bannerImage != null }?.let { item { Hero(it, open) } }
        item { CoverRow("Trending now", rows.trending.media, open) }
        item { CoverRow("Popular and still running", rows.popular.media, open) }
        item { CoverRow("Top rated", rows.top.media, open) }
    }

@Composable
private fun SearchPage(state: AppState, ownField: Boolean) = Column(
    Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END),
    horizontalAlignment = if (ownField) Alignment.CenterHorizontally else Alignment.Start,
) {
    if (ownField) SearchField(state)
    else Text("Search", Modifier.padding(top = 60.dp), style = MaterialTheme.typography.headlineMedium)
    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MediaKind.entries.forEach { kind ->
            FilterChip(
                selected = state.searchKind == kind,
                onClick = { state.search(kind = kind) },
                label = { Text(if (kind == MediaKind.ANIME) "Anime" else "Manga") },
            )
        }
    }
    state.found?.let { found ->
        Loaded(found, retry = { state.search(atOnce = true) }) { cards ->
            if (cards.isEmpty()) Middle { Text("Nothing found", style = MaterialTheme.typography.titleMedium) }
            else LazyVerticalGrid(
                GridCells.Adaptive(COVER_WIDTH),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { items(cards, key = { it.id }) { CoverCard(it, state::open) } }
        }
    }
}

@Composable
private fun SearchField(state: AppState) {
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    OutlinedTextField(
        value = state.query,
        onValueChange = { state.search(text = it) },
        modifier = Modifier.padding(top = 24.dp).widthIn(max = 640.dp).fillMaxWidth().focusRequester(field),
        placeholder = { Text("Search ${if (state.searchKind == MediaKind.ANIME) "anime" else "manga"}") },
        leadingIcon = { Icon(Icons.Search, contentDescription = null) },
        singleLine = true,
        shape = CircleShape,
    )
}

@Composable
fun <T> Loaded(load: Load<T>?, retry: () -> Unit, content: @Composable (T) -> Unit) = when (load) {
    is Load.Done -> content(load.value)
    is Load.Failed -> Middle {
        Text(load.message, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(retry) { Text("Try again") }
    }
    else -> Middle { CircularProgressIndicator() }
}

@Composable
private fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().fillMaxHeight(), Alignment.Center) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}
