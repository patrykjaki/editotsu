package ani.dantotsu.desktop.player

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.subtitles.mapLanguageCode
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Picker
import ani.dantotsu.desktop.Pills
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.RowsHeading
import ani.dantotsu.desktop.SmallField
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.card
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.fading
import ani.dantotsu.desktop.text
import ani.dantotsu.desktop.windowSystem
import ani.dantotsu.media.anime.SubtitlePick
import ani.dantotsu.media.anime.player.AudioTrackChoice
import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.launch

private val STEPS = listOf(-500L, -100L, 100L, 500L)

/** What kinds of files can be added as subtitles. */
internal val SUBTITLE_FILES = arrayOf(".srt", ".ass", ".ssa", ".vtt", ".ttml")

/** Subtitles and sound: what there is, what others offer, and how they fit the picture. */
@Composable
internal fun TracksColumn(watching: Watching, page: Int = 0, close: () -> Unit) {
    var shown by remember { mutableStateOf(page) }
    val pages = listOfNotNull(R.string.tab_subtitles, R.string.tab_online.takeIf { PrefManager.getVal(PrefName.OnlineSubtitlesEnabled) }, R.string.tab_sync)
    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Pills(pages.map { text(it) to null }, shown) { shown = it }
        Round(Icons.Close, text(R.string.close), press = close)
    }
    AnimatedContent(pages[shown], Modifier.fillMaxSize(), { fadeIn(fading()) togetherWith fadeOut(fading()) }) {
        when (it) {
            R.string.tab_subtitles -> Tracks(watching)
            R.string.tab_online -> Online(watching)
            else -> Sync(watching)
        }
    }
}

