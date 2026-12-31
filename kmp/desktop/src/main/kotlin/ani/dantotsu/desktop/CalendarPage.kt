package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dayName = DateTimeFormatter.ofPattern("EEE d")
private val hour = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

@Composable
fun CalendarPage(state: AppState) = Column(Modifier.fillMaxSize()) {
    PageHeading(text(R.string.release_calendar))
    Loaded(state.week, state::loadWeek, Modifier.weight(1f)) { Week(it, state) }
}

@Composable
private fun Week(week: Map<LocalDate, List<Airing>>, state: AppState) = Column(Modifier.fillMaxSize()) {
    val days = week.keys.toList()
    var chosen by rememberSaveable { mutableStateOf(0) }
    val calm = LocalCalm.current
    val quiet = SpanStyle(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), fontWeight = FontWeight.Normal)
    val labels = days.map {
        buildAnnotatedString {
            append(it.format(dayName))
            withStyle(quiet) { append("   ${text(R.string.calendar_day_count, week.getValue(it).size)}") }
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = PAGE_START, end = PAGE_END, top = 12.dp, bottom = 12.dp),
    ) { GlassPicker(labels, chosen, { chosen = it }) }
    LaunchedEffect(chosen) { state.artwork = week.getValue(days[chosen]).firstOrNull()?.media?.run { banner ?: cover } ?: state.artwork }
    AnimatedContent(chosen, Modifier.weight(1f), transitionSpec = { pageChange(targetState.compareTo(initialState), calm) }) { index ->
        val airing = week.getValue(days[index])
        if (airing.isEmpty()) Middle { Text(text(R.string.calendar_day_empty), style = MaterialTheme.typography.titleMedium) }
        else CoverGrid {
            itemsIndexed(airing, key = { _, it -> "${it.media.id} ${it.episode}" }) { order, it ->
                CoverCard(it.media, "day $index ${it.episode}", state::open, Modifier.arrives(order), note = "${it.at.format(hour)}  •  ${text(R.string.episode_n, it.episode)}")
            }
        }
    }
}
