package ani.dantotsu.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.media.countdown
import ani.dantotsu.media.totalProgress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val WIDE = 16f / 9

/** What one is in the middle of, as wide pictures. [point] hears which one the mouse is on, where that shows it elsewhere already. */
@Composable
fun ContinueRow(heading: String, media: List<Media>, open: Open, play: Open? = null, point: ((Media?) -> Unit)? = null) {
    if (media.isEmpty()) return
    Heading(heading)
    val width = COVER_WIDTH * 2.4f
    ArrowRow(width / WIDE) {
        itemsIndexed(media.distinctBy { it.id }, key = { _, it -> it.id }) { index, it -> ContinueCard(it, open, play?.takeIf { PrefManager.getVal(PrefName.ContinueWatchingPlayButton) }, Modifier.width(width).arrives(index), point) }
    }
}

@Composable
private fun ContinueCard(media: Media, open: Open, play: Open?, modifier: Modifier, point: ((Media?) -> Unit)?) {
    val mouse = remember { MutableInteractionSource() }
    if (point != null) {
        val hovered by mouse.collectIsHoveredAsState()
        if (hovered) DisposableEffect(media.id) {
            point(media)
            onDispose { point(null) }
        }
    }
    val name = "continue ${media.id}"
    TitleMenu(media, { open(media, name) }) {
        if (point == null) HoverCard(media, mouse)
        Box(modifier.lifts(mouse).aspectRatio(WIDE).clip(COVER_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(mouse, indication = null, role = Role.Button) { open(media, name) }) {
            AsyncImage(picture(media.banner ?: media.cover, 900, 506), null, Modifier.fillMaxSize().travels(name), contentScale = ContentScale.Crop)
            // White on a dark foot in every theme, as it lies on a picture.
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.88f))))
                    .padding(start = 14.dp, end = 14.dp, top = 44.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp),
            ) {
                val done = media.userProgress ?: 0
                val all = media.totalProgress()
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Text(media.userPreferredName, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(nextEpisode(media), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                    }
                    play?.let { PlayButton { it(media, name) } }
                }
                Progress(done, media.anime?.nextAiringEpisode ?: all, all)
            }
            Count(media, Modifier.align(Alignment.TopStart))
        }
    }
}

/** The flower the phone's player has around its play button. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayButton(play: () -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val turn by animateFloatAsState(if (hovered && !LocalCalm.current) 40f else 0f, moving())
    val colors = MaterialTheme.colorScheme
    val flower = MaterialShapes.Cookie9Sided.toShape()
    Box(Modifier.lifts(mouse, gives = SWELLS).size(44.dp).clickable(mouse, indication = null, role = Role.Button, onClick = play), Alignment.Center) {
        Box(Modifier.matchParentSize().rotate(turn).background(colors.primary, flower))
        Icon(Icons.PlayArrow, text(R.string.one_tap_play), Modifier.size(24.dp), tint = colors.onPrimary)
    }
}

fun nextEpisode(media: Media): String {
    val next = (media.userProgress ?: 0) + 1
    return text(R.string.episode_n, media.totalProgress()?.let { minOf(next, it) } ?: next)
}

/** What one has seen, and lighter behind it what is out by now. */
@Composable
private fun Progress(done: Int, out: Int?, all: Int?) {
    val color = MaterialTheme.colorScheme.primary
    val end = maxOf(all ?: 0, out ?: 0, done)
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).drawBehind {
        fun bar(part: Float, color: Color) = drawRoundRect(color, size = Size(size.width * part.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
        bar(1f, Color.White.copy(alpha = 0.2f))
        if (end == 0) return@drawBehind
        bar((out ?: 0) / end.toFloat(), Color.White.copy(alpha = 0.35f))
        bar(done / end.toFloat(), color)
    })
}

private val hour = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val day = DateTimeFormatter.ofPattern("EEEE")

/** To the page with everything that comes, not only one's own. */
@Composable
fun FullCalendar(open: () -> Unit) = Row(
    Modifier.height(28.dp).clip(controlShape).clickable(role = Role.Button, onClick = open).padding(start = 10.dp, end = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
) {
    val color = MaterialTheme.colorScheme.primary
    Text(text(R.string.release_calendar), color = color, style = MaterialTheme.typography.labelLarge)
    Icon(Icons.Back, contentDescription = null, Modifier.size(12.dp).rotate(180f), tint = color)
}

/** When the next episodes of what is on one's own list come, day by day. */
internal fun upcoming(week: Map<LocalDate, List<Airing>>, mine: Map<Int, Mine>) =
    week.mapValues { (_, rows) ->
        rows.filter { item ->
            val entry = mine[item.media.id]
            val status = if (entry == null) item.media.userStatus else entry.status
            status != null && status != "DROPPED"
        }
    }.filterValues { it.isNotEmpty() }

@Composable
fun Upcoming(state: AppState) {
    LaunchedEffect(Unit) { if (state.week == null) state.loadWeek() }
    Loaded(state.week, state::loadWeek, waiting = { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Working() } }) { week ->
        val mine = upcoming(week, state.mine)
        if (mine.isEmpty()) return@Loaded Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Text(text(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
            mine.forEach { (date, airing) ->
                item("$date") {
                    val today = date == LocalDate.now()
                    Text(date.format(day), Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp), color = if (today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
                itemsIndexed(airing, { _, it -> "$date ${it.media.id} ${it.episode}" }) { index, it -> AiringLine(it, state::open, Modifier.arrives(index)) }
            }
        }
    }
}

@Composable
private fun AiringLine(airing: Airing, open: Open, modifier: Modifier) {
    val media = airing.media
    val name = "upcoming ${media.id} ${airing.episode}"
    TitleMenu(media, { open(media, name) }) {
        Row(modifier.fillMaxWidth().liftRow().clip(cardShape(10.dp)).clickable(role = Role.Button) { open(media, name) }.padding(8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            AsyncImage(picture(media.cover, 460, 657), null, Modifier.width(38.dp).travels(name).aspectRatio(COVER_RATIO).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(media.userPreferredName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${airing.at.format(hour)}  •  ${text(R.string.episode_n, airing.episode)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
            val left = Duration.between(ZonedDateTime.now(), airing.at).toMillis()
            if (left > 0) {
                val colors = MaterialTheme.colorScheme
                val soon = left < 24 * 60 * 60 * 1000
                Text(
                    countdown(left), Modifier.background(if (soon) colors.primary else colors.secondaryContainer, CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
                    color = if (soon) colors.onPrimary else colors.onSecondaryContainer, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1,
                )
            }
        }
    }
}
