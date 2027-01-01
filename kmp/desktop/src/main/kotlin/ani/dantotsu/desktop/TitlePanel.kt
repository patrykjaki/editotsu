package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaInfoFormatter
import ani.dantotsu.media.WatchOrder
import ani.dantotsu.media.WatchOrderItem
import ani.dantotsu.media.WatchOrderRow
import ani.dantotsu.media.otherTitles
import ani.dantotsu.media.rankingWords
import ani.dantotsu.media.spoilerChipRevealed
import ani.dantotsu.media.watchOrderCompleted
import ani.dantotsu.media.watchOrderEpisodeCount
import ani.dantotsu.media.watchOrderLabel
import ani.dantotsu.media.watchOrderMeta
import ani.dantotsu.media.watchOrderRows
import ani.dantotsu.media.watchOrderShortNames
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage

/** What there is to know about a title, and for an anime where it stands in its series. */
@Composable
fun TitlePanel(media: Media?, state: AppState) {
    if (media == null) return Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Working() }
    if (media.anime != null && state.showsOrder(media)) Orders(media, state) else TitleFacts(media, state)
}

/** What the panel of an anime shows, in the place of its name. */
@Composable
fun TitlePanelViews(media: Media, state: AppState) =
    Pills(listOf(R.string.details, R.string.watch_order).map { text(it) to null }, if (state.showsOrder(media)) 1 else 0, Modifier.offset(x = (-8).dp)) { state.ordersInPanel = it == 1 }

@Composable
private fun TitleFacts(media: Media, state: AppState) {
    val browser = LocalUriHandler.current
    val kind = if (media.manga != null) Kind.MANGA else Kind.ANIME
    val anime = media.anime
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("numbers") { Numbers(media) }
        item("facts") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Format, studio, length and year are under the title already.
                Fact(R.string.source, MediaInfoFormatter.formatMediaLabel(media.source))
                val producers = anime?.producers.orEmpty().filter { it.id != "null" && it.id != anime?.mainStudio?.id && it.name.isNotBlank() }
                Fact(R.string.producers, producers.map { Pair(it.name) { state.open(it) } })
                Fact(R.string.author, listOfNotNull(anime?.author ?: media.manga?.author).filter { !it.name.isNullOrBlank() }.map { Pair(it.name.orEmpty()) { state.open(it) } })
                Fact(R.string.info_total_runtime, MediaInfoFormatter.formatTotalRuntime(anime?.episodeDuration, anime?.totalEpisodes, media.status == text(R.string.status_finished)))
                Fact(R.string.season, MediaInfoFormatter.formatSeason(anime?.season, anime?.seasonYear))
                Fact(R.string.start_date, MediaInfoFormatter.formatFuzzyDate(media.startDate))
                Fact(R.string.end_date, MediaInfoFormatter.formatFuzzyDate(media.endDate))
            }
        }
        val ranks = media.rankings.orEmpty()
        if (ranks.isNotEmpty()) item("rankings") {
            Part(R.string.rankings) { Options(ranks, { false }) { rank -> Mark("#${rank.rank} ${rankingWords(rank)}", wanted = false, unwanted = false) { state.openRanking(rank, kind) } } }
        }
        val titles = otherTitles(media).sortedBy { it.kind == R.string.title_kind_alternative }
        if (titles.isNotEmpty()) item("titles") { Part(R.string.other_titles) { OtherTitles(titles.map { it.name to text(it.kind) }) } }
        if (media.tags.isNotEmpty()) item("tags") { Part(R.string.tags) { Tags(media) { state.openTag(it, kind) } } }
        val links = media.externalLinks.orEmpty().filter { it.url != null }
        if (links.isNotEmpty()) item("links") {
            Part(R.string.external_links) { Options(links, { false }) { link -> Mark(link.site, wanted = false, unwanted = false) { link.url?.let(browser::openUri) } } }
        }
    }
}

