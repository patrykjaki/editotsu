package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.SourceSearch
import ani.dantotsu.media.anime.EpisodeProgress
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.ReadTitle
import ani.dantotsu.media.manga.chapterDate
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

internal val CHAPTER_GAP = 12.dp
internal val CHAPTER_WIDTH = 300.dp
private val TILE_WIDTH = 76.dp
internal const val CHAPTERS_AT_ONCE = 100

/** Everything the list needs, made outside of it, as a lazy list only draws what is on screen. */
class ChapterList(
    val media: Media, val app: AppState, val titles: ReadTitle, val now: ReadTitle.State, val progress: Int, val next: MangaChapter?, val columns: Int,
    val compact: Boolean, val turnCompact: () -> Unit, val parts: List<List<MangaChapter>>, val part: Int, val choosePart: (Int) -> Unit,
)

val MangaChapter.count: Float get() = MediaNameAdapter.findChapterNumber(number) ?: 9999f

@Composable
fun rememberChapters(media: Media, state: AppState, width: Dp): ChapterList {
    val titles = remember(media.id) { state.chaptersOf(media) }
    val now by titles.state.collectAsState()
    val extensions by Extensions.manga.collectAsState()
    LaunchedEffect(titles, extensions) { titles.follow(extensions) }
    val progress = state.mine[media.id]?.progress ?: media.userProgress ?: 0
    val next = remember(now, progress) { titles.next(progress) }
    val parts = remember(now.chapters) { now.chapters.chunked(CHAPTERS_AT_ONCE) }
    var chosen by remember(media.id) { mutableStateOf<Int?>(null) }
    val part = (chosen ?: parts.indexOfFirst { part -> part.any { it === next } }).coerceIn(0, maxOf(0, parts.lastIndex))
    var compact by remember { mutableStateOf(PrefManager.getVal<Int>(PrefName.MangaDefaultView) == 1) }
    val least = if (compact) TILE_WIDTH else CHAPTER_WIDTH
    val columns = ((width + CHAPTER_GAP) / (least + CHAPTER_GAP)).toInt().coerceIn(1, if (compact) 16 else 3)
    return ChapterList(media, state, titles, now, progress, next, columns, compact, { compact = !compact; PrefManager.setVal(PrefName.MangaDefaultView, if (compact) 1 else 0) }, parts, part) { chosen = it }
}

fun LazyListScope.chapters(list: ChapterList) {
    item("source") {
        SourceBar(
            list.titles,
            list.now.from,
            list.app,
            list.now.chapters.size,
            {
                val groups = list.now.groups
                if (groups.size > 1) Picker(listOf(text(R.string.all_scanlators)) + groups, if (list.now.hidden.isEmpty()) 0 else groups.indexOfFirst { it !in list.now.hidden } + 1, name = text(R.string.scanlator)) { at ->
                    list.titles.hide(if (at == 0) emptySet() else groups.toSet() - groups[at - 1])
                }
            },
            subscribable = true,
            latest = list.now.chapters.maxOfOrNull { it.count.takeIf { n -> n < 9999f } ?: 0f } ?: 0f,
        ) {
            if (list.now.chapters.isNotEmpty()) Round(if (list.compact) Icons.MangaList else Icons.Tiles, text(if (list.compact) R.string.list else R.string.compact), press = list.turnCompact)
        }
    }
    readCards(list.now.from, list.parts, list.part, list.choosePart, { it.short }, list.columns) { chapter ->
        ActionMenu({ list.actions(chapter) }) { if (list.compact) ChapterTile(chapter, list) else ChapterCard(chapter, list) }
    }
}

