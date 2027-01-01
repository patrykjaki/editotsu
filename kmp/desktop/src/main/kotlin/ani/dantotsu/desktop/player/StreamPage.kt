package ani.dantotsu.desktop.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.text
import ani.dantotsu.media.anime.StreamList
import ani.dantotsu.media.anime.selector.BestReason
import ani.dantotsu.media.anime.selector.PickerEntry
import ani.dantotsu.media.anime.selector.RowRef
import ani.dantotsu.media.anime.selector.StreamCardQualities

/** What an episode can be played from. They come in one by one; a press on a card plays the quality that is filled. */
@Composable
internal fun StreamPage(watching: Watching, phase: Phase.Choosing) = Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), Alignment.TopCenter) {
    val found = phase.list
    val number = watching.episode?.number.orEmpty()
    if (found == null || found.list.entries.isEmpty()) {
        if (phase.more) Box(Modifier.fillMaxSize(), Alignment.Center) { Working(72.dp) }
        else Centered {
            Text(text(R.string.picker_empty_title, number), color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(text(R.string.picker_empty_message, watching.source), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
            Capsule(text(R.string.picker_retry), true, Color.White, Color.Black) { watching.open(watching.key, choose = true) }
        }
        return@Box
    }
    LazyColumn(Modifier.fillMaxSize().padding(top = 64.dp), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item("title") {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(text(R.string.select_source), color = Color.White, style = MaterialTheme.typography.titleLarge)
                if (phase.more) Working(28.dp)
            }
        }
        if (!phase.more && found.list.rememberedFamilyMissing) item("missing") { Text(text(R.string.picker_family_missing), Modifier.widthIn(max = 720.dp).fillMaxWidth(), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium) }
        itemsIndexed(found.list.entries) { index, entry -> Card(entry, found, index == found.list.bestIndex) { at -> found.stream(at)?.let(watching::choose) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Card(entry: PickerEntry, found: StreamList, best: Boolean, play: (RowRef) -> Unit) {
    val main = found.list.defaultQuality(entry) ?: entry.refs.first()
    Column(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = if (best) 0.18f else 0.09f)).clickable(role = Role.Button) { play(main) }.padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        if (best) found.list.best?.let {
            Text(text(when (it.reason) { BestReason.REMEMBERED -> R.string.picker_best_remembered; BestReason.SAME_GROUP -> R.string.picker_best_same_group; BestReason.EXTENSION_PREFERRED -> R.string.picker_best_preferred }), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
        when (entry) {
            is PickerEntry.StreamGroup -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.name, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    entry.audioTag?.let { Tag(it) }
                }
                val chosen = StreamCardQualities.main(entry, main)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    chosen?.let { Quality(it.label, true) { play(it.ref) } }
                    StreamCardQualities.others(entry, chosen).forEach { (one, label) -> Quality(label, false) { play(one.ref) } }
                }
            }
            is PickerEntry.Release -> {
                val view = found.view(entry.row.ref)
                Text(view?.header ?: entry.row.header, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                (view?.cleanSubtitle ?: view?.subtitle)?.let { Text(it, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { view?.pills.orEmpty().forEach { Tag(it.text) } }
                view?.meta?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  ") { one -> one.text }, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium) }
                if (entry.qualities.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.qualities.forEach { row -> Quality(row.resolution?.let { "${it}p" } ?: "?", row.ref == main) { play(row.ref) } }
                }
            }
        }
    }
}

@Composable
private fun Tag(words: String) = Text(words, Modifier.clip(CAPSULE).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)

@Composable
private fun Quality(words: String, main: Boolean, play: () -> Unit) =
    Capsule(words, true, if (main) Color.White else Color.White.copy(alpha = 0.14f), if (main) Color.Black else Color.White, onClick = play)
