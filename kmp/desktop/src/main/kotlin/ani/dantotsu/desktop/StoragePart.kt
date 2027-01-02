package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.torrent.TorrentCacheManager
import kotlinx.coroutines.*
import coil3.PlatformContext
import coil3.SingletonImageLoader
import eu.kanade.tachiyomi.network.NetworkHelper
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
internal fun StoragePart(manager: Downloads) {
    val library by manager.library.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val cache = remember { TorrentCacheManager.getInstance(checkNotNull(currContext())) }
    var version by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<Int?>(null) }
    val lock = remember { DesktopLock() }
    val usage by produceState(emptyList<Pair<String, Long>>(), library.saved, version) {
        value = withContext(Dispatchers.IO) {
            Medium.entries.map { kind -> kind.label to library.saved.filter { it.info.kind == kind }.sumOf { it.totalBytes } } +
                (text(R.string.desktop_storage_torrent_cache) to cache.measureTorrentCache()) +
                (text(R.string.desktop_storage_cache) to runCatching {
                    (SingletonImageLoader.get(PlatformContext.INSTANCE).diskCache?.size ?: 0L) +
                        (Injekt.get<NetworkHelper>().client.cache?.size() ?: 0L)
                }.getOrDefault(0L))
        }
    }
    fun perform(action: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try { message = action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = text(R.string.desktop_storage_failed) }
            finally { busy = false; version++ }
        }
    }
    val shades = listOf(colors.primary, colors.tertiary, colors.secondary, colors.error, colors.outline, colors.inversePrimary)
    val total = usage.sumOf { it.second }
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text(R.string.storage_usage), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(formatStorageSize(total), style = MaterialTheme.typography.titleMedium, color = colors.primary)
            }
            Row(Modifier.fillMaxWidth().height(12.dp).clip(controlShape).background(colors.surfaceContainerHighest), Arrangement.spacedBy(2.dp)) {
                usage.forEachIndexed { index, (_, size) ->
                    if (size > 0) Spacer(Modifier.fillMaxHeight().weight(size.toFloat()).background(shades[index]))
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                usage.forEachIndexed { index, (name, size) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(Modifier.size(8.dp).clip(controlShape).background(shades[index]))
                        Text("$name  ${formatStorageSize(size)}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Text(text(R.string.downloads_free_space, formatStorageSize(manager.available())), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (message.isNotBlank()) Text(message, color = colors.primary, style = MaterialTheme.typography.bodyMedium)
        }
        Divider()
        if (!java.awt.GraphicsEnvironment.isHeadless()) Line(text(R.string.change_download_directory), Icons.Folder) {
            Capsule(text(R.string.desktop_change), !busy) {
                scope.launch {
                    val picked = windowSystem.chooseFolder(manager.root) ?: return@launch
                    perform { if (manager.switchRoot(picked)) picked.path else text(R.string.desktop_storage_failed) }
                }
            }
        }
        Text(manager.root.path, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Divider()
        Line(text(R.string.rebuild_download_index)) {
            Capsule(text(R.string.desktop_scan), !busy) { perform { text(R.string.rebuild_download_index_done, manager.rebuildIndex()) } }
        }
        Divider()
        Line(text(R.string.torrent_cache_quota)) {
            val sizes = listOf(0L, 1L, 3L, 5L, 10L, 20L).map { it shl 30 }
            var quota by remember { mutableLongStateOf(PrefManager.getVal(PrefName.TorrentRetainedCacheQuota)) }
            Picker(sizes.map { formatStorageSize(it) }, sizes.indexOf(quota)) { i ->
                quota = sizes[i]
                PrefManager.setVal(PrefName.TorrentRetainedCacheQuota, quota)
                perform { text(R.string.cache_cleared, formatStorageSize(cache.evictIfNeeded(quota))) }
            }
        }
        Divider()
        Line(text(R.string.clear_torrent_cache)) { Capsule(text(R.string.clear), !busy) { question = R.string.clear_torrent_cache } }
    }
    Text(text(R.string.downloads), style = MaterialTheme.typography.titleMedium)
    Group {
        var count by remember { mutableIntStateOf(PrefManager.getVal<Int>(PrefName.MaxParallelDownloads).coerceIn(1, 10)) }
        Line(text(R.string.max_parallel_downloads)) {
            Picker((1..10).map(Int::toString), count - 1) {
                count = it + 1
                PrefManager.setVal(PrefName.MaxParallelDownloads, count)
                manager.refreshConcurrency()
            }
        }
        for ((key, title) in listOf(PrefName.AutoSelectResolutionPriority to R.string.auto_select_resolution_priority,
            PrefName.SmartDownloadAnime to R.string.smart_download_anime, PrefName.SmartDownloadManga to R.string.smart_download_manga)) {
            Divider()
            var on by remember(key) { mutableStateOf(PrefManager.getVal<Boolean>(key)) }
            Line(text(title)) { Toggle(on) { on = it; PrefManager.setVal(key, it) } }
        }
        Divider()
        Line(text(R.string.preferred_download_resolutions)) {
            Capsule(text(R.string.edit), true) { question = R.string.preferred_download_resolutions }
        }
    }
    val purges = mapOf(R.string.purge_anime_downloads to Medium.Anime, R.string.purge_manga_downloads to Medium.Manga,
        R.string.purge_novel_downloads to Medium.Novel, R.string.desktop_purge_song_downloads to Medium.Song, R.string.purge_downloads to null)
    Group {
        purges.entries.forEachIndexed { i, (label, kind) ->
            if (i > 0) Divider()
            Line(text(label)) {
                val available = library.saved.any { kind == null || it.info.kind == kind } || library.queue.any { kind == null || it.info.kind == kind }
                Capsule(text(R.string.delete), !busy && available, front = if (available) colors.error else colors.outline) { question = label }
            }
        }
    }
    if (!java.awt.GraphicsEnvironment.isHeadless()) Group {
        Line(text(R.string.app_lock)) { Capsule(text(if (lock.enabled) R.string.remove else R.string.edit), true) { question = R.string.app_lock } }
    }
    question?.let { label ->
        val sheet = rememberSheet { question = null }
        Sheet(sheet, {}) {
            when (label) {
                R.string.app_lock -> LockForm(lock, false, sheet::leave)
                R.string.preferred_download_resolutions -> ResolutionOrder(sheet::leave)
                else -> {
                    val torrent = label == R.string.clear_torrent_cache
                    SheetTitle(text(label), text(if (torrent) R.string.clear_torrent_cache_confirm else R.string.desktop_purge_warning))
                    SheetButtons(if (torrent) R.string.clear else R.string.delete, !busy, sheet::leave) {
                        sheet.leave()
                        perform {
                            if (torrent) text(R.string.cache_cleared, formatStorageSize(cache.clearTorrentCache().bytesFreed))
                            else if (manager.purge(purges.getValue(label))) text(R.string.desktop_storage_done)
                            else text(R.string.desktop_storage_failed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ResolutionOrder(close: () -> Unit) {
    SheetTitle(text(R.string.preferred_download_resolutions), text(R.string.preferred_download_resolutions_desc))
    var order by remember { mutableStateOf(PrefManager.getPreferredDownloadResolutions().distinct()) }
    val choices = (order + listOf("2160p", "1440p", "1080p", "720p", "480p", "360p", "240p", "144p")).distinct()
    Group {
        choices.forEachIndexed { i, label ->
            if (i != 0) Divider()
            Line(label) {
                if (i in 1 until order.size) Capsule(text(R.string.row_move_up), true) {
                    order = order.toMutableList().apply { add(i - 1, removeAt(i)) }
                }
                Toggle(label in order) { order = if (it) order + label else order - label }
            }
        }
    }
    SheetButtons(R.string.save, true, close) { PrefManager.setPreferredDownloadResolutions(null, order); close() }
}
