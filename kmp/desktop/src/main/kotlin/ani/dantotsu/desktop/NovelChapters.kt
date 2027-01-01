package ani.dantotsu.desktop

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.novel.NovelRecord
import ani.dantotsu.media.novel.NovelTitle
import ani.dantotsu.media.novel.releaseTime
import ani.dantotsu.parsers.ShowResponse

/** What the list of a novel's chapters needs, made outside of it, as a lazy list only draws what is on screen. */
class NovelList(
    val media: Media, val app: AppState, val title: NovelTitle, val now: NovelTitle.State, val next: ShowResponse?, val columns: Int, val parts: List<List<ShowResponse>>, val part: Int, val choosePart: (Int) -> Unit,
)

@Composable
fun rememberNovel(media: Media, state: AppState, width: Dp): NovelList {
    val title = remember(media.id) { state.novelOf(media) }
    val now by title.state.collectAsState()
    val extensions by Extensions.novels.collectAsState()
    LaunchedEffect(title, extensions) { title.follow(extensions) }
    val next = nextOf(title, now, state)
    val parts = remember(now.chapters) { now.chapters.chunked(CHAPTERS_AT_ONCE) }
    var chosen by remember(media.id) { mutableStateOf<Int?>(null) }
    val part = (chosen ?: parts.indexOfFirst { part -> part.any { it === next } }).coerceIn(0, maxOf(0, parts.lastIndex))
    return NovelList(media, state, title, now, next, ((width + CHAPTER_GAP) / (CHAPTER_WIDTH + CHAPTER_GAP)).toInt().coerceIn(1, 3), parts, part) { chosen = it }
}

/** Looked up again when one comes back from reading. */
@Composable
internal fun nextOf(title: NovelTitle, now: NovelTitle.State, state: AppState): ShowResponse? = remember(now, state.novel) { title.next() }

fun LazyListScope.novelChapters(list: NovelList) {
    item("source") { SourceBar(list.title, list.now.from, list.app, list.now.chapters.size) }
    val numbers = list.now.chapters.withIndex().associate { (at, one) -> one to if (list.now.from.newestFirst) list.now.chapters.size - at else at + 1 }
    readCards(list.now.from, list.parts, list.part, list.choosePart, { numbers[it].toString() }, list.columns) { chapter ->
        val read = remember(chapter, list.app.novel) { list.title.part(chapter) }
        ActionMenu({ listOf(
            Triple(text(R.string.theme_versions_open), "book") { list.app.read(list.media, chapter) },
            Triple(text(R.string.download), "arrow.down.circle") { list.app.downloads.novel(list, chapter) },
        ) }) {
            ReadCard(chapter === list.next, read >= NovelRecord.READ, read.toFloat(), { list.app.read(list.media, chapter) }) { ChapterWords(chapter.name, listOfNotNull(chapter.releaseTime), it, Modifier.weight(1f)) }
        }
    }
}
