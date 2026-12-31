package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.shared.plainText

@Composable
fun TitlePage(state: AppState, opened: Opened.Title) {
    val media = opened.media
    val list = rememberLazyListState()
    LaunchedEffect(media) { state.artwork = media.banner ?: media.cover }
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Banner(media.banner ?: media.cover, 360.dp, list) {
                Row(
                    Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Cover(media, opened.cover, Modifier.width(168.dp))
                    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        media.status?.let {
                            Text(words(it), Modifier.arrives(3), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        Text(media.userPreferredName, Modifier.arrives(4), style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            // A fixed height keeps the wheel from jumping while the rest is on its way.
            val load = state.details[media.id]
            Box(if (load is Load.Done) Modifier else Modifier.height(240.dp)) {
                Loaded(load, retry = { state.loadDetails(media) }) { Details(it, state) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(media: Media, state: AppState) = Column {
    Column(Modifier.padding(start = PAGE_START, end = PAGE_END, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        fun count(number: Int, one: String) = if (number == 1) "1 $one" else "$number ${one}s"
        val facts = listOfNotNull(
            media.meanScore?.let { Icons.Star to "${it / 10}.${it % 10}" },
            media.format?.let { (if (media.manga != null) Icons.Manga else Icons.Anime) to words(it) },
            media.anime?.totalEpisodes?.let { Icons.Episodes to count(it, "episode") },
            media.manga?.totalChapters?.let { Icons.Episodes to count(it, "chapter") },
            media.anime?.episodeDuration?.let { Icons.Time to "$it min" },
            media.anime?.mainStudio?.name?.let { Icons.Person to it },
            (media.anime?.seasonYear ?: media.startDate?.year)?.let { Icons.Calendar to "$it" },
        )
        FlowRow(Modifier.arrives(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { (icon, words) -> IconText(icon, words, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        FlowRow(Modifier.arrives(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            media.genres.forEach { genre -> SuggestionChip({ state.openGenre(genre, if (media.manga != null) Kind.MANGA else Kind.ANIME) }, { Text(genre) }) }
        }
        media.description?.let(::plainText)?.takeIf { it.isNotEmpty() && it != "null" }?.let {
            SelectionContainer { Text(it, Modifier.arrives(4).widthIn(max = 760.dp), style = MaterialTheme.typography.bodyLarge) }
        }
        media.shareLink?.let { address ->
            val browser = LocalUriHandler.current
            GlassButton({ browser.openUri(address) }, Modifier.arrives(6)) {
                Icon(Icons.Browser, contentDescription = null, Modifier.size(18.dp))
                Text(text(R.string.view_on_anilist))
            }
        }
    }
    val place = "title ${media.id}"
    CoverRow(text(R.string.relations), media.relations.orEmpty(), "$place relations", state::open) { other ->
        other.relation?.let { Note(if (other.manga != null) Icons.Manga else Icons.Anime, words(it)) }
    }
    CoverRow(text(R.string.recommended), media.recommendations.orEmpty(), "$place recommended", state::open)
}
