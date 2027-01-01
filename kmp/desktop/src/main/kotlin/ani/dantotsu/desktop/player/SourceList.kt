package ani.dantotsu.desktop.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Choices
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.controlShape
import ani.dantotsu.desktop.text
import ani.dantotsu.media.anime.StreamList
import ani.dantotsu.media.anime.selector.BestReason
import ani.dantotsu.media.anime.selector.PickerEntry
import ani.dantotsu.media.anime.selector.RowRef
import ani.dantotsu.media.anime.selector.StreamCardQualities

/** What an episode can be played from, in the theme's colours. [works] while something is still on its way. */
@Composable
internal fun SourceHeader(watching: Watching, works: Boolean, again: (() -> Unit)? = null, close: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().height(60.dp).padding(start = 16.dp, end = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(text(if (watching.isOwnFile) R.string.manual_torrent_server_name else R.string.select_source), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val now by watching.titles.state.collectAsState()
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        if (!watching.isOwnFile) Choices(now.from.sources, now.from.source, { if (it != now.from.source) watching.chooseSource(it) }) { open ->
            Row(
                Modifier.offset(x = (-6).dp).clip(cardShape(6.dp)).clickable(now.from.sources.size > 1, text(R.string.picker_change_source), Role.DropdownList, onClick = open).padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(watching.source, color = quiet, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (now.from.sources.size > 1) Icon(Icons.Down, contentDescription = null, Modifier.size(18.dp), tint = quiet)
            }
        }
    }
    if (works) Working(28.dp) else if (again != null) Round(Icons.Refresh, text(R.string.picker_reload_sources), press = again)
    if (close != null) Round(Icons.Close, text(R.string.close), press = close)
}

/** They come in one by one and can be pressed at once. A press on a row plays its best quality, the others have a button each. */
@Composable
internal fun ColumnScope.SourceList(watching: Watching, phase: Phase.Choosing) {
    val found = phase.list
    if (found == null || found.list.entries.isEmpty()) {
        if (!phase.more) Said(text(R.string.picker_empty_title, watching.episode?.number.orEmpty()), text(R.string.picker_empty_message, watching.source), text(R.string.picker_retry), watching::reload)
        return
    }
    if (!phase.more && found.list.rememberedFamilyMissing) Text(
        text(R.string.picker_family_missing), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
    )
    // Enter plays the best one. Not before all are there: it could still change under the finger.
    val first = remember { FocusRequester() }
    LaunchedEffect(phase.more) { if (!phase.more) runCatching { first.requestFocus() } }
    val best = found.list.bestIndex.takeIf { it in found.list.entries.indices } ?: 0
    found.list.entries.forEachIndexed { index, entry ->
        Source(entry, found, index == best, if (index == best) Modifier.focusRequester(first) else Modifier) { at -> found.stream(at)?.let(watching::choose) }
    }
}

/** A short message with one thing to do about it. */
@Composable
internal fun Said(title: String, more: String?, button: String, press: () -> Unit) = Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    more?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    Capsule(button, true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, onClick = press)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Source(entry: PickerEntry, found: StreamList, best: Boolean, modifier: Modifier, play: (RowRef) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val main = found.list.defaultQuality(entry) ?: entry.refs.first()
    val why = found.list.best?.reason.takeIf { best }
    Row(
        modifier.fillMaxWidth().clip(cardShape(12.dp)).background(if (best) colors.onSurface.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(role = Role.Button) { play(main) }.padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (why != null) Text(
                text(when (why) { BestReason.REMEMBERED -> R.string.picker_best_remembered; BestReason.SAME_GROUP -> R.string.picker_best_same_group; BestReason.EXTENSION_PREFERRED -> R.string.picker_best_preferred }),
                color = colors.primary, style = MaterialTheme.typography.labelMedium,
            )
            when (entry) {
                is PickerEntry.StreamGroup -> {
                    val chosen = StreamCardQualities.main(entry, main)
                    Name(entry.name, chosen?.label)
                    entry.audioTag?.let { Aside(it) }
                    Others(StreamCardQualities.others(entry, chosen).map { (one, label) -> label to one.ref }, play)
                }
                is PickerEntry.Release -> {
                    val view = found.view(entry.row.ref)
                    Name(view?.header ?: entry.row.header, null)
                    (view?.cleanSubtitle ?: view?.subtitle)?.let { Aside(it, 2) }
                    val pills = view?.pills.orEmpty()
                    if (pills.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { pills.forEach { Tag(it.text) } }
                    view?.meta?.takeIf { it.isNotEmpty() }?.let { Aside(it.joinToString("  ") { one -> one.text }) }
                    Others(entry.qualities.filter { it.ref != main }.map { (it.resolution?.let { high -> "${high}p" } ?: "?") to it.ref }, play)
                }
            }
        }
        Box(Modifier.size(36.dp).background(if (best) colors.primary else colors.onSurface.copy(alpha = 0.1f), CircleShape), Alignment.Center) {
            Icon(Icons.PlayArrow, null, Modifier.size(20.dp), tint = if (best) colors.onPrimary else colors.onSurface)
        }
    }
}

@Composable
private fun Name(name: String, quality: String?) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    quality?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium, maxLines = 1) }
}

@Composable
private fun Aside(words: String, lines: Int = 1) =
    Text(words, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = lines, overflow = TextOverflow.Ellipsis)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Others(all: List<Pair<String, RowRef>>, play: (RowRef) -> Unit) {
    if (all.isNotEmpty()) FlowRow(Modifier.padding(top = 2.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
        all.forEach { (label, at) ->
            Text(
                label, Modifier.clip(controlShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).clickable(role = Role.Button) { play(at) }.padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun Tag(words: String) =
    Text(words, Modifier.clip(CAPSULE).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall)
