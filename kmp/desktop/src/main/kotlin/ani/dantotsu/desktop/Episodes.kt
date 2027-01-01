package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.EpisodeProgress
import ani.dantotsu.media.anime.EpisodeSpoilerShield
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CARD_GAP = 20.dp
private val LEAST_WIDTH = 250.dp
private val EPISODE_SHAPE @Composable get() = cardShape(14.dp)

/** More than this many get split, so that the newest of a long show is not a thousand cards away. */
private const val AT_ONCE = 100

/** Everything the list needs, made outside of it, as a lazy list only draws what is on screen. */
class EpisodeList(
    val media: Media, val app: AppState, val titles: WatchTitle, val now: WatchTitle.State, val progress: Int, val next: String?, val columns: Int,
    val parts: List<List<WatchTitle.Shown>>, val part: Int, val choosePart: (Int) -> Unit,
)

@Composable
fun rememberEpisodes(media: Media, state: AppState, width: Dp): EpisodeList {
    val titles = remember(media.id) { state.episodesOf(media) }
    val now by titles.state.collectAsState()
    val extensions by Extensions.anime.collectAsState()
    LaunchedEffect(titles, extensions) { titles.follow(extensions) }
    val progress = state.mine[media.id]?.progress ?: media.userProgress ?: 0
    val next = remember(now, progress) { titles.next(progress) }
    val parts = remember(now.episodes) { now.episodes.chunked(AT_ONCE) }
    var chosen by remember(media.id) { mutableStateOf<Int?>(null) }
    val part = (chosen ?: parts.indexOfFirst { part -> part.any { it.key == next } }).coerceIn(0, maxOf(0, parts.lastIndex))
    val columns = ((width + CARD_GAP) / (LEAST_WIDTH + CARD_GAP)).toInt().coerceIn(1, 4)
    return EpisodeList(media, state, titles, now, progress, next, columns, parts, part) { chosen = it }
}

