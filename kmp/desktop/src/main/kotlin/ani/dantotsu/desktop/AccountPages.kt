package ani.dantotsu.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import coil3.compose.AsyncImage

@Composable
fun HomePage(state: AppState) {
    val account = state.account ?: return SignInPage(Tab.HOME, state)
    Loaded(state.home, state::loadHome, waiting = { WaitingRows() }) { rows ->
        val list = rememberLazyListState()
        // Somebody without a banner of their own gets one from what they watch.
        val banner = account.banner ?: rows.firstNotNullOfOrNull { row -> row.media.firstNotNullOfOrNull { it.banner } }
        LaunchedEffect(banner) { state.artwork = banner }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item("account") { Banner(banner, 280.dp, list) { AccountHeader(account) } }
            if (rows.isEmpty()) item("empty") { Text(text(R.string.nothing_here), Modifier.padding(start = PAGE_START), style = MaterialTheme.typography.titleMedium) }
            items(rows, key = { it.key }) { row -> CoverRow(row.heading, row.media, "home ${row.key}", state::open, ::progress) }
        }
    }
}

@Composable
private fun AccountHeader(account: Account) = Row(
    Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END, bottom = 16.dp),
    Arrangement.spacedBy(20.dp), Alignment.Bottom,
) {
    AsyncImage(
        picture(account.picture, 192, 192), contentDescription = null,
        Modifier.arrives().size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop,
    )
    Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(account.name, Modifier.arrives(1), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.arrives(3), Arrangement.spacedBy(20.dp)) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            account.episodes?.let { IconText(Icons.Anime, "%,d %s".format(it, text(R.string.episodes_watched).lowercase()), color = quiet) }
            account.chapters?.let { IconText(Icons.Manga, "%,d %s".format(it, text(R.string.chapters_read).lowercase()), color = quiet) }
        }
    }
}

@Composable
fun ListPage(kind: Kind, state: AppState) {
    val tab = if (kind == Kind.ANIME) Tab.ANIME_LIST else Tab.MANGA_LIST
    if (state.account == null) return SignInPage(tab, state)
    Column(Modifier.fillMaxSize()) {
        PageHeading(text(tab.label))
        Loaded(state.lists[kind], { state.loadList(kind) }, Modifier.weight(1f)) { lists ->
            if (lists.isEmpty()) return@Loaded Middle { Text(text(R.string.nothing_here), style = MaterialTheme.typography.titleMedium) }
            var chosen by rememberSaveable { mutableStateOf(lists.keys.first()) }
            val name = chosen.takeIf { it in lists } ?: lists.keys.first()
            val media = lists.getValue(name)
            LaunchedEffect(name) { state.artwork = media.first().run { banner ?: cover } }
            Column(Modifier.fillMaxSize()) {
                ListNames(lists, name) { chosen = it }
                Fading(name, { it }, Modifier.weight(1f)) { shown ->
                    CoverGrid {
                        itemsIndexed(lists[shown].orEmpty().distinctBy { it.id }, key = { _, it -> it.id }) { index, it ->
                            CoverCard(it, "list $kind $shown", state::open, Modifier.arrives(if (index < 20) index else 0), progress(it))
                        }
                    }
                }
            }
        }
    }
}

/** There can be many, one's own lists too, so they go on in a second line instead of getting narrower. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListNames(lists: Map<String, List<Media>>, chosen: String, choose: (String) -> Unit) = FlowRow(
    Modifier.padding(start = PAGE_START - 14.dp, end = PAGE_END, top = 12.dp, bottom = 12.dp).selectableGroup(),
    Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp),
) {
    val colors = MaterialTheme.colorScheme
    lists.forEach { (name, media) ->
        val back by animateColorAsState(colors.primary.copy(alpha = if (name == chosen) 0.24f else 0f), fading())
        Row(
            Modifier.clip(CircleShape).background(back).selectable(name == chosen, role = Role.Tab) { choose(name) }.height(32.dp).padding(horizontal = 14.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge)
            Text("${media.size}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** How far one is: "5 / 12". Null for titles that weren't started. */
private fun progress(media: Media): Note? {
    val done = media.userProgress?.takeIf { it > 0 } ?: return null
    val all = media.anime?.totalEpisodes ?: media.manga?.totalChapters
    return Note(if (media.manga != null) Icons.Manga else Icons.Anime, "$done / ${all ?: "?"}")
}

@Composable
private fun SignInPage(tab: Tab, state: AppState) = Middle {
    Icon(tab.icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text(text(tab.label), Modifier.padding(top = 12.dp, bottom = 20.dp), style = MaterialTheme.typography.headlineSmall)
    GlassButton(state::signIn, main = true) {
        Icon(Icons.Person, contentDescription = null, Modifier.size(18.dp))
        Text(text(R.string.login_with_anilist))
    }
}
