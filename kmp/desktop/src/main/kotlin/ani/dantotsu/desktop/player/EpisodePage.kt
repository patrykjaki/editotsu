package ani.dantotsu.desktop.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.ArrowRow
import ani.dantotsu.desktop.IconText
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.PAGE_END
import ani.dantotsu.desktop.PAGE_TOP
import ani.dantotsu.desktop.arrives
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.floating
import ani.dantotsu.desktop.pageStart
import ani.dantotsu.desktop.picture
import ani.dantotsu.desktop.pictureBelow
import ani.dantotsu.desktop.shortDate
import ani.dantotsu.desktop.systemGlass
import ani.dantotsu.desktop.text
import ani.dantotsu.media.anime.EpisodeSpoilerShield
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.desktop.RefreshArea
import ani.dantotsu.desktop.RefreshScroll
import coil3.compose.AsyncImage

private val SOURCES_WIDTH = 340.dp
private val SIDE_BY_SIDE_FROM = 720.dp

/** Before the video: what the episode is, over its picture, and what it can be played from at the right. In a narrow window that comes below. */
@Composable
internal fun EpisodePage(state: AppState, watching: Watching) {
    val now by watching.titles.state.collectAsState()
    var known by remember(watching.media.id) { mutableStateOf<WatchTitle.Shown?>(null) }
    val episode = remember(now.episodes, watching.key) { stillKnown(now.episodes, watching.key, known) }
    SideEffect { known = episode }
    val seen = state.mine[watching.media.id]?.progress ?: watching.media.userProgress ?: 0
    val hidden = episode != null && EpisodeSpoilerShield.shields(PrefManager.getVal(PrefName.HideEpisodeSpoilers), episode.count, seen)
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.surface)) {
        val wide = maxWidth - pageStart >= SIDE_BY_SIDE_FROM
        Box(Modifier.fillMaxSize()) {
            val address = episode?.picture?.url.takeIf { !hidden } ?: watching.media.banner ?: watching.media.cover
            val below = pictureBelow(address)
            var whole by remember { mutableStateOf(Size.Zero) }
            AsyncImage(
                picture(address, 1900, 1070), null,
                Modifier.fillMaxSize().onGloballyPositioned {
                    if (below == null || whole.isEmpty()) return@onGloballyPositioned
                    val room = Size(it.size.width.toFloat(), it.size.height.toFloat())
                    val scale = maxOf(room.width / whole.width, room.height / whole.height)
                    val drawn = Size(whole.width * scale, whole.height * scale)
                    below.place(it, 0f)
                    below.draw(Offset((room.width - drawn.width) / 2, (room.height - drawn.height) / 2), drawn)
                },
                onSuccess = { whole = it.painter.intrinsicSize.takeIf { size -> size.isSpecified } ?: Size.Zero }, contentScale = ContentScale.Crop,
            )
            // The words stand at the left and below, so the picture is strongest at the top right.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(colors.surface.copy(alpha = 0.92f), colors.surface.copy(alpha = 0.72f), colors.surface.copy(alpha = 0.3f)))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 1f to colors.surface)))
        }
        if (wide) Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // Right above the other episodes; a long story still scrolls.
                Box(Modifier.weight(1f), Alignment.BottomStart) {
                    About(watching, episode, hidden, Modifier.verticalScroll(rememberScrollState()).padding(start = pageStart, end = 32.dp, top = PAGE_TOP + 48.dp, bottom = 24.dp).widthIn(max = 620.dp))
                }
                Others(watching, now.episodes, episode?.key)
            }
            RefreshArea(state, Modifier.padding(top = PAGE_TOP, end = PAGE_END, bottom = PAGE_END).width(SOURCES_WIDTH), card = true) {
                val list = rememberScrollState()
                RefreshScroll(list)
                Sources(watching, Modifier.fillMaxWidth().systemGlass(18.dp, Modifier.floating(cardShape(18.dp))), Modifier.verticalScroll(list))
            }
        } else RefreshArea(state, Modifier.fillMaxSize(), card = true) {
            val list = rememberScrollState()
            RefreshScroll(list)
            Column(Modifier.fillMaxSize().verticalScroll(list).padding(top = PAGE_TOP)) {
                About(watching, episode, hidden, Modifier.padding(start = pageStart, end = PAGE_END, top = 24.dp, bottom = 16.dp))
                Sources(watching, Modifier.padding(start = pageStart - 16.dp, end = PAGE_END - 8.dp, bottom = 24.dp), Modifier)
            }
        }
    }
}

