package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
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
import ani.dantotsu.animethemes.ThemeQueue
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val Medium.label get() = text(when (this) {
    Medium.Song -> R.string.nav_themes
    Medium.Anime -> R.string.anime
    Medium.Manga -> R.string.manga
    Medium.Novel -> R.string.extensions_type_novel
})

@Composable
internal fun DownloadsPart(state: AppState, place: Modifier, heading: @Composable () -> Unit) {
    val manager = state.downloads
    val library by manager.library.collectAsState()
    val scope = rememberCoroutineScope()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val player = state.songPlayer
    var filter by remember { mutableStateOf<Medium?>(null) }
    var removing by remember { mutableStateOf<Saved?>(null) }
    val colors = MaterialTheme.colorScheme
    val kinds = listOf(null) + Medium.entries
    var deleting by remember { mutableStateOf<List<Saved>?>(null) }
    var query by remember { mutableStateOf("") }
    var grid by remember { mutableStateOf(PrefManager.getVal<Int>(PrefName.OfflineView) == 1) }
    var selected by remember { mutableStateOf<Pair<Medium, Int>?>(null) }
    val titles = remember(library.saved) { library.saved.groupBy { it.info.kind to it.info.mediaId } }
    val groups = remember(titles, filter, query) {
        titles.filter { (key, copies) ->
            (filter == null || key.first == filter) && copies.first().info.title.contains(query.trim(), ignoreCase = true)
        }.values.toList()
    }
    val free by produceState(0L, library.saved) { value = withContext(Dispatchers.IO) { manager.available() } }
    val used = library.saved.sumOf { it.totalBytes }
    deleting?.let { copies ->
        Sheet(rememberSheet { deleting = null }, {}) {
            Text(copies.first().info.title, style = MaterialTheme.typography.titleLarge)
            Text(text(R.string.offline_delete_message))
            SheetButtons(R.string.delete, true, { deleting = null }) {
                deleting = null
                copies.forEach(manager::delete)
            }
        }
    }
    BoxWithConstraints(place) {
        val columns = if (grid) ((maxWidth + 12.dp) / 136.dp).toInt().coerceIn(1, 8) else if (maxWidth >= 820.dp) 2 else 1
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = PAGE_TOP, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { heading() }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (used == 0L) "0 B" else formatStorageSize(used), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        if (free > 0) Text(text(R.string.downloads_free_space, formatStorageSize(free)), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    SmallField(query, text(R.string.offline_search_anime), Modifier.weight(1f)) { query = it; selected = null }
                    Round(Icons.MangaList, text(R.string.list_view), !grid) { grid = false; PrefManager.setVal(PrefName.OfflineView, 0) }
                    Round(Icons.Tiles, text(R.string.grid_view), grid) { grid = true; PrefManager.setVal(PrefName.OfflineView, 1) }
                }
            }
            if (player.playing != null && !player.audioOnly && !player.expanded) item("playing") { SongControls(player) }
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
                Pills(kinds.map { kind -> (kind?.label ?: text(R.string.all)) to titles.keys.count { kind == null || it.first == kind } }, kinds.indexOf(filter)) { filter = kinds[it]; selected = null }
            }
            if (groups.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                    Icon(Icons.Download, null, Modifier.size(56.dp).background(colors.secondaryContainer, CircleShape).padding(14.dp), tint = colors.onSecondaryContainer)
                    Text(text(if (query.isBlank()) R.string.downloads_no_titles else R.string.offline_empty_search_title), style = MaterialTheme.typography.titleMedium)
                    if (query.isBlank()) Text("Right-click a chapter or use Download in the player. Direct video files include embedded tracks only.",
                        Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            groups.chunked(columns).forEach { row ->
                item {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        row.forEach { copies ->
                            val info = copies.first().info
                            val key = info.kind to info.mediaId
                            Box(Modifier.weight(1f)) {
                                val canOpenSongTitle = info.kind == Medium.Song && info.mediaId > 0 && (!state.offlineMode || state.details[info.mediaId] is Load.Done)
                                ActionMenu({
                                    listOfNotNull(
                                        if (canOpenSongTitle) Triple(text(R.string.themes_open_show), "arrow.up.forward.square") {
                                            state.openTitle(info.mediaId, "download-song-${info.mediaId}")
                                        } else null,
                                        Triple(text(R.string.downloads_delete_title), "trash") { deleting = copies },
                                    )
                                }) {
                                    DownloadTitle(copies, grid, selected == key) { selected = if (selected == key) null else key }
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                val chosen = row.find { (it.first().info.kind to it.first().info.mediaId) == selected } ?: return@forEach
                chosen.groupBy { it.info.source }.forEach { (source, entries) ->
                    val group = entries.sortedBy { it.info.order }
                    val info = group.first().info
                    val label = if (info.kind != Medium.Song) source else text(if (source == "AUDIO") R.string.theme_status_audio else R.string.video)
                    if (label.isNotBlank()) item { Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge) }
                    items(group, key = { it.folder.name }) { copy ->
                        val localSong = remember(copy) { if (info.kind == Medium.Song) copy.localSong() else null }
                        val canOpenShow = info.kind == Medium.Song && info.mediaId > 0 && (!state.offlineMode || state.details[info.mediaId] is Load.Done)
                        Group {
                            Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(copy.info.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val detail = if (localSong != null) listOfNotNull(
                                        localSong.artist.takeIf { it.isNotBlank() },
                                        ThemeQueue.episodesLabel(localSong.episodes),
                                        formatStorageSize(copy.bytes),
                                    ).joinToString(" · ") else formatStorageSize(copy.bytes)
                                    Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (removing == copy) {
                                    Capsule(text(R.string.delete), true, colors.errorContainer, colors.onErrorContainer) { removing = null; manager.delete(copy) }
                                    Round(Icons.Close, text(R.string.cancel)) { removing = null }
                                } else {
                                    if (canOpenShow) {
                                        Round(Icons.Browser, text(R.string.themes_open_show)) {
                                            state.openTitle(info.mediaId, "download-song-${info.mediaId}")
                                        }
                                    }
                                    val playable = info.kind == Medium.Anime || info.kind == Medium.Song
                                    Round(if (playable) Icons.Play else Icons.Manga, text(if (playable) R.string.theme_play else R.string.read)) {
                                        scope.launch {
                                            if (!withContext(Dispatchers.IO) { copy.intact() }) snackString("Incomplete copy. Delete and download again.")
                                            else if (info.kind == Medium.Song) {
                                                player.audioOnly = source == "AUDIO"
                                                player.start(group.map(Saved::localSong), group.indexOf(copy), title = info.title)
                                            } else {
                                                player.stop()
                                                state.openCopy(copy, group)
                                            }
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
    }
}

@Composable
private fun DownloadTitle(copies: List<Saved>, grid: Boolean, selected: Boolean, open: () -> Unit) {
    val copy = copies.first()
    val info = copy.info
    val art = copy.art
    val cover = copies.firstNotNullOfOrNull { it.cover }
    val banner = copies.firstNotNullOfOrNull { it.banner } ?: cover
    val colors = MaterialTheme.colorScheme
    val icon = when (info.kind) {
        Medium.Anime -> Icons.Anime
        Medium.Song -> Icons.Sound
        Medium.Manga -> Icons.Manga
        Medium.Novel -> Icons.TwoPages
    }
    val amount = when (info.kind) {
        Medium.Song -> count(R.plurals.downloads_summary_song_count, copies.distinctBy { it.info.key.substringBeforeLast(':') }.size)
        Medium.Anime -> count(R.plurals.downloads_episode_count, copies.size)
        else -> count(R.plurals.downloads_chapter_count, copies.size)
    }
    val back = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh
    val front = if (selected) colors.onSecondaryContainer else colors.onSurface

    @Composable fun poster(modifier: Modifier) {
        Box(modifier.clip(COVER_SHAPE).background(colors.surfaceContainerHighest)) {
            if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(icon, null, Modifier.align(Alignment.Center).size(28.dp), tint = colors.onSurfaceVariant)
            if (art != null) {
                CoverScore(art.score, art.mean, Modifier.align(Alignment.BottomEnd))
                if (art.ongoing) Releasing(Modifier.align(Alignment.BottomStart).padding(5.dp))
                if (info.kind != Medium.Song && grid && art.total != null) Text(listOfNotNull(art.progress, art.total).joinToString(" | "),
                    Modifier.background(colors.primary, androidx.compose.foundation.shape.RoundedCornerShape(bottomEnd = 14.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = colors.onPrimary, style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    val action = Modifier.fillMaxWidth().liftRow().clip(cardShape(16.dp)).clickable(role = Role.Button, onClick = open)
    if (grid) Column(action.background(if (selected) back else Color.Transparent), Arrangement.spacedBy(5.dp)) {
        poster(Modifier.fillMaxWidth().aspectRatio(COVER_RATIO))
        if (LocalTaste.current.titles) Text(info.title, Modifier.padding(horizontal = 4.dp), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, color = front)
        IconText(icon, amount, Modifier.padding(horizontal = 4.dp, vertical = 2.dp), color = front.copy(alpha = 0.78f), style = MaterialTheme.typography.bodySmall)
    } else Box(action.background(back)) {
        if (banner != null) {
            AsyncImage(banner, null, Modifier.fillMaxWidth().height(100.dp), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxWidth().height(100.dp).background(Brush.verticalGradient(listOf(back.copy(alpha = 0.2f), back, back))))
        }
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.Bottom) {
            poster(Modifier.size(88.dp, 132.dp))
            Column(Modifier.weight(1f).padding(bottom = 4.dp), Arrangement.spacedBy(5.dp)) {
                Text(info.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = front)
                val progress = art?.total?.takeUnless { info.kind == Medium.Song }?.let { listOfNotNull(art.progress, it).joinToString(" | ") }
                Text(listOfNotNull(progress, amount, formatStorageSize(copies.sumOf { it.bytes })).joinToString("  •  "),
                    style = MaterialTheme.typography.bodyMedium, color = front, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(16.dp), tint = front)
                    Text(info.kind.label, style = MaterialTheme.typography.labelMedium, color = front)
                }
            }
            Icon(if (selected) Icons.Close else Icons.Down, null, Modifier.size(22.dp), tint = front)
        }
    }
}
