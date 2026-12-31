package ani.dantotsu.desktop

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.shared.MediaCard
import ani.dantotsu.shared.MediaDetails
import ani.dantotsu.shared.plainText

@Composable
fun TitlePage(state: AppState, card: MediaCard) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
    item {
        Banner(card, 360.dp) {
            Row(
                Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Cover(card, Modifier.width(168.dp))
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    card.status?.let {
                        Text(words(it), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(card.name, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    item {
        // A fixed height keeps the wheel from jumping while the rest is on its way.
        val load = state.details[card.id]
        Box(if (load is Load.Done) Modifier else Modifier.height(240.dp)) {
            Loaded(load, retry = { state.loadDetails(card.id) }) { Details(card, it, state::open) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(card: MediaCard, details: MediaDetails, open: (MediaCard) -> Unit) = Column {
    Column(Modifier.padding(start = PAGE_START, end = PAGE_END, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val facts = listOfNotNull(
            card.meanScore?.let { "Mean score ${it / 10}.${it % 10}" },
            card.format?.let(::words),
            card.episodes?.let { if (it == 1) "1 episode" else "$it episodes" },
            card.chapters?.let { if (it == 1) "1 chapter" else "$it chapters" },
            details.duration?.let { "$it min" },
            details.seasonYear?.toString(),
        )
        Text(facts.joinToString("  •  "), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            card.genres.forEach { Pill(it) }
        }
        details.description?.let(::plainText)?.takeIf { it.isNotEmpty() }?.let {
            SelectionContainer { Text(it, Modifier.widthIn(max = 760.dp), style = MaterialTheme.typography.bodyLarge) }
        }
        details.siteUrl?.let { url ->
            val browser = LocalUriHandler.current
            OutlinedButton({ browser.openUri(url) }) { Text("Open on AniList") }
        }
    }
    CoverRow("Related", details.related, open)
    CoverRow("Recommended", details.recommended, open)
}

/** Only says something; what can be pressed is a button. */
@Composable
private fun Pill(text: String) = Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
) { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge) }

/** NOT_YET_RELEASED: "Not yet released"; TV, OVA and ONA stay. */
private fun words(name: String): String =
    if (name.length <= 3) name else name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase).replace("Tv ", "TV ")