/**
 * The episode with [key]. Another source names it in its own way and tells less about it, and while it is asked there is none at all: then
 * it is the one with the same number, and keeps what was [known] about it.
 */
internal fun stillKnown(episodes: List<WatchTitle.Shown>, key: String, known: WatchTitle.Shown?): WatchTitle.Shown? {
    val found = episodes.find { it.key == key } ?: episodes.find { it.count == known?.count } ?: return known
    if (known == null || known.count != found.count) return found
    val unnamed = found.title == found.number || found.title == text(R.string.episode_n, found.number)
    return found.copy(
        title = if (unnamed) known.title else found.title, story = found.story ?: known.story, picture = found.picture ?: known.picture,
        date = found.date ?: known.date, rating = found.rating ?: known.rating,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun About(watching: Watching, episode: WatchTitle.Shown?, hidden: Boolean, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(12.dp)) {
    val colors = MaterialTheme.colorScheme
    Text(watching.media.userPreferredName, Modifier.arrives(), color = colors.primary, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (episode == null) return@Column
    val number = text(R.string.episode_n, episode.number)
    val named = !hidden && episode.title != episode.number && episode.title != number
    Text(if (named) episode.title else number, Modifier.arrives(1), style = MaterialTheme.typography.headlineLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
    FlowRow(Modifier.arrives(2), Arrangement.spacedBy(20.dp), Arrangement.spacedBy(8.dp)) {
        if (named) IconText(Icons.Episodes, number, color = colors.onSurface)
        episode.date?.let { IconText(Icons.Calendar, shortDate(it), color = colors.onSurface) }
        watching.media.anime?.episodeDuration?.let { IconText(Icons.Time, "$it min", color = colors.onSurface) }
        episode.rating?.let { IconText(Icons.Star, it, color = colors.onSurface) }
        if (episode.filler) IconText(Icons.Info, text(R.string.filler), color = colors.tertiary)
    }
    if (!hidden) episode.story?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.arrives(3), style = MaterialTheme.typography.bodyLarge, maxLines = 8, overflow = TextOverflow.Ellipsis) }
}

/** To another episode without going back. */
@Composable
private fun Others(watching: Watching, episodes: List<WatchTitle.Shown>, shown: String?) {
    if (episodes.size < 2) return
    val row = rememberLazyListState(maxOf(0, episodes.indexOfFirst { it.key == shown }))
    ArrowRow(84.dp, row, fixed = true) {
        items(episodes, { it.key }) { one ->
            val here = one.key == shown
            Column(Modifier.width(150.dp).clip(cardShape(10.dp)).clickable(one.playable && !here, role = Role.Button) { watching.open(one.key) }, Arrangement.spacedBy(6.dp)) {
                AsyncImage(
                    picture(one.picture?.url ?: watching.media.banner ?: watching.media.cover, 300, 170), null,
                    Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(cardShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop,
                )
                Text(text(R.string.episode_n, one.number), Modifier.padding(horizontal = 2.dp), color = if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun Sources(watching: Watching, modifier: Modifier, scroll: Modifier) = Column(modifier) {
    val phase = watching.phase
    // What was pressed needs a moment to start; the list stays there meanwhile.
    val titles by watching.titles.state.collectAsState()
    var list by remember(watching.key, titles.from.source) { mutableStateOf<Phase.Choosing?>(null) }
    (phase as? Phase.Choosing ?: watching.changing)?.let { list = it }
    val filters = rememberSourceListState(watching.media.id)
    watching.outside?.takeIf { watching.goesOnOutside }?.let { PlaysOutside(watching, it) }
    SourceHeader(watching, works = phase == Phase.Starting || (phase as? Phase.Choosing ?: watching.changing)?.more == true, again = watching::relist, filters = filters, phase = list)
    Column(scroll.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
        if (phase is Phase.Failed) Said(phase.message, null, text(R.string.picker_retry), watching::reload)
        else list?.let { SourceList(watching, it, filters) }
    }
}