@Composable
private fun Tracks(watching: Watching) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 16.dp), Arrangement.spacedBy(2.dp)) {
    val scope = rememberCoroutineScope()
    fun nameOf(track: PlayerTrack) = AudioTrackChoice.label(track)
    val inVideo = watching.tracks.filter { it.type == TrackType.SUBTITLE && !it.external }
    Heading(R.string.subtitles)
    val others = watching.files.size + if (watching.added != null) 1 else 0
    One(text(R.string.subtitles_off), null, null, watching.subtitle == SubtitlePick.Off, Place(true, others == 0)) { watching.chooseSubtitle(SubtitlePick.Off) }
    watching.added?.let { One(it.title, listOf(it.provider, it.language).filter(String::isNotBlank).joinToString(" • "), it.path.substringAfterLast('.').uppercase(Locale.ROOT), watching.subtitle == it, Place(false, watching.files.isEmpty())) { watching.chooseSubtitle(it) } }
    watching.files.forEachIndexed { index, file ->
        val language = mapLanguageCode(file.language.orEmpty())
        val title = file.title?.takeIf(String::isNotBlank) ?: language
        val pick = SubtitlePick.OfSource(index)
        One(title, listOfNotNull(language.takeIf { it != title }, watching.source).joinToString(" • "), null, watching.subtitle == pick, Place(false, index == watching.files.lastIndex)) { watching.chooseSubtitle(pick) }
    }
    if (inVideo.isNotEmpty()) Text(text(R.string.embedded_stream_subs), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    inVideo.forEachIndexed { index, track ->
        val (name, more) = nameOf(track)
        val pick = SubtitlePick.InVideo(track.id)
        One(name, more, null, watching.subtitle == pick, Place(index == 0, index == inVideo.lastIndex)) { watching.chooseSubtitle(pick) }
    }
    Box(Modifier.padding(start = 4.dp, top = 8.dp)) {
        Capsule(text(R.string.add_local_subtitle), true, icon = Icons.Folder) { scope.launch { windowSystem.chooseFiles(*SUBTITLE_FILES).firstOrNull()?.let { watching.add(it) } } }
    }
    val sounds = watching.tracks.filter { it.type == TrackType.AUDIO }
    if (sounds.size > 1) {
        Heading(R.string.player_cd_audio)
        sounds.forEachIndexed { index, track ->
            val (name, more) = nameOf(track)
            One(name, more, null, track.selected, Place(index == 0, index == sounds.lastIndex)) { watching.chooseAudio(track) }
        }
    }
}

@Composable
private fun ColumnScope.Heading(words: Int) = Box(Modifier.padding(start = 8.dp, bottom = 6.dp, top = if (words == R.string.subtitles) 4.dp else 16.dp)) { RowsHeading(text(words)) }

/** Which rows of a group round its ends. */
private class Place(val first: Boolean, val last: Boolean)

/** The chosen one is filled. [works] while it is on its way. */
@Composable
private fun One(name: String, more: String?, kind: String?, chosen: Boolean, place: Place, works: Boolean = false, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (top, bottom) = if (chosen) 16.dp to 16.dp else (if (place.first) 14.dp else 4.dp) to (if (place.last) 14.dp else 4.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(top, top, bottom, bottom)).background(if (chosen) colors.secondaryContainer else colors.surfaceContainerHigh)
            .semantics { selected = chosen }.clickable(role = Role.RadioButton, onClick = press).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        val front = if (chosen) colors.onSecondaryContainer else colors.onSurface
        Column(Modifier.weight(1f)) {
            Text(name, color = front, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            more?.takeIf(String::isNotBlank)?.let { Text(it, color = front.copy(alpha = 0.72f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (works) Working(24.dp) else kind?.let { Text(it, Modifier.clip(CAPSULE).background(front.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 2.dp), color = front, style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun Online(watching: Watching) {
    val search = watching.online
    val scope = rememberCoroutineScope()
    var loads by remember { mutableStateOf<String?>(null) }
    fun look() { watching.playing?.let { search.search(watching.media, it) } }
    LaunchedEffect(watching.playing) {
        if (search.words.isBlank()) search.words = "${watching.media.userPreferredName} ${text(R.string.episode_n, watching.episode?.number.orEmpty())}"
        if (search.found == null && !search.searches) look()
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            SmallField(search.words, text(R.string.search_online_hint), enter = ::look) { search.words = it }
            val all = search.found.orEmpty()
            // Only what there is to choose between.
            val providers = all.map { it.provider }.distinct()
            val languages = all.map { it.language }.distinct().sorted()
            if (providers.size > 1 || languages.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (languages.size > 1) Picker(listOf(text(R.string.all)) + languages, languages.indexOf(search.language) + 1, Modifier.weight(1f), name = text(R.string.language)) { search.language = languages.getOrNull(it - 1) }
                if (providers.size > 1) Picker(listOf(text(R.string.all_providers)) + providers, providers.indexOf(search.provider) + 1, Modifier.weight(1f), name = text(R.string.source)) { search.provider = providers.getOrNull(it - 1) }
            }
        }
        val shown = search.found.orEmpty().filter { (search.provider == null || it.provider == search.provider) && (search.language == null || it.language == search.language) }
        when {
            search.searches -> Box(Modifier.fillMaxWidth().padding(top = 48.dp), Alignment.Center) { Working(48.dp) }
            shown.isEmpty() && search.found != null -> Column(Modifier.padding(horizontal = 16.dp, vertical = 24.dp), Arrangement.spacedBy(4.dp)) {
                Text(text(R.string.no_online_subtitles), style = MaterialTheme.typography.titleSmall)
                Text(text(R.string.no_online_subtitles_desc), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(shown) { index, one ->
                    val on = (watching.subtitle as? SubtitlePick.Added)?.id == one.id
                    One(one.title, if (one.language == one.title) one.provider else "${one.provider} • ${one.language}", one.format, on, Place(index == 0, index == shown.lastIndex), works = loads == one.id) {
                        if (!on) { loads = one.id; scope.launch { try { watching.add(one) } finally { if (loads == one.id) loads = null } } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sync(watching: Watching) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
    Delay(R.string.subtitle_delay_title, watching.subtitleDelay, watching::delaySubtitles)
    ByEar(watching)
    Delay(R.string.audio_delay_title, watching.audioDelay, watching::delayAudio)
}

@Composable
private fun Delay(name: Int, now: Long, by: (Long?) -> Unit) = Column(Modifier.fillMaxWidth().card(cardShape(14.dp)).padding(14.dp), Arrangement.spacedBy(8.dp)) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(text(name), style = MaterialTheme.typography.titleSmall)
        if (now == 0L) Text(text(R.string.sync_in_sync), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        else Text(text(R.string.sync_reset), Modifier.offset(x = 10.dp).clip(CAPSULE).clickable(role = Role.Button) { by(null) }.padding(horizontal = 10.dp, vertical = 2.dp), color = colors.primary, style = MaterialTheme.typography.labelLarge)
    }
    Text(seconds(now), Modifier.fillMaxWidth(), color = if (now == 0L) colors.onSurface else colors.primary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Text(if (now == 0L) "" else text(if (now > 0) R.string.sync_delayed else R.string.sync_earlier), Modifier.fillMaxWidth(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
        STEPS.forEachIndexed { index, step -> Step(seconds(step), Modifier.weight(1f), joined = Place(index == 0, index == STEPS.lastIndex)) { by(step) } }
    }
}

@Composable
private fun Step(words: String, modifier: Modifier, on: Boolean = false, joined: Place? = null, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val left = if (joined == null || joined.first) 18.dp else 4.dp
    val right = if (joined == null || joined.last) 18.dp else 4.dp
    Box(modifier.height(36.dp).clip(RoundedCornerShape(left, right, right, left)).background(if (on) colors.primary else colors.secondaryContainer).clickable(role = Role.Button, onClick = press), Alignment.Center) {
        Text(words, color = if (on) colors.onPrimary else colors.onSecondaryContainer, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Pressed once when a line is heard and once when it is seen, in any order, it knows how far they are apart. */
@Composable
private fun ByEar(watching: Watching) = Column(Modifier.fillMaxWidth().card(cardShape(14.dp)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
    var heard by remember { mutableStateOf<Long?>(null) }
    var seen by remember { mutableStateOf<Long?>(null) }
    fun done() {
        val (sound, line) = (heard ?: return) to (seen ?: return)
        // The line was seen with the delay that is on already.
        watching.delaySubtitles(sound - line)
        heard = null; seen = null
    }
    Text(text(R.string.sync_helper_title), style = MaterialTheme.typography.titleSmall)
    val place = heard?.let { text(R.string.sync_audio_captured, exact(it)) } ?: seen?.let { text(R.string.sync_sub_captured, exact(it)) }
    Text(place ?: text(R.string.sync_helper_desc), color = if (place != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        Step(text(R.string.sync_hearing_audio_btn), Modifier.weight(1f), heard != null) { heard = watching.position; done() }
        Step(text(R.string.sync_seen_subtitle_btn), Modifier.weight(1f), seen != null) { seen = watching.position; done() }
    }
}

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%s%.1f s", if (ms > 0) "+" else if (ms < 0) "−" else "", abs(ms) / 1000.0)
private fun exact(ms: Long) = String.format(Locale.ROOT, "%02d:%02d.%d", ms / 60_000, ms / 1000 % 60, ms % 1000 / 100)
