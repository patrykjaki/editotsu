package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.SourceSearch
import ani.dantotsu.media.SourcedTitle
import ani.dantotsu.notifications.DesktopAlerts
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a title's [amount] episodes or chapters come from, and what to do when it is the wrong one. [choices] and [buttons] are what only one of the two has. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceBar(
    titles: SourcedTitle<*>,
    now: SourceChoice,
    app: AppState,
    amount: Int,
    choices: @Composable () -> Unit = {},
    subscribable: Boolean = false,
    latest: Float = 0f,
    buttons: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    var correcting by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = pageStart, end = pageEnd, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (now.sources.isEmpty()) {
                Text(text(R.string.no_extensions_yet).replace('\n', ' '), Modifier.padding(end = 8.dp), color = colors.onSurfaceVariant)
                Capsule(text(R.string.extensions), true, colors.primary, colors.onPrimary, Icons.Extension) { app.openSettings(Part.EXTENSIONS) }
            } else {
                Picker(now.sources, now.source, choose = titles::chooseSource)
                if (now.languages.size > 1) Picker(now.languages, now.language, choose = titles::chooseLanguage)
                choices()
                if (now.search != SourceSearch.RUNNING) Capsule(text(R.string.wrong), true) { correcting = true }
                Round(Icons.Refresh, text(R.string.refresh)) { titles.load(again = true) }
                val sourceName = now.sources.getOrNull(now.source)
                if (subscribable && sourceName != null && now.search != SourceSearch.RUNNING) {
                    val version = app.subscriptionsVersion
                    val subscribed = remember(titles.media.id, sourceName, version) {
                        SubscriptionHelper.isSubscribedOn(titles.media.id, sourceName)
                    }
                    Round(
                        if (subscribed) Icons.BellActive else Icons.BellNone,
                        text(if (subscribed) R.string.unsubscribe else R.string.subscriptions),
                        on = subscribed,
                    ) {
                        val next = !subscribed
                        DesktopAlerts.setSubscribed(titles.media, next, sourceName, latest)
                        app.subscriptionsChanged()
                        snackString(
                            if (next) text(R.string.subscribed_notification, sourceName)
                            else text(R.string.unsubscribed_notification),
                        )
                    }
                }
            }
            buttons()
            if (amount > 1) Round(Icons.Sort, text(R.string.newest_first), now.newestFirst) { titles.turnAround() }
        }
        val said = when (now.search) {
            SourceSearch.NONE -> null
            SourceSearch.RUNNING -> "${now.sources.getOrNull(now.source).orEmpty()}..."
            SourceSearch.FOUND -> now.match?.let { "${text(R.string.source_selected)}: $it" }
            SourceSearch.NOTHING -> text(R.string.source_not_found)
            SourceSearch.FAILED -> text(R.string.source_search_failed)
        }
        said?.let { Text(it, color = if (now.search == SourceSearch.FAILED) colors.error else colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    if (correcting) WrongTitle(titles) { correcting = false }
}

/** What the source has under other names; the pressed one is the right show from then on. */
@Composable
private fun WrongTitle(titles: SourcedTitle<*>, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var words by remember { mutableStateOf(titles.media.userPreferredName) }
    var found by remember { mutableStateOf<Load<List<ShowResponse>>>(Load.Loading) }
    var asking by remember { mutableStateOf<Job?>(null) }
    fun search() {
        asking?.cancel()
        found = Load.Loading
        asking = scope.launch {
            found = try {
                Load.Done(withContext(Dispatchers.IO) { titles.search(words.trim()) })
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
                        Modifier.fillMaxWidth().clip(cardShape(10.dp)).clickable(role = Role.Button) { titles.correct(show); sheet.leave() }.padding(8.dp),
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
