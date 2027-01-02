package ani.dantotsu.desktop

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import ani.dantotsu.media.calendar.CalendarWeek
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.delay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayName = DateTimeFormatter.ofPattern("EEE d")
private val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMMM")

@Composable
fun CalendarPage(state: AppState) = Column(Modifier.fillMaxSize()) {
    PageHeading(text(R.string.release_calendar))
    Loaded(state.week, state::loadWeek, Modifier.weight(1f)) { Week(it, state) }
}

@Composable
internal fun Week(
    week: Map<LocalDate, List<Airing>>, state: AppState,
    initialFilter: Int = PrefManager.getCustomVal("calendarFilter", 0), initialWeek: Boolean = false,
) = Column(Modifier.fillMaxSize()) {
    val days = week.keys.sorted()
    if (days.isEmpty()) return@Column
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(60_000); value = System.currentTimeMillis() }
    }
    val today = LocalDate.now()
    var day by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val initial = days.indexOf(LocalDate.ofEpochDay(day)).takeIf { it >= 0 } ?: days.indexOf(today).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { days.size }
    val chosen = pager.currentPage.coerceIn(days.indices)
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager.settledPage, days) { day = days[pager.settledPage.coerceIn(days.indices)].toEpochDay() }
    var weekView by rememberSaveable { mutableStateOf(initialWeek) }
    var filter by rememberSaveable { mutableIntStateOf(initialFilter.coerceIn(0, 2)) }
    val calm = LocalCalm.current
    val mine = filter == 1 && state.account != null
    val dubbed = filter == 2
    val lists = state.lists[Kind.ANIME]
    val dubs = state.calendarDubs
    LaunchedEffect(mine, dubbed) {
        if (mine && lists == null) state.loadList(Kind.ANIME)
        if (dubbed && dubs == null) state.loadDubs()
    }
    val options = listOf(R.string.all, R.string.calendar_my_list, R.string.calendar_dubbed)
        .filter { it != R.string.calendar_my_list || state.account != null }
    val active = if (mine) 1 else if (dubbed) options.lastIndex else 0
    FlowRow(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pills(options.map { text(it) to null }, active) {
            filter = if (options[it] == R.string.calendar_dubbed) 2 else it
            PrefManager.setCustomVal("calendarFilter", filter)
        }
        Choice(listOf(text(R.string.calendar_day), text(R.string.calendar_week)), if (weekView) 1 else 0, { weekView = it == 1 })
    }
    if ((mine && lists !is Load.Done) || (dubbed && dubs !is Load.Done)) {
        val pending = if (mine) lists else dubs
        if (pending is Load.Failed) Middle { Capsule(text(R.string.retry), true) {
            if (mine) state.loadList(Kind.ANIME) else state.loadDubs()
        } } else Middle { Working() }
        return@Column
    }
    val filtered = when {
        mine -> calendarMine(week, state.mine, (lists as Load.Done).value)
        dubbed -> week.mapValues { (_, rows) -> rows.filter { (dubs as Load.Done).value.contains(it.media) } }
        else -> week
    }
    val empty = text(if (mine || dubbed) R.string.calendar_day_empty_filtered else R.string.calendar_day_empty)
    if (weekView) {
        val weekScroll = rememberScrollState()
        Row(
            Modifier.weight(1f).holdForPages(weekScroll.canScrollBackward).horizontalScroll(weekScroll).padding(start = pageStart, end = pageEnd, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            days.forEach { day ->
                val airing = filtered.getValue(day)
                val isToday = day == today
                Column(
                    Modifier.width(if (isToday) 290.dp else 250.dp).fillMaxHeight()
                        .clip(cardShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isToday) 0.85f else 0.45f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(day.format(dayName), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text("${airing.size}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    }
                    if (airing.isEmpty()) {
                        Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        val list = androidx.compose.foundation.lazy.rememberLazyListState()
                        RefreshScroll(list)
                        LazyColumn(Modifier.weight(1f), list, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                            items(airing, key = { "${it.media.id} ${it.episode}" }) { item ->
                                val name = "week ${item.media.id} ${item.at} ${item.episode}"
                                TitleMenu(item.media, { state.open(item.media, name) }) {
                                    Row(
                                        Modifier.fillMaxWidth().liftRow().clip(cardShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                            .clickable(role = Role.Button) { state.open(item.media, name) }
                                            .padding(8.dp),
                                        Arrangement.spacedBy(10.dp),
                                        Alignment.CenterVertically,
                                    ) {
                                        Small(item.media.cover, 36.dp, 50.dp, cardShape(6.dp), Modifier.travels(name))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(item.media.userPreferredName, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text("${item.at.format(clockTime)} • ${text(R.string.episode_n_short, item.episode)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                        }
                                }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, bottom = 12.dp)) {
            val cell = ((maxWidth - 6.dp * (days.size - 1)) / days.size).coerceIn(52.dp, 96.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                days.forEachIndexed { at, date ->
                    val colors = MaterialTheme.colorScheme
                    val selected = at == chosen
                    val amount = filtered.getValue(date).size
                    val shape = cardShape(14.dp)
                    Column(Modifier.width(cell).then(if (selected) Modifier.clip(shape).background(colors.primaryContainer) else Modifier.systemGlass(14.dp, Modifier.floating(shape)))
                        .selectable(selected, role = Role.Tab) { scope.launch {
                            if (calm) pager.scrollToPage(at) else pager.animateScrollToPage(at)
                        } }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date.format(dayName), style = MaterialTheme.typography.titleSmall,
                            color = if (selected) colors.onPrimaryContainer else if (date == today) colors.primary else colors.onSurface)
                        Text(if (cell >= 84.dp) count(R.plurals.downloads_episode_count, amount) else text(R.string.calendar_day_count, amount), maxLines = 1, style = MaterialTheme.typography.labelSmall,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                    }
                }
            }
        }
        val date = days[chosen]
        LaunchedEffect(date, filtered) { state.artwork = filtered.getValue(date).firstOrNull()?.media?.run { banner ?: cover } }
        val mouse = remember { MutableInteractionSource() }
        val hovered by mouse.collectIsHoveredAsState()
        val density = LocalDensity.current.density
        val chrome = LocalChrome.current
        val hold = hovered && pager.canScrollBackward
        DisposableEffect(hold, chrome) {
            if (hold) chrome?.holdSwipe(true)
            onDispose { if (hold) chrome?.holdSwipe(false) }
        }
        Settles(pager, hovered) { pager.settle(it, density, calm) }
        HorizontalPager(pager, Modifier.weight(1f).hoverable(mouse), verticalAlignment = Alignment.Top) { index ->
            val shown = days[index]
            val rows = filtered[shown].orEmpty().sortedBy { it.at }
            val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            if (index == pager.currentPage) RefreshScroll(grid)
            if (rows.isEmpty()) Middle { Text(empty, style = MaterialTheme.typography.titleMedium) }
            else LazyVerticalGrid(GridCells.Adaptive(310.dp), state = grid, contentPadding = PaddingValues(start = pageStart, end = pageEnd, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fun section(title: String, episodes: List<Airing>) {
                    if (episodes.isEmpty()) return
                    item(span = { GridItemSpan(maxLineSpan) }) { RowsHeading("$title  ${episodes.size}") }
                    itemsIndexed(episodes, key = { _, item -> "${item.media.id} ${item.episode}" }) { _, item ->
                        CalendarEntry(item, state, now, shown == today)
                    }
                }
                if (shown == today) {
                    val split = CalendarWeek.splitToday(rows, now) { CalendarWeek.Slot(it.episode, "", it.at.toInstant().toEpochMilli()) }
                    section(text(R.string.calendar_coming_up), split.comingUp)
                    section(text(R.string.calendar_aired), split.aired)
                } else section(shown.format(fullDay), rows)
            }
        }
    }
}

@Composable
private fun CalendarEntry(item: Airing, state: AppState, now: Long, today: Boolean) {
    val media = item.media
    val colors = MaterialTheme.colorScheme
    val mine = state.mine[media.id] ?: Mine(media)
    val delta = item.at.toInstant().toEpochMilli() - now
    val minutes = (kotlin.math.abs(delta) / 60_000).toInt()
    val time = item.at.format(clockTime)
    val distance = when {
        minutes == 0 -> text(R.string.time_just_now)
        delta < 0 && minutes < 60 -> count(R.plurals.time_minutes_ago, minutes)
        delta < 0 -> count(R.plurals.time_hours_ago, minutes / 60)
        minutes < 60 -> text(R.string.airing_in_minutes, minutes)
        else -> text(R.string.airing_in_hours, minutes / 60)
    }
    val name = "calendar ${media.id} ${item.at} ${item.episode}"
    val mouse = remember { MutableInteractionSource() }
    TitleMenu(media, { state.open(media, name) }) {
        Row(Modifier.fillMaxWidth().lifts(mouse).card(cardShape(14.dp))
            .clickable(mouse, LocalIndication.current, role = Role.Button) { state.open(media, name) }.padding(12.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box {
                Small(media.cover, 64.dp, 90.dp, cardShape(10.dp), Modifier.travels(name))
                CoverScore(mine.score, media.meanScore, Modifier.align(Alignment.BottomEnd))
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(if (today) text(R.string.calendar_time_and_distance, time, distance) else time,
                    style = MaterialTheme.typography.labelLarge, color = if (delta <= 0) colors.onSurfaceVariant else colors.primary)
                Text(media.userPreferredName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(text(R.string.episode_n, item.episode), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (mine.status != null) Text(if (mine.progress > 0) text(R.string.calendar_on_list_seen, mine.progress)
                    else text(R.string.calendar_on_list), style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
        }
    }
}

/** A fresh local deletion takes precedence over stale list and schedule snapshots. */
internal fun calendarMine(week: Map<LocalDate, List<Airing>>, mine: Map<Int, Mine>, lists: Map<String, List<ani.dantotsu.media.Media>>?): Map<LocalDate, List<Airing>> {
    val ids = lists?.values?.flatten()?.mapTo(hashSetOf()) { it.id }
    return week.mapValues { (_, rows) ->
        rows.filter { airing ->
            val entry = mine[airing.media.id]
            if (entry != null) entry.status != null else ids?.contains(airing.media.id) ?: (airing.media.userStatus != null)
        }
    }
}