/** One of [parts] in [columns], with the way to the others over it. [short] names a chapter in a few letters. */
internal fun <T> LazyListScope.readCards(from: SourceChoice, parts: List<List<T>>, part: Int, choosePart: (Int) -> Unit, short: (T) -> String, columns: Int, card: @Composable (T) -> Unit) {
    val shown = parts.getOrNull(part).orEmpty()
    if (shown.isEmpty()) return item("none") {
        if (from.search == SourceSearch.RUNNING) Box(Modifier.fillMaxWidth().padding(start = pageStart, top = 40.dp), Alignment.Center) { Working() } else if (from.sources.isNotEmpty()) Nothing()
    }
    if (parts.size > 1) item("parts") {
        Pills(parts.map { "${short(it.first())} - ${short(it.last())}" to null }, part, Modifier.padding(start = pageStart, end = pageEnd, top = 4.dp, bottom = 4.dp), choosePart)
    }
    val rows = shown.chunked(columns)
    items(rows.size, { "chapters $part $it" }) { row ->
        Row(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = CHAPTER_GAP), Arrangement.spacedBy(CHAPTER_GAP)) {
            rows[row].forEachIndexed { index, chapter ->
                // The menu puts its own box around what it is for, so the width is given outside of it.
                Box(Modifier.weight(1f).arrives(if (row < 6) row * columns + index else 0)) { card(chapter) }
            }
            repeat(columns - rows[row].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val MangaChapter.short get() = MediaNameAdapter.findChapterNumber(number)?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() } ?: number

/** As when a chapter is held on the phone. */
private fun ChapterList.actions(chapter: MangaChapter) = listOfNotNull(
    Triple(text(R.string.theme_versions_open), "book") { app.read(media, chapter) },
    Triple(text(R.string.download), "arrow.down.circle") { app.downloads.manga(this, chapter) },
    if (app.account != null && chapter.count > progress && chapter.count < 9999f) Triple(text(R.string.mark_read_up_to, chapter.short).removeSuffix("?"), "checkmark.circle") { app.readUpTo(media, chapter.count.toInt()) } else null,
)

/** As on the phone: its name, when it came and from whom, and an eye once it is read. */
@Composable
private fun ChapterCard(chapter: MangaChapter, list: ChapterList) {
    val share = remember(chapter, list.now) { EpisodeProgress.share(list.media.id, chapter.number) }
    ReadCard(chapter === list.next, chapter.count <= list.progress, share, { list.app.read(list.media, chapter) }) { ChapterWords(chapter, it, Modifier.weight(1f)) }
}

/** A chapter that is [next], or [read], or read as far as [share] says; [words] get the colour that fits. */
@Composable
internal fun ReadCard(next: Boolean, read: Boolean, share: Float?, press: () -> Unit, words: @Composable RowScope.(Color) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(68.dp).clip(cardShape(16.dp)).background(if (next) colors.secondaryContainer else colors.surfaceContainerHigh).clickable(role = Role.Button, onClick = press)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            words(if (next) colors.onSecondaryContainer else if (read) colors.onSurfaceVariant else colors.onSurface)
            if (read) Icon(Icons.Seen, text(R.string.mark_read), Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            else if (next) Text(text(R.string.up_next), Modifier.clip(controlShape).background(colors.primary).padding(horizontal = 9.dp, vertical = 2.dp), color = colors.onPrimary, style = MaterialTheme.typography.labelMedium)
        }
        if (share != null && share > 0.02f && !read) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(share).height(3.dp).background(colors.primary))
    }
}

/** The name of a chapter over when it came and who translated it. */
@Composable
fun ChapterWords(chapter: MangaChapter, color: Color, modifier: Modifier = Modifier) = ChapterWords(
    chapter.displayName(), listOfNotNull(chapterDate(chapter.date).ifEmpty { null }, chapter.scanlator?.takeIf { it.isNotBlank() && it != "Unknown" }?.replaceFirstChar(Char::uppercase)), color, modifier,
)

@Composable
internal fun ChapterWords(name: String, about: List<String>, color: Color, modifier: Modifier = Modifier) = Column(modifier) {
    Text(name, color = color, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (about.isNotEmpty()) Text(about.joinToString(" • "), color = color.copy(alpha = color.alpha * 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ChapterTile(chapter: MangaChapter, list: ChapterList) {
    val colors = MaterialTheme.colorScheme
    val read = chapter.count <= list.progress
    val next = chapter === list.next
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(cardShape(12.dp)).background(if (next) colors.primary else if (read) colors.surfaceContainerLow else colors.surfaceContainerHigh).clickable(role = Role.Button) { list.app.read(list.media, chapter) }.padding(horizontal = 6.dp),
        Alignment.Center,
    ) {
        Text(chapter.short, color = if (next) colors.onPrimary else if (read) colors.onSurfaceVariant.copy(alpha = 0.6f) else colors.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
