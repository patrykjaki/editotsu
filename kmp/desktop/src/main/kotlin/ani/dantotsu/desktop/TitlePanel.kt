package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.Media
import ani.dantotsu.media.InfoSection
import ani.dantotsu.media.MediaInfoFormatter
import ani.dantotsu.media.WatchOrder
import ani.dantotsu.media.WatchOrderItem
import ani.dantotsu.media.WatchOrderRow
import ani.dantotsu.media.mangaupdates.AdaptationSeasons
import ani.dantotsu.media.mangaupdates.MangaAnimeUtil
import ani.dantotsu.media.otherTitles
import ani.dantotsu.media.rankingWords
import ani.dantotsu.media.spoilerChipRevealed
import ani.dantotsu.media.watchOrderCompleted
import ani.dantotsu.media.watchOrderEpisodeCount
import ani.dantotsu.media.watchOrderLabel
import ani.dantotsu.media.watchOrderMeta
import ani.dantotsu.media.watchOrderRows
import ani.dantotsu.media.watchOrderShortNames
import ani.dantotsu.profile.User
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
    Pills(listOf(R.string.details, R.string.watch_order).map { text(it) to null }, if (state.showsOrder(media)) 1 else 0, Modifier.offset(x = (-8).dp).systemGlass(16.dp, Modifier)) { state.ordersInPanel = it == 1 }

