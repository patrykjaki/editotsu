package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.torrent.ManualTorrentFileEntry
import ani.dantotsu.torrent.ManualTorrentInput
import ani.dantotsu.torrent.ManualTorrentPayload
import ani.dantotsu.torrent.OwnTorrent
import ani.dantotsu.torrent.TorrentSwitch
import ani.dantotsu.torrent.describeInputTitle
import ani.dantotsu.util.Logger
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is played instead of what a source has: for [episode] of [media], or as something of its own. */
class AsksForOwnTorrent(val media: Media? = null, val key: String? = null, val episode: Episode? = null, val given: File? = null)

/** A magnet link, the link of a .torrent file or such a file; then which of the files in it. */
@Composable
internal fun OwnTorrentSheet(state: AppState, asked: AsksForOwnTorrent, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val field = remember { FocusRequester() }
    var words by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var found by remember { mutableStateOf<OwnTorrent?>(null) }
    var reading by remember { mutableStateOf<Job?>(null) }
    var allowed by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.TorrentEnabled)) }

    fun read(address: String, title: String) {
        problem = null
        reading = scope.launch {
            try {
                val torrent = withContext(Dispatchers.IO) { OwnTorrent.read(address, title, asked.media, asked.episode) }
                if (torrent.files.isEmpty()) problem = R.string.manual_torrent_no_files else found = torrent
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Its message can hold the whole link.
                Logger.log("own torrent: ${e::class.simpleName}")
                problem = R.string.manual_torrent_resolve_failed
            } finally {
                reading = null
            }
        }
    }

    fun add() {
        val payload = ManualTorrentInput.classify(words)
        if (payload == null) { problem = R.string.manual_torrent_invalid_input; return }
        read(words.trim(), describeInputTitle(payload))
    }

    fun take(file: File) {
        problem = OwnTorrent.problem(file)
        if (problem == null) read(file.path, describeInputTitle(ManualTorrentPayload.StagedFile(file.path), file.nameWithoutExtension))
    }

    fun play(file: ManualTorrentFileEntry) {
        val torrent = found ?: return
        scope.launch {
            try {
                val episode = asked.episode
                if (asked.media != null && asked.key != null && episode != null) {
                    val stream = withContext(Dispatchers.IO) { torrent.playAs(episode, asked.media, file) }
                    state.watch(asked.media, asked.key, stream)
                } else {
                    val alone = withContext(Dispatchers.IO) { torrent.playAlone(file) }
                    state.watch(alone.media, alone.episodeKey)
                }
                sheet.leave()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("own torrent: ${e::class.simpleName}")
                problem = R.string.manual_torrent_identity_failed
            }
        }
    }

    Sheet(sheet, {}, widest = 560.dp) {
        // A file that was dropped on the window comes here without the settings.
        if (!allowed) {
            SheetTitle(text(R.string.torrent_turn_on_title), text(R.string.torrent_turn_on_message))
            SheetButtons(R.string.torrent_turn_on, true, sheet::leave) { scope.launch { withContext(Dispatchers.IO) { TorrentSwitch.set(true) }; allowed = true } }
            return@Sheet
        }
        LaunchedEffect(Unit) { asked.given?.let(::take) ?: runCatching { field.requestFocus() } }
        val title = text(R.string.manual_torrent_title)
        SheetTitle(title, asked.episode?.let { "${asked.media?.userPreferredName} · ${text(R.string.episode_n, it.number)}" })
        val torrent = found
        when {
            torrent != null -> {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(torrent.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Round(Icons.Back, text(R.string.back)) { found = null }
                }
                Files(torrent, ::play)
            }
            reading != null -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), Alignment.Center) { Working() }
            else -> {
                SmallField(words, text(R.string.manual_torrent_magnet_hint), Modifier.focusRequester(field), Icons.Magnet, enter = ::add) { words = it; problem = null }
                problem?.let { Text(text(it), color = colors.error, style = MaterialTheme.typography.bodyMedium) }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Capsule(text(R.string.manual_torrent_pick_file), true, icon = Icons.Folder) { scope.launch { windowSystem.chooseFiles(".torrent").firstOrNull()?.let(::take) } }
                    SheetButtons(R.string.add, words.isNotBlank(), null, ::add)
                }
            }
        }
    }
}

@Composable
private fun Files(torrent: OwnTorrent, play: (ManualTorrentFileEntry) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val wanted = torrent.files.indexOf(torrent.suggested)
    // The wanted one first, with the one before it still to be seen.
    val list = rememberLazyListState((wanted - 1).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), list, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(torrent.files, { _, file -> file.index }) { at, file ->
            val here = at == wanted
            Row(
                Modifier.fillMaxWidth().clip(cardShape(12.dp)).background(if (here) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.05f)).clickable(role = Role.Button) { play(file) }.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                val front = if (here) colors.onSecondaryContainer else colors.onSurface
                Icon(Icons.Play, text(R.string.manual_torrent_play), Modifier.size(20.dp), tint = if (here) front else colors.primary)
                Text(file.displayName, Modifier.weight(1f), color = front, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(formatStorageSize(file.length), color = front.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
