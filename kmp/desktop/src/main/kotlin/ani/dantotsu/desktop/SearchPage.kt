package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import ani.dantotsu.R

/** What is searched for, in the order of the Android app. */
enum class SearchIn(val label: Int, val kind: Kind? = null) {
    ALL(R.string.all),
    ANIME(R.string.anime, Kind.ANIME),
    MANGA(R.string.manga, Kind.MANGA),
    CHARACTERS(R.string.characters),
    STAFF(R.string.staff),
    STUDIOS(R.string.studios),
    USERS(R.string.users),
}

val Kind.search get() = if (this == Kind.MANGA) SearchIn.MANGA else SearchIn.ANIME

@Composable
fun SearchPage(state: AppState, ownField: Boolean) {
    val kind = state.searchIn.kind
    val filters = kind?.let { searchFilters(state, it) }
    WithPanel(state, PanelOf.SEARCH.takeIf { kind != null }, { filters?.let { FilterPanel(it, knownGroups(state)) } }) {
        Column(Modifier.fillMaxSize()) {
            if (ownField && LocalFluent.current) {
                FluentSearch(state, Modifier.padding(start = pageStart, top = PAGE_TOP).width(400.dp))
                LaunchedEffect(Unit) { focusFluentSearch() }
            } else if (ownField) SearchField(state) else PageHeading(state.query.ifBlank { text(R.string.search) })
            Column(Modifier.padding(start = pageStart - 14.dp, end = pageEnd, top = 12.dp, bottom = 12.dp)) {
                Pills(SearchIn.entries.map { text(it.label) to null }, state.searchIn.ordinal) { state.search(where = SearchIn.entries[it]) }
                filters?.let { Chosen(it, Modifier.padding(start = 14.dp)) }
            }
            when (state.searchIn) {
                SearchIn.ALL -> if (state.query.isNotBlank()) Loaded(state.everything, { state.search(again = true) }) { Everything(state) }
                SearchIn.ANIME, SearchIn.MANGA -> state.found?.let { MediaGrid(it, "search", state::open) }
                else -> state.foundFaces?.let { FaceGrid(it) }
            }
        }
    }
}

@Composable
private fun Everything(state: AppState) {
    val all = (state.everything as? Load.Done)?.value ?: return
    if (all.isEmpty()) return Middle { Text(text(R.string.search_empty_title), style = MaterialTheme.typography.titleMedium) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item("anime") { CoverRow(text(R.string.anime), all.anime, "search all anime", state::open) }
        item("manga") { CoverRow(text(R.string.manga), all.manga, "search all manga", state::open) }
        item("characters") { FaceRow(text(R.string.characters), all.characters.map { it.face(state) }) }
        item("staff") { FaceRow(text(R.string.staff), all.staff.map { it.face(state) }) }
        item("studios") { FaceRow(text(R.string.studios), all.studios.map { it.face(state) }) }
        item("users") { FaceRow(text(R.string.users), all.users.map { it.face(state) }) }
    }
}

@Composable
private fun SearchField(state: AppState) {
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    OutlinedTextField(
        value = state.query,
        onValueChange = { state.search(text = it) },
        modifier = Modifier.padding(start = pageStart, end = pageEnd, top = 24.dp).widthIn(max = 640.dp).fillMaxWidth().focusRequester(field),
        placeholder = { Text(text(R.string.search)) },
        leadingIcon = { Icon(Icons.Search, contentDescription = null) },
        singleLine = true,
        shape = CircleShape,
    )
}