fun LazyListScope.episodes(list: EpisodeList) {
    item("source") { SourceBar(list) }
    val shown = list.parts.getOrNull(list.part).orEmpty()
    if (shown.isEmpty()) return item("none") {
        if (list.now.asking || list.now.search == WatchTitle.Search.RUNNING) Box(Modifier.fillMaxWidth().padding(start = pageStart, top = 40.dp), Alignment.Center) { Working() } else Nothing()
    }
    if (list.parts.size > 1) item("parts") {
        Pills(list.parts.map { "${it.first().number} - ${it.last().number}" to null }, list.part, Modifier.padding(start = pageStart, end = pageEnd, top = 4.dp), list.choosePart)
    }
    val rows = shown.chunked(list.columns)
    items(rows.size, { "episodes ${rows[it].first().key}" }) { row ->
        Row(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(CARD_GAP)) {
            rows[row].forEachIndexed { index, it -> EpisodeCard(it, list, Modifier.weight(1f).arrives(if (row < 3) row * list.columns + index else 0)) }
            repeat(list.columns - rows[row].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Where the episodes come from, and what to do when it is the wrong show. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceBar(list: EpisodeList) {
    val now = list.now
    val titles = list.titles
    val colors = MaterialTheme.colorScheme
    var correcting by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = pageStart, end = pageEnd, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (now.sources.isEmpty()) {
                Text(text(R.string.no_extensions_yet).replace('\n', ' '), Modifier.padding(end = 8.dp), color = colors.onSurfaceVariant)
                Capsule(text(R.string.extensions), true, colors.primary, colors.onPrimary, Icons.Extension) { list.app.openSettings(Part.EXTENSIONS) }
            } else {
                Picker(now.sources, now.source, choose = titles::chooseSource)
                if (now.languages.size > 1) Picker(now.languages, now.language, choose = titles::chooseLanguage)
                now.dub?.let { dub -> Picker(listOf(text(R.string.picker_audio_sub), text(R.string.picker_audio_dub)), if (dub) 1 else 0) { titles.chooseDub(it == 1) } }
                if (now.search != WatchTitle.Search.RUNNING) Capsule(text(R.string.wrong), true) { correcting = true }
                Round(Icons.Refresh, text(R.string.refresh)) { titles.load(again = true) }
            }
            if (PrefManager.getVal<Boolean>(PrefName.TorrentEnabled)) Round(Icons.Magnet, text(R.string.play_magnet_or_torrent)) {
                // For the one that would be next, if the source has it.
                val episode = list.next?.let(titles::episode)
                list.app.ownTorrent = AsksForOwnTorrent(list.media.takeIf { episode != null }, list.next.takeIf { episode != null }, episode)
            }
            if (now.episodes.size > 1) Round(Icons.Sort, text(R.string.newest_first), now.newestFirst) { titles.turnAround() }
        }
        val said = when (now.search) {
            WatchTitle.Search.NONE -> null
            WatchTitle.Search.RUNNING -> "${now.sources.getOrNull(now.source).orEmpty()}..."
            WatchTitle.Search.FOUND -> now.match?.let { "${text(R.string.source_selected)}: $it" }
            WatchTitle.Search.NOTHING -> text(R.string.source_not_found)
            WatchTitle.Search.FAILED -> text(R.string.source_search_failed)
        }
        said?.let { Text(it, color = if (now.search == WatchTitle.Search.FAILED) colors.error else colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    if (correcting) WrongTitle(list) { correcting = false }
}

@Composable
fun Round(icon: ImageVector, name: String, on: Boolean = false, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(36.dp).clip(controlShape).background(if (on) colors.primary.copy(alpha = 0.24f) else colors.onSurface.copy(alpha = 0.08f)).clickable(role = Role.Button, onClick = press), Alignment.Center) {
        Icon(icon, name, Modifier.size(18.dp), tint = colors.onSurface)
    }
}

/** As on the phone: number, title, story, filler and date, how far one is, and the show's own picture where the episode would give something away. */
@Composable
private fun EpisodeCard(episode: WatchTitle.Shown, list: EpisodeList, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val hidden = EpisodeSpoilerShield.shields(PrefManager.getVal(PrefName.HideEpisodeSpoilers), episode.count, list.progress)
    val seen = episode.count <= list.progress
    val next = episode.key == list.next
    val share = remember(episode.key, list.now) { EpisodeProgress.share(list.media.id, episode.key) }
    Column(modifier.clip(EPISODE_SHAPE).clickable(episode.playable, role = Role.Button) { list.app.watch(list.media, episode.key) }, Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(EPISODE_SHAPE).background(colors.surfaceContainerHigh)) {
            val picture = episode.picture?.url.takeIf { !hidden } ?: list.media.banner ?: list.media.cover
            AsyncImage(picture(picture, 640, 360), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (seen) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            // White on dark in every theme, as it lies on a picture.
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), Arrangement.spacedBy(6.dp)) {
                Mark(episode.number)
                if (episode.filler) Mark(text(R.string.filler), colors.tertiary, colors.onTertiary)
                if (next) Mark(text(R.string.up_next), colors.primary, colors.onPrimary)
            }
            if (seen) Icon(Icons.Check, text(R.string.mark_watched), Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp), tint = Color.White)
            if (share != null && !seen) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(share).height(3.dp).background(colors.primary))
        }
        Column(Modifier.padding(horizontal = 2.dp), Arrangement.spacedBy(3.dp)) {
            Text(if (hidden) text(R.string.episode_n, episode.number) else episode.title, color = if (seen) colors.onSurfaceVariant else colors.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val about = listOfNotNull(episode.date?.let(::shortDate), episode.rating?.let { "★ $it" })
            if (about.isNotEmpty()) Text(about.joinToString("  "), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            if (!hidden) episode.story?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

fun shortDate(date: String) = try {
    LocalDate.parse(date).format(dates)
} catch (_: DateTimeParseException) {
    date
}

@Composable
private fun Mark(words: String, back: Color = Color.Black.copy(alpha = 0.7f), front: Color = Color.White) =
    Text(words, Modifier.clip(controlShape).background(back).padding(horizontal = 9.dp, vertical = 2.dp), color = front, style = MaterialTheme.typography.labelMedium)

/** What the source has under other names; the pressed one is the right show from then on. */
@Composable
private fun WrongTitle(list: EpisodeList, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var words by remember { mutableStateOf(list.media.userPreferredName) }
    var found by remember { mutableStateOf<Load<List<ShowResponse>>>(Load.Loading) }
    var asking by remember { mutableStateOf<Job?>(null) }
    fun search() {
        asking?.cancel()
        found = Load.Loading
        asking = scope.launch {
            found = try {
                Load.Done(withContext(Dispatchers.IO) { list.titles.search(words.trim()) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed(text(R.string.source_search_failed))
            }
        }
    }
    LaunchedEffect(Unit) { search() }
    Sheet(sheet, {}) {
        Text(text(R.string.wrong), style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallField(words, text(R.string.search), Modifier.weight(1f), enter = ::search) { words = it }
            Capsule(text(R.string.search), words.isNotBlank()) { search() }
        }
        when (val now = found) {
            Load.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Working() }
            is Load.Failed -> Text(now.message, color = colors.error)
            is Load.Done -> if (now.value.isEmpty()) Text(text(R.string.source_not_found), color = colors.onSurfaceVariant) else Column {
                now.value.take(40).forEach { show ->
                    Row(
                        Modifier.fillMaxWidth().clip(cardShape(10.dp)).clickable(role = Role.Button) { list.titles.correct(show); sheet.leave() }.padding(8.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        AsyncImage(picture(show.coverUrl.url, 230, 328), null, Modifier.width(44.dp).aspectRatio(COVER_RATIO).clip(RoundedCornerShape(6.dp)).background(colors.surfaceContainerHigh), contentScale = ContentScale.Crop)
                        Text(show.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
