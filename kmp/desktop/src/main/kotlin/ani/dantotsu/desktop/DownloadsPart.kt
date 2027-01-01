package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Medium.label get() = text(when (this) {
    Medium.Anime -> R.string.anime
    Medium.Manga -> R.string.manga
    Medium.Novel -> R.string.extensions_type_novel
})

@Composable
internal fun DownloadsPart(state: AppState, place: Modifier, heading: @Composable () -> Unit) {
    val manager = state.downloads
    val library by manager.library.collectAsState()
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf<Medium?>(null) }
    var removing by remember { mutableStateOf<Saved?>(null) }
    val colors = MaterialTheme.colorScheme
    val kinds = listOf(null) + Medium.entries
    val groups = remember(library.saved, filter) {
        library.saved.filter { filter == null || it.info.kind == filter }.groupBy { Triple(it.info.kind, it.info.mediaId, it.info.source) }
            .values.map { group -> group.sortedBy { it.info.order } }
    }
    LazyColumn(place, contentPadding = PaddingValues(top = PAGE_TOP, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { heading() }
        item {
            val free by produceState(0L, library.saved) { value = withContext(Dispatchers.IO) { manager.available() } }
            val used = library.saved.sumOf { it.bytes }
            Column(Modifier.fillMaxWidth().clip(cardShape(16.dp)).background(colors.secondaryContainer).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Folder, null, Modifier.size(20.dp), tint = colors.onSecondaryContainer)
                    Text(if (used == 0L) "0 B" else formatStorageSize(used), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.onSecondaryContainer)
                    if (free > 0) Text(text(R.string.downloads_free_space, formatStorageSize(free)), style = MaterialTheme.typography.labelLarge, color = colors.onSecondaryContainer)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(controlShape).background(colors.surface)) {
                    if (used > 0 && free > 0) Box(Modifier.fillMaxWidth((used.toFloat() / (used + free)).coerceAtLeast(0.01f)).fillMaxHeight().background(colors.primary))
                }
            }
        }
        library.problem?.let { item { Text(it, color = colors.error) } }
        if (library.queue.isNotEmpty()) item { Text(text(R.string.download_queue_header), style = MaterialTheme.typography.titleLarge) }
        items(library.queue) { pending ->
            Group {
                Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    ChapterWords(pending.info.title, listOf(pending.info.label, pending.status), if (pending.failed) colors.error else colors.onSurface, Modifier.weight(1f))
                    if (pending.failed) Capsule(text(R.string.retry), true) { manager.cancel(pending.info, retry = true) }
                    Round(Icons.Close, text(R.string.cancel)) { manager.cancel(pending.info) }
                }
            }
        }
        item {
            Pills(kinds.map { kind -> (kind?.label ?: text(R.string.all)) to library.saved.count { kind == null || it.info.kind == kind } }, kinds.indexOf(filter)) { filter = kinds[it] }
        }
        if (groups.isEmpty()) item {
            Group {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text(R.string.downloads_no_titles), style = MaterialTheme.typography.titleMedium)
                    Text("Right-click a manga or novel chapter and choose Download. For direct video files, use Download in the player. Only embedded audio and subtitles are saved.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        groups.forEach { group ->
            val info = group.first().info
            item {
                ChapterWords(info.title, listOfNotNull(info.kind.label, info.source.takeIf(String::isNotBlank), if (group.size > 1) formatStorageSize(group.sumOf { it.bytes }) else null), colors.onSurface, Modifier.padding(top = 8.dp))
            }
            items(group, key = { it.folder.name }) { copy ->
                Group {
                    Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(copy.info.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(formatStorageSize(copy.bytes), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (removing == copy) {
                            Capsule(text(R.string.delete), true, colors.errorContainer, colors.onErrorContainer) { removing = null; manager.delete(copy) }
                            Round(Icons.Close, text(R.string.cancel)) { removing = null }
                        } else {
                            Round(if (info.kind == Medium.Anime) Icons.Play else Icons.Manga, text(if (info.kind == Medium.Anime) R.string.theme_play else R.string.read)) {
                                scope.launch {
                                    if (withContext(Dispatchers.IO) { copy.intact() }) state.openCopy(copy, group)
                                    else snackString("Incomplete copy. Delete and download again.")
                                }
                            }
                            Round(Icons.Delete, text(R.string.delete)) { removing = copy }
                        }
                    }
                }
            }
        }
    }
}