/** The phone's card with the numbers of a title, two and two as the panel is narrow. */
@Composable
private fun Numbers(media: Media) {
    val anime = media.anime
    val shown = listOfNotNull(
        MediaInfoFormatter.formatScore(media.meanScore)?.let { Triple(Icons.Star, it, R.string.score) },
        if (anime != null) MediaInfoFormatter.formatCompactDuration(anime.episodeDuration)?.let { Triple(Icons.Time, it, if (anime.totalEpisodes == 1) R.string.info_stat_runtime else R.string.info_stat_per_episode) }
        else media.manga?.totalVolumes?.takeIf { it > 0 }?.let { Triple(Icons.Manga, "$it", R.string.info_stat_volumes) },
        MediaInfoFormatter.formatPopularity(media.popularity, media.popularityIsRank)?.let { Triple(Icons.Person, it, if (media.popularityIsRank) R.string.rank else R.string.popularity) },
        MediaInfoFormatter.formatFavourites(media.favourites)?.let { Triple(Icons.Heart, it, R.string.favourites) },
    )
    if (shown.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 4.dp).fillMaxWidth().background(colors.surfaceContainerHigh, cardShape(16.dp)).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        shown.chunked(2).forEach { two ->
            Row {
                two.forEach { (icon, number, name) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(number, color = if (icon == Icons.Star) colors.primary else colors.onSurface, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        IconText(icon, text(name), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Part(name: Int, content: @Composable () -> Unit) = Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
    Text(text(name), style = MaterialTheme.typography.titleSmall)
    content()
}

/** Nothing without a [value]. */
@Composable
private fun Fact(name: Int, value: String?) {
    if (!value.isNullOrBlank()) FactRow(name) { Text(value.trim(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End) }
}

/** Names that lead to their pages, in the theme's colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fact(name: Int, links: List<Pair<String, () -> Unit>>) {
    if (links.isNotEmpty()) FactRow(name) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            links.forEach { (to, open) ->
                Text(to, Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = open), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
private fun FactRow(name: Int, value: @Composable () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(text(name), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Box(Modifier.weight(1f), Alignment.CenterEnd) { value() }
}

private const val TITLES_SHOWN = 3

/** A press copies the name. */
@Composable
private fun OtherTitles(titles: List<Pair<String, String>>) {
    var all by remember(titles) { mutableStateOf(false) }
    Column {
        titles.take(if (all) titles.size else TITLES_SHOWN).forEach { (name, kind) ->
            Column(Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { windowSystem.copy(name) }.padding(vertical = 5.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium)
                Text(kind, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (titles.size > TITLES_SHOWN) Press(text(if (all) R.string.theme_show_less else R.string.show_more)) { all = !all }
    }
}

@Composable
private fun Press(words: String, press: () -> Unit) = Text(
    words, Modifier.clip(controlShape).clickable(role = Role.Button, onClick = press).padding(vertical = 6.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
)

/** One that gives the story away says so until it is pressed. */
@Composable
private fun Tags(media: Media, open: (String) -> Unit) {
    val hide = remember { PrefManager.getVal<Boolean>(PrefName.HideSpoilerTags) }
    var shown by remember(media.id) { mutableStateOf(emptySet<Int>()) }
    val spoilers = media.tags.indices.filter { !spoilerChipRevealed(hide, media.tagsIsSpoiler.getOrNull(it) == true) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Options(media.tags.indices.toList(), { false }) { index ->
            val masked = index in spoilers && index !in shown
            Mark(if (masked) text(R.string.spoiler_tag_placeholder) else media.tags[index], wanted = false, unwanted = false) {
                if (masked) shown += index else open(media.tags[index].substringBeforeLast(" "))
            }
        }
        val hidden = spoilers.size - shown.size
        if (spoilers.isNotEmpty()) Press(if (hidden > 0) count(R.plurals.tags_show_spoilers, hidden) else text(R.string.tags_hide_spoilers)) { shown = if (hidden > 0) spoilers.toSet() else emptySet() }
    }
}

@Composable
private fun Orders(media: Media, state: AppState) {
    LaunchedEffect(media.id) { if (state.watchOrders[media.id].let { it == null || it is Load.Failed }) state.loadWatchOrder(media) }
    Loaded(state.watchOrders[media.id], { state.loadWatchOrder(media) }, waiting = { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Working() } }) { orders ->
        if (orders.isEmpty()) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Text(text(R.string.no_watch_order_found), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Order(orders, state)
    }
}

/** A numbered entry with what can be skipped after it. Without one only where an order begins with something to skip. */
private class Step(val main: WatchOrderRow?, val extras: List<WatchOrderRow>)

private fun steps(rows: List<WatchOrderRow>): List<Step> {
    val starts = (listOf(0) + rows.indices.filter { !rows[it].optional }).distinct()
    return starts.mapIndexed { index, start ->
        val own = rows.subList(start, starts.getOrElse(index + 1) { rows.size })
        Step(own.first().takeIf { !it.optional }, own.filter { it.optional })
    }
}

@Composable
private fun Order(orders: List<WatchOrder>, state: AppState) {
    var chosen by remember(orders) { mutableIntStateOf(0) }
    val items = orders[chosen].items
    val steps = remember(items) { steps(watchOrderRows(items, hideOptional = false)) }
    val names = remember(items) { items.zip(watchOrderShortNames(items.map { it.name })).toMap() }
    val here = steps.indexOfFirst { it.main?.item?.isCurrent == true }
    // While the one on the page isn't finished, that is the next one.
    val next = steps.indexOfFirst { it.main != null && !watchOrderCompleted(it.main.item.listStatus) }.takeIf { it > here && here >= 0 && watchOrderCompleted(steps[here].main?.item?.listStatus) }
    val list = rememberLazyListState()
    // The title before it stays in sight, as that is what one may have missed.
    LaunchedEffect(items) { if (here > 1) list.scrollToItem(here - 1) }
    Column(Modifier.fillMaxSize()) {
        if (orders.size > 1) Picker(orders.map { it.name }, chosen, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) { chosen = it }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 10.dp, top = 4.dp, end = 10.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(steps, { index, it -> "$chosen $index" }) { index, step -> StepCard(step, names, index == next, Modifier.arrives(index), state) }
        }
    }
}

/** The phone's card, with its number on the cover as there is no room for a line beside it. What can be skipped is folded away under it. */
@Composable
private fun StepCard(step: Step, names: Map<WatchOrderItem, String>, next: Boolean, modifier: Modifier, state: AppState) {
    val colors = MaterialTheme.colorScheme
    val current = step.main?.item?.isCurrent == true
    var open by rememberSaveable { mutableStateOf(false) }
    val mouse = remember { MutableInteractionSource() }
    val held by mouse.collectIsPressedAsState()
    val corner by animateDpAsState(if (held) 24.dp else 16.dp, moving())
    Column(modifier.fillMaxWidth().clip(cardShape(corner)).background(if (current) colors.secondaryContainer else colors.surfaceContainerHigh)) {
        step.main?.let { row ->
            Entry(row, names, next, 56.dp, MaterialTheme.typography.titleSmall, Modifier.clickable(mouse, LocalIndication.current, enabled = !current, role = Role.Button) { state.openStop(row.item) }.padding(10.dp))
        }
        if (step.extras.isEmpty()) return@Column
        val front = if (current) colors.onSecondaryContainer else colors.onSurfaceVariant
        val turn by animateFloatAsState(if (open) 180f else 0f, moving())
        Row(Modifier.fillMaxWidth().height(36.dp).clickable(role = Role.Button) { open = !open }.padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(text(R.string.watch_order_optional), color = front, style = MaterialTheme.typography.labelMedium)
            Text("${step.extras.size}", Modifier.weight(1f), color = front.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Down, contentDescription = null, Modifier.size(18.dp).rotate(turn), tint = front)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(bottom = 4.dp)) {
                step.extras.forEach { row -> Entry(row, names, false, 40.dp, MaterialTheme.typography.bodyMedium, Modifier.clickable(role = Role.Button) { state.openStop(row.item) }.padding(horizontal = 10.dp, vertical = 6.dp)) }
            }
        }
    }
}

@Composable
private fun Entry(row: WatchOrderRow, names: Map<WatchOrderItem, String>, next: Boolean, cover: Dp, title: TextStyle, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val item = row.item
    val seen = watchOrderCompleted(item.listStatus)
    val (front, quiet) = if (item.isCurrent) colors.onSecondaryContainer.let { it to it.copy(alpha = 0.8f) } else (if (row.optional) colors.onSurfaceVariant else colors.onSurface) to colors.onSurfaceVariant
    Row(modifier.fillMaxWidth().alpha(if (seen && !item.isCurrent) 0.55f else 1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box {
            AsyncImage(
                picture(item.image, 230, 328), null,
                Modifier.width(cover).aspectRatio(COVER_RATIO).clip(RoundedCornerShape(if (row.optional) 8.dp else 10.dp)).background(colors.surfaceContainerHighest), contentScale = ContentScale.Crop,
            )
            row.number?.let {
                Box(Modifier.padding(4.dp).height(20.dp).widthIn(min = 20.dp).background(if (item.isCurrent || next) colors.primary else Color.Black.copy(alpha = 0.72f), CircleShape).padding(horizontal = 5.dp), Alignment.Center) {
                    Text("$it", color = if (item.isCurrent || next) colors.onPrimary else Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            val label = watchOrderLabel(row) { id, with -> text(id, *with) }.ifEmpty { if (next) text(R.string.up_next) else "" }
            if (label.isNotEmpty()) IconText(Icons.Check.takeIf { seen }, label, color = if (item.isCurrent || row.optional || seen) quiet else colors.primary, style = MaterialTheme.typography.labelMedium)
            Text(names[item] ?: item.name, color = front, style = title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // One that isn't out says its date in the label.
            val episodes = watchOrderEpisodeCount(item.episodes)
            fun about(episodes: String?) = watchOrderMeta(item.mediaType, if (item.upcoming) "" else item.airDate, episodes)
            val whole = about(episodes?.let { count(R.plurals.watch_order_episodes, it) })
            val small = MaterialTheme.typography.bodySmall
            val letters = rememberTextMeasurer()
            // "28 ep" only where the whole word has no room.
            if (whole.isNotEmpty()) BoxWithConstraints {
                val fits = remember(whole, small, constraints) { letters.measure(whole, small, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth }
                Text(if (fits) whole else about(episodes?.let { text(R.string.cover_out_episodes, it) }), color = quiet, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
