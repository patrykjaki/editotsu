package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import kotlin.math.roundToInt

/** What is new, and after a yes how far the download is. */
@Composable
internal fun UpdateSheet(updates: Updates, update: DesktopUpdate) {
    val sheet = rememberSheet(updates::close)
    val browser = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val part = updates.part
    // A press beside it shouldn't end a download.
    Sheet(sheet, {}, widest = 560.dp, back = if (part != null) ({}) else null) {
        SheetTitle(text(R.string.desktop_update_available), "Editotsu ${update.version}")
        Changelog(update.notes)
        if (part != null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text(text(R.string.downloading_update, update.version), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(text(R.string.percent_value, (part * 100).roundToInt()), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(colors.primary))
            }
        } else {
            if (updates.failed) Text(text(R.string.desktop_update_failed), color = colors.error, style = MaterialTheme.typography.bodyMedium)
            var unwanted by remember { mutableStateOf(updates.isUnwanted(update)) }
            Group { Line(text(R.string.dont_show_again, update.version)) { Toggle(unwanted) { unwanted = it; updates.setUnwanted(update, it) } } }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
            val installer = update.installer?.takeIf { updates.canInstall }
            when {
                part != null -> Capsule(text(R.string.cancel), true) { sheet.leave() }
                else -> {
                    Capsule(text(R.string.not_now), true) { sheet.leave() }
                    if (installer == null || updates.failed) Capsule(text(R.string.open_release_page), true) { browser.openUri(update.page) }
                    if (installer != null) Capsule(text(R.string.desktop_update_install), true, colors.primary, colors.onPrimary) { updates.install(installer) }
                }
            }
        }
    }
}

/** The Markdown that our releases are written in: headings, lists in lists, quotes, and marked words. A long one scrolls, so the buttons stay in sight. */
@Composable
private fun Changelog(notes: String) = Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    changelog(notes).forEach { line ->
        when (line.kind) {
            ChangelogLine.Kind.HEADING -> Text(inMarkdown(line.words), Modifier.padding(top = 8.dp), style = type.titleMedium)
            ChangelogLine.Kind.QUOTE -> Text(inMarkdown(line.words), color = colors.onSurfaceVariant, style = type.bodyMedium)
            ChangelogLine.Kind.WORDS -> Text(inMarkdown(line.words), style = type.bodyMedium)
            ChangelogLine.Kind.ITEM -> Row(Modifier.padding(start = 16.dp * line.depth), Arrangement.spacedBy(8.dp)) {
                Text("•", color = colors.onSurfaceVariant, style = type.bodyMedium)
                Text(inMarkdown(line.words), style = type.bodyMedium)
            }
        }
    }
}

internal data class ChangelogLine(val kind: Kind, val words: String, val depth: Int = 0) {
    enum class Kind { HEADING, QUOTE, ITEM, WORDS }
}

/** The first heading is the version, which stands above it already. */
internal fun changelog(notes: String): List<ChangelogLine> = notes.lines().mapNotNull { line ->
    val words = line.trim().replace("`", "")
    when {
        words.isEmpty() || words.startsWith("# ") || words.startsWith("---") || words.startsWith("<") || words.startsWith("![") -> null
        words.startsWith("#") -> ChangelogLine(ChangelogLine.Kind.HEADING, words.trimStart('#').trim())
        words.startsWith(">") -> ChangelogLine(ChangelogLine.Kind.QUOTE, words.drop(1).trim()).takeIf { it.words.isNotEmpty() }
        words.startsWith("- ") || words.startsWith("* ") -> ChangelogLine(ChangelogLine.Kind.ITEM, words.drop(2).trim(), (line.length - line.trimStart().length) / 2)
        else -> ChangelogLine(ChangelogLine.Kind.WORDS, words)
    }
}
