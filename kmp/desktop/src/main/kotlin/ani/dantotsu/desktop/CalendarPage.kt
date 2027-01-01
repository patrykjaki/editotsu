package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dayName = DateTimeFormatter.ofPattern("EEE d")
private val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val hour = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

@Composable
fun CalendarPage(state: AppState) = Column(Modifier.fillMaxSize()) {
    PageHeading(text(R.string.release_calendar))
    Loaded(state.week, state::loadWeek, Modifier.weight(1f)) { Week(it, state) }
}

@Composable
private fun Week(week: Map<LocalDate, List<Airing>>, state: AppState) = Column(Modifier.fillMaxSize()) {
    val days = week.keys.toList()
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    var weekView by rememberSaveable { mutableStateOf(false) }
    var onlyMine by rememberSaveable { mutableStateOf(false) }
    val calm = LocalCalm.current
    val filtered = remember(week, onlyMine, state.mine.size) {
        if (!onlyMine) week
        else week.mapValues { (_, list) -> list.filter { state.mine[it.media.id]?.status != null || it.media.userStatus != null } }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 4.dp, bottom = 12.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(
            if (weekView) "${days.first().format(dayName)} – ${days.last().format(dayName)}"
            else "${days[chosen].format(fullDay)}  •  ${count(R.plurals.watch_order_episodes, filtered.getValue(days[chosen]).size)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.account != null) {
                FilterChip(selected = onlyMine, onClick = { onlyMine = !onlyMine }, label = { Text("My list") })
            }
            Choice(listOf("Day", "Week"), if (weekView) 1 else 0, { weekView = it == 1 })
        }
    }
    if (weekView) {
        val today = LocalDate.now()
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = pageStart, end = pageEnd, bottom = 16.dp),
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
                        Text(text(R.string.calendar_day_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                            items(airing, key = { "${it.media.id} ${it.episode}" }) { item ->
                                Row(
                                    Modifier.fillMaxWidth().clip(cardShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                                        .clickable(role = Role.Button) { state.open(item.media, "week ${day.dayOfYear} ${item.episode}") }
                                        .padding(8.dp),
                                    Arrangement.spacedBy(10.dp),
                                    Alignment.CenterVertically,
                                ) {
                                    Small(item.media.cover, 36.dp, 50.dp, cardShape(6.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(item.media.userPreferredName, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${item.at.format(hour)} • ${text(R.string.episode_n_short, item.episode)}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Choice(days.map { it.format(dayName) }, chosen, { chosen = it }, Modifier.padding(start = pageStart, end = pageEnd, bottom = 12.dp))
        LaunchedEffect(chosen) { state.artwork = filtered.getValue(days[chosen]).firstOrNull()?.media?.run { banner ?: cover } ?: state.artwork }
        AnimatedContent(chosen, Modifier.weight(1f), transitionSpec = { pageChange(targetState.compareTo(initialState), calm) }) { index ->
            val airing = filtered.getValue(days[index])
            if (airing.isEmpty()) Middle { Text(text(R.string.calendar_day_empty), style = MaterialTheme.typography.titleMedium) }
            else CoverGrid {
                itemsIndexed(airing, key = { _, it -> "${it.media.id} ${it.episode}" }) { order, it ->
                    CoverCard(it.media, "day $index ${it.episode}", state::open, Modifier.arrives(order), note = Note(null, "${it.at.format(hour)} • ${text(R.string.episode_n_short, it.episode)}"))
                }
            }
        }
    }
}