/** Under each other with much air and no boxes: the title's artwork is what stands out on this page. */
@Composable
private fun TitleFacts(media: Media, state: AppState) {
    val browser = LocalUriHandler.current
    val kind = if (media.manga != null) Kind.MANGA else Kind.ANIME
    val anime = media.anime
    LaunchedEffect(media.id, state.titleParts) {
        if (media.manga != null && InfoSection.ADAPTATION in state.titleParts && state.adaptations[media.id] == null) {
            state.loadAdaptation(media)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = EDGE, top = 8.dp, end = EDGE, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item("facts") {
            val author = (anime?.author ?: media.manga?.author)?.takeIf { !it.name.isNullOrBlank() }
            // Score, format, studio and length are under the title already.
            val facts = listOfNotNull(
                fact(if (media.popularityIsRank) R.string.rank else R.string.popularity, MediaInfoFormatter.formatPopularity(media.popularity, media.popularityIsRank), strong = true),
                fact(R.string.favourites, MediaInfoFormatter.formatFavourites(media.favourites), strong = true),
                fact(R.string.season, MediaInfoFormatter.formatSeason(anime?.season, anime?.seasonYear)),
                fact(R.string.source, MediaInfoFormatter.formatMediaLabel(media.source)),
                fact(R.string.start_date, MediaInfoFormatter.formatFuzzyDate(media.startDate)),
                fact(R.string.end_date, MediaInfoFormatter.formatFuzzyDate(media.endDate)),
                fact(R.string.info_total_runtime, MediaInfoFormatter.formatTotalRuntime(anime?.episodeDuration, anime?.totalEpisodes, media.status == text(R.string.status_finished))),
                fact(R.string.info_stat_volumes, media.manga?.totalVolumes?.takeIf { it > 0 }?.toString()),
                author?.let { fact(R.string.author, it.name) { state.open(it) } },
            )
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                facts.chunked(2).forEach { two ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        two.forEach { FactCell(it, Modifier.weight(1f)) }
                        if (two.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        val producers = anime?.producers.orEmpty().filter { it.id != "null" && it.id != anime?.mainStudio?.id && it.name.isNotBlank() }
        if (producers.isNotEmpty()) item("producers") {
            Part(R.string.producers) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    producers.forEachIndexed { index, studio ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Link(studio.name) { state.open(studio) }
                            if (index < producers.lastIndex) Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
        state.titleParts.forEach { part ->
            when (part) {
                InfoSection.ADAPTATION -> {
                    val adaptation = (state.adaptations[media.id] as? Load.Done)?.value
                    if (media.manga != null && adaptation != null && adaptation.hasAdaptation) item("adaptation") {
                        Part(R.string.anime_adaptation) { AdaptationNotes(adaptation) }
                    }
                }
                InfoSection.FOLLOWING -> {
                    val base = media.users.orEmpty()
                    if (base.isNotEmpty() && state.account != null) item("following") {
                        val users = remember(base, state.mine[media.id], state.account, media.id) {
                            val list = ArrayList(base)
                            val mine = state.mine[media.id]
                            val myStatus = mine?.status ?: media.userStatus
                            val myId = Anilist.userid
                            if (myId != null && myStatus != null) {
                                list.add(
                                    0,
                                    User(
                                        id = myId,
                                        name = text(R.string.you),
                                        pfp = state.account?.picture ?: Anilist.avatar,
                                        banner = "",
                                        status = myStatus,
                                        score = (mine?.score ?: media.userScore).toFloat(),
                                        progress = mine?.progress ?: media.userProgress,
                                        totalEpisodes = media.anime?.totalEpisodes ?: media.manga?.totalChapters,
                                        nextAiringEpisode = media.anime?.nextAiringEpisode,
                                    ),
                                )
                            }
                            list
                        }
                        Part(R.string.following) {
                            Folded(users) { user -> FollowerRow(user, media, state) }
                        }
                    }
                }
                InfoSection.RANKINGS -> {
                    val ranks = media.rankings.orEmpty()
                    if (ranks.isNotEmpty()) item("rankings") {
                        Part(R.string.rankings) {
                            Folded(ranks) { rank ->
                                Row(Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { state.openRanking(rank, kind) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("#${rank.rank}", Modifier.widthIn(min = 56.dp).padding(end = 8.dp).alignByBaseline(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                                    Text(rankingWords(rank), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                InfoSection.OTHER_TITLES -> {
                    val titles = otherTitles(media).sortedBy { it.kind == R.string.title_kind_alternative }
                    // A press copies the name.
                    if (titles.isNotEmpty()) item("titles") {
                        Part(R.string.other_titles) {
                            Folded(titles) {
                                Column(Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { windowSystem.copy(it.name) }.padding(vertical = 4.dp)) {
                                    Text(it.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(text(it.kind), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                InfoSection.TAGS -> {
                    if (media.tags.isNotEmpty()) item("tags") { Part(R.string.tags) { Tags(media) { state.openTag(it, kind) } } }
                }
                InfoSection.LINKS -> {
                    val links = media.externalLinks.orEmpty().filter { it.url != null }
                    if (links.isNotEmpty()) item("links") {
                        Part(R.string.external_links) { Options(links, { false }) { link -> Mark(link.site, wanted = false, unwanted = false) { link.url?.let(browser::openUri) } } }
                    }
                }
                else -> Unit
            }
        }
        item("edit") {
            var edits by remember { mutableStateOf(false) }
            Press(text(R.string.edit_sections)) { edits = true }
            if (edits) TitlePartsSheet(state) { edits = false }
        }
    }
}

private val EDGE = 20.dp

/** "Vol 1–7 · Ch 1–58", "Ch 126 onward", or whatever part of that is known. */
private fun adaptationSpan(season: AdaptationSeasons.Season): String {
    fun range(from: String?, to: String?): String? = when {
        from != null && to != null && from != to -> "$from\u2013$to"
        else -> from ?: to
    }
    val vol = range(season.start?.volume, season.end?.volume)?.let { text(R.string.adaptation_volume, it) }
    val ch = range(season.start?.chapter, season.end?.chapter)?.let { text(R.string.adaptation_chapter, it) }
    val span = listOfNotNull(vol, ch).joinToString(" · ")
    return if (season.ongoing && span.isNotEmpty()) text(R.string.adaptation_onward, span) else span
}

@Composable
private fun AdaptationNotes(adaptation: MangaAnimeUtil.AnimeAdaptation) {
    val seasons = remember(adaptation) { AdaptationSeasons.parse(adaptation.animeStart, adaptation.animeEnd) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (AdaptationSeasons.unreadable(seasons)) {
            adaptation.animeStart?.takeIf { it.isNotBlank() }?.let { AdaptationRow(text(R.string.adaptation_start), it) }
            adaptation.animeEnd?.takeIf { it.isNotBlank() }?.let { AdaptationRow(text(R.string.adaptation_end), it) }
        } else {
            seasons.forEach { season ->
                val seasonLabel = season.label
                val label = when {
                    seasonLabel == null -> text(R.string.adaptation_anime)
                    seasonLabel.all(Char::isDigit) -> text(R.string.adaptation_season, seasonLabel)
                    else -> seasonLabel
                }
                adaptationSpan(season).takeIf { it.isNotEmpty() }?.let { AdaptationRow(label, it) }
            }
            AdaptationSeasons.readFrom(seasons)?.let {
                AdaptationRow(text(R.string.adaptation_read_from), text(R.string.adaptation_chapter, it), accent = true)
            }
        }
    }
}

@Composable
private fun AdaptationRow(label: String, value: String, accent: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { windowSystem.copy(value) }.padding(vertical = 2.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(label, Modifier.padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun FollowerRow(user: User, media: Media, state: AppState) {
    val colors = MaterialTheme.colorScheme
    val score = (user.score ?: 0f) / 10.0
    Row(
        Modifier.fillMaxWidth().clip(cardShape(10.dp)).clickable(role = Role.Button) { state.openProfile(user.id, user.name, user.pfp) }.padding(vertical = 6.dp, horizontal = 4.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        if (user.pfp != null) {
            Small(user.pfp, 36.dp, 36.dp, CircleShape)
        } else {
            Box(Modifier.size(36.dp).clip(CircleShape).background(colors.surfaceContainerHighest), Alignment.Center) {
                Icon(Icons.Person, contentDescription = null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(user.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            user.status?.takeIf { it.isNotBlank() }?.let { raw ->
                Text(statusName(raw, media), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${user.progress ?: 0} / ${user.totalEpisodes ?: "~"}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            if (score > 0.0) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Star, contentDescription = null, Modifier.size(13.dp), tint = colors.primary)
                    Text("%.1f".format(score), color = colors.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private class Fact(val name: Int, val value: String, val strong: Boolean, val open: (() -> Unit)?)

private fun fact(name: Int, value: String?, strong: Boolean = false, open: (() -> Unit)? = null) = value?.trim()?.takeIf { it.isNotEmpty() }?.let { Fact(name, it, strong, open) }

@Composable
private fun FactCell(fact: Fact, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(1.dp)) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Text(text(fact.name), color = colors.onSurfaceVariant, style = type.labelMedium)
    when {
        fact.open != null -> Link(fact.value, fact.open)
        fact.strong -> Text(fact.value, style = type.titleLarge, maxLines = 1)
        else -> Text(fact.value, style = type.titleSmall)
    }
}

/** A name that leads to its page, in the theme's colour. */
@Composable
private fun Link(name: String, open: () -> Unit) =
    Text(name, Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = open), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Part(name: Int, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(text(name), style = MaterialTheme.typography.titleMedium)
    content()
}

private const val SHOWN = 3

/** The first ones, and the others when asked for. */
@Composable
private fun <T> Folded(all: List<T>, row: @Composable (T) -> Unit) {
    var whole by remember(all) { mutableStateOf(false) }
    Column {
        all.take(if (whole) all.size else SHOWN).forEach { row(it) }
        if (all.size > SHOWN) Press(text(if (whole) R.string.theme_show_less else R.string.show_more)) { whole = !whole }
    }
}

@Composable
fun Press(words: String, press: () -> Unit) = Text(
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
    val open = state.panel.isOpen(PanelOf.TITLE)
    // Only ask while the Watch order tab is actually visible, and never silently retry a failure on recomposition.
    LaunchedEffect(media.id, open) { if (open && state.watchOrders[media.id] == null) state.loadWatchOrder(media) }
    Loaded(state.watchOrders[media.id], { state.loadWatchOrder(media) }, place = { InPanel(it) }) { orders ->
        if (orders.isEmpty()) InPanel { Text(text(R.string.no_watch_order_found), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Order(orders, state)
    }
}

/** A numbered entry with what can be skipped after it. Without one only where an order begins with something to skip. */
private class Step(val main: WatchOrderRow?, val extras: List<WatchOrderRow>) {
    val seen = main != null && watchOrderCompleted(main.item.listStatus)
}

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
        if (orders.size > 1) Picker(orders.map { it.name }, chosen, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp)) { chosen = it }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 8.dp, top = 4.dp, end = 10.dp, bottom = 24.dp)) {
            itemsIndexed(steps, { index, it -> "$chosen $index" }) { index, step ->
                Stop(step, names, index == next, steps.getOrNull(index - 1)?.seen, index < steps.lastIndex, Modifier.arrives(index), state)
            }
        }
    }
}

private val RAIL = 34.dp
private val COVER = 52.dp

/** One stop on the phone's line, without its card. The line has the theme's colour as far as one has seen it; [above] says that of the stop before, if there is one. What can be skipped is folded away under it. */
@Composable
private fun Stop(step: Step, names: Map<WatchOrderItem, String>, next: Boolean, above: Boolean?, below: Boolean, modifier: Modifier, state: AppState) {
    val colors = MaterialTheme.colorScheme
    val row = step.main
    val current = row?.item?.isCurrent == true
    val seen = step.seen
    var open by rememberSaveable { mutableStateOf(false) }
    val quiet = colors.outlineVariant
    val seenLine = colors.primary
    val entry = COVER / COVER_RATIO + 20.dp
    Column(
        modifier.fillMaxWidth().drawBehind {
            val x = RAIL.toPx() / 2
            val middle = if (row == null) 0f else entry.toPx() / 2
            val wide = 2.dp.toPx()
            if (above != null && row != null) drawLine(if (above) seenLine else quiet, Offset(x, 0f), Offset(x, middle), wide)
            if (below) drawLine(if (seen) seenLine else quiet, Offset(x, middle), Offset(x, size.height), wide)
        },
    ) {
        if (row != null) Row(Modifier.height(entry), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(RAIL), Alignment.Center) {
                val marked = current || next
                // Seen ones are filled as well, but only the one on the page and the next one are loud.
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(colors.surface).background(if (marked) colors.primary else if (seen) colors.secondaryContainer else colors.surfaceContainerHighest),
                    Alignment.Center,
                ) {
                    Text("${row.number ?: ""}", color = if (marked) colors.onPrimary else if (seen) colors.onSecondaryContainer else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
            val back = if (!current) Color.Transparent else if (systemContrast != null) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0.55f)
            OnFilled(current) {
                Entry(
                    state, row, names, next, COVER, MaterialTheme.typography.titleSmall,
                    Modifier.fillMaxHeight().clip(cardShape(16.dp)).background(back).clickable(enabled = !current, role = Role.Button) { state.openStop(row.item) }.padding(horizontal = 8.dp),
                )
            }
        }
        if (step.extras.isEmpty()) return@Column
        val turn by animateFloatAsState(if (open) 180f else 0f, moving())
        Row(
            Modifier.padding(start = RAIL + 4.dp).clip(controlShape).clickable(role = Role.Button) { open = !open }.padding(horizontal = 4.dp, vertical = 5.dp),
            Arrangement.spacedBy(5.dp), Alignment.CenterVertically,
        ) {
            Text("${text(R.string.watch_order_optional)}  ${step.extras.size}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Down, contentDescription = null, Modifier.size(16.dp).rotate(turn), tint = colors.onSurfaceVariant)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = RAIL, bottom = 4.dp)) {
                step.extras.forEach { extra -> Entry(state, extra, names, false, 36.dp, MaterialTheme.typography.bodyMedium, Modifier.clip(cardShape(12.dp)).clickable(role = Role.Button) { state.openStop(extra.item) }.padding(horizontal = 8.dp, vertical = 5.dp)) }
            }
        }
    }
}

@Composable
private fun Entry(state: AppState, row: WatchOrderRow, names: Map<WatchOrderItem, String>, next: Boolean, cover: Dp, title: TextStyle, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val item = row.item
    val seen = watchOrderCompleted(item.listStatus)
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val id = item.anilistId.trim().toIntOrNull()?.takeIf { it > 0 && !item.isCurrent }
        if (id != null) {
            LinkedCover((state.details[id] as? Load.Done)?.value, names[item] ?: item.name, item.image,
                "order $id", cover, cover / COVER_RATIO) { state.openStop(item) }
        } else AsyncImage(
            picture(item.image, 230, 328), null,
            Modifier.width(cover).aspectRatio(COVER_RATIO).clip(RoundedCornerShape(if (row.optional) 8.dp else 12.dp)).background(colors.surfaceContainerHighest), contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            val label = watchOrderLabel(row) { id, with -> text(id, *with) }.ifEmpty { if (next) text(R.string.up_next) else "" }
            if (label.isNotEmpty()) Text(label, color = if (item.isCurrent || next || !seen && !row.optional) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(names[item] ?: item.name, color = if (row.optional) colors.onSurfaceVariant else colors.onSurface, style = title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // One that isn't out says its date in the label.
            val episodes = watchOrderEpisodeCount(item.episodes)
            fun about(episodes: String?) = watchOrderMeta(item.mediaType, if (item.upcoming) "" else item.airDate, episodes)
            val whole = about(episodes?.let { count(R.plurals.watch_order_episodes, it) })
            val small = MaterialTheme.typography.bodySmall
            val letters = rememberTextMeasurer()
            // "28 ep" only where the whole word has no room.
            if (whole.isNotEmpty()) BoxWithConstraints {
                val fits = remember(whole, small, constraints) { letters.measure(whole, small, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth }
                Text(if (fits) whole else about(episodes?.let { text(R.string.cover_out_episodes, it) }), color = colors.onSurfaceVariant, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
