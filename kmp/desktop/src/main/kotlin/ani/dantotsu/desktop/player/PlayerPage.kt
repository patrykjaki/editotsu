package ani.dantotsu.desktop.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Choices
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.LocalChrome
import ani.dantotsu.desktop.LocalPageStart
import ani.dantotsu.desktop.Opened
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.arrives
import ani.dantotsu.desktop.colours
import ani.dantotsu.desktop.fading
import ani.dantotsu.desktop.lifts
import ani.dantotsu.desktop.moving
import ani.dantotsu.desktop.picture
import ani.dantotsu.desktop.systemColour
import ani.dantotsu.desktop.text
import ani.dantotsu.desktop.windowSystem
import ani.dantotsu.media.anime.SubtitlePick
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.anime.WatchedEpisode
import ani.dantotsu.media.anime.nextup.UpNextState
import ani.dantotsu.media.anime.player.AudioTrackChoice
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.media.anime.player.holdSpeed
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect as SkiaRect

private val EPISODES_WIDTH = 320.dp
private const val LEAVES_MS = 2_800L
private const val TWICE_MS = 300L
private const val HELD_MS = 450L

/** As long as the phone shows what can be skipped. */
private const val OFFERED_MS = 5_000L

/** Over a video everything is white on dark, whatever the theme. */
private val DIM = Color.Black.copy(alpha = 0.62f)
private val FAINT = Color.White.copy(alpha = 0.16f)

/** How much of the lower edge the controls cover. */
private val CONTROLS_HEIGHT = 92.dp

@Composable
fun PlayerPage(state: AppState, watching: Watching, closes: Boolean = true, listOpen: Boolean = false) {
    val chrome = LocalChrome.current
    val video = watching.onVideo
    DisposableEffect(watching) {
        onDispose {
            // Another page can lie over this one; coming back, it is as it was.
            if (closes) if (state.opened.none { it is Opened.Watch }) watching.close() else if (watching.phase == Phase.Playing && !watching.paused) watching.togglePause()
        }
    }
    DisposableEffect(chrome, video) {
        if (video) chrome?.watching(true)
        onDispose { chrome?.watching(false); chrome?.videoShape(0.0); chrome?.keepAwake(false); windowSystem.keepAwake(false) }
    }
    Crossfade(video) { if (it) VideoPage(state, watching, listOpen) else EpisodePage(state, watching) }
}

@Composable
private fun VideoPage(state: AppState, watching: Watching, listOpen: Boolean) {
    val chrome = LocalChrome.current
    var touched by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(true) }
    var held by remember { mutableStateOf(false) }
    var episodes by remember { mutableStateOf(listOpen) }
    val playing = watching.phase == Phase.Playing
    val controls = shown || watching.paused || !playing || watching.changing != null || watching.asksToTrack
    LaunchedEffect(touched, held, watching.paused) {
        shown = true
        if (held) return@LaunchedEffect
        delay(LEAVES_MS)
        shown = false
    }
    // Back from the settings, what was changed there counts.
    LaunchedEffect(watching) { withContext(Dispatchers.IO) { watching.wearSettings() } }
    PausesBehind(watching)
    LaunchedEffect(chrome, controls) { chrome?.windowButtons(controls) }
    LaunchedEffect(chrome, watching.shape) { chrome?.videoShape(watching.shape) }
    LaunchedEffect(chrome, playing && !watching.paused) {
        chrome?.keepAwake(playing && !watching.paused)
        windowSystem.keepAwake(playing && !watching.paused)
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Scroll)) touched++ }
        }.then(if (controls) Modifier else Modifier.pointerHoverIcon(windowSystem.noPointer, overrideDescendants = true)),
    ) {
        // In a window the video makes room for the list, on the whole screen the list lies over it.
        val beside = !state.fullScreen && maxWidth >= 900.dp
        val controlled = CONTROLS_HEIGHT / maxHeight
        LaunchedEffect(playing, controls, controlled) { if (playing) watching.liftSubtitles(if (controls) controlled else 0f) }
        val open by animateFloatAsState(if (episodes || watching.changing != null) 1f else 0f)
        Box(Modifier.fillMaxSize().padding(end = if (beside) EPISODES_WIDTH * open else 0.dp)) {
            Video(watching, state)
            if (!playing || watching.waits) Working()
            AnimatedVisibility(controls, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
                Controls(state, watching, episodes, { episodes = !episodes }) { held = it }
            }
            if (playing) {
                Column(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 104.dp), Arrangement.spacedBy(10.dp), Alignment.End) { Offers(watching, controls) }
                AnimatedVisibility(watching.hurries, Modifier.align(Alignment.TopCenter).padding(top = 64.dp), fadeIn(fading()), fadeOut(fading())) {
                    Row(Modifier.clip(CAPSULE).background(DIM).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Icon(Icons.Forward, contentDescription = null, Modifier.size(20.dp), tint = Color.White)
                        Text(times(maxOf(holdSpeed(), watching.speed)), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (watching.asksToTrack) Question(watching, Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
            }
        }
        if (open > 0f) Box(Modifier.align(Alignment.CenterEnd).offset { IntOffset(((1f - open) * EPISODES_WIDTH.toPx()).roundToInt(), 0) }.width(EPISODES_WIDTH).fillMaxHeight()) {
            val back = if (beside) Color(0xFF101010) else Color.Black.copy(alpha = 0.82f)
            // It slides out with what was in it.
            var sources by remember { mutableStateOf<Phase.Choosing?>(null) }
            watching.changing?.let { sources = it } ?: run { if (episodes) sources = null }
            sources?.let { SourceColumn(state, watching, it, back) } ?: EpisodeColumn(watching, back)
        }
    }
}

/** What one can jump over, and the next episode when this one is nearly over. */
@Composable
private fun Offers(watching: Watching, controls: Boolean) {
    val part = watching.part
    var old by remember(part) { mutableStateOf(false) }
    LaunchedEffect(part) { delay(OFFERED_MS); old = true }
    val wanted = PrefManager.getVal<Boolean>(PrefName.ShowTimeStampButton) && (!old || controls || !PrefManager.getVal<Boolean>(PrefName.AutoHideTimeStamps))
    if (part != null && wanted) Capsule("${text(R.string.skip)} ${part.name}", true, Color.White, Color.Black, Icons.Forward) { watching.skip(part) }
    val next = watching.upNext as? UpNextState.Shown ?: return
    val episode = watching.neighbour(1) ?: return
    val color = MaterialTheme.colorScheme.primary
    Row(Modifier.arrives().clip(CAPSULE).background(DIM).clickable(role = Role.Button) { watching.next() }.padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).drawBehind {
            val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawArc(FAINT, 0f, 360f, false, style = line)
            next.ring?.let { drawArc(color, -90f, 360f * it, false, style = line) }
        }, Alignment.Center) { Icon(Icons.Next, contentDescription = null, Modifier.size(20.dp), tint = Color.White) }
        Column {
            Text(text(R.string.up_next), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
            Text(text(R.string.episode_n, episode.number), color = Color.White, style = MaterialTheme.typography.titleSmall)
        }
        Box(Modifier.size(32.dp).clip(CAPSULE).clickable(role = Role.Button, onClick = watching::stayHere), Alignment.Center) {
            Icon(Icons.Close, text(if (next.ring != null) R.string.up_next_stop else R.string.close), Modifier.size(16.dp), tint = Color.White)
        }
    }
}

/** Waits while another window is in front, where the settings want that, and goes on by itself if it was this that paused it. */
@Composable
private fun PausesBehind(watching: Watching) {
    val front = LocalWindowInfo.current.isWindowFocused
    var paused by remember { mutableStateOf(false) }
    LaunchedEffect(front) {
        if (front) { if (paused && watching.paused) watching.togglePause(); paused = false }
        else if (PrefManager.getVal(PrefName.FocusPause) && watching.phase == Phase.Playing && !watching.paused) { paused = true; watching.togglePause() }
    }
}

/** One press pauses, two fill the screen. The pause doesn't wait to see whether a second press comes. */
@Composable
private fun Video(watching: Watching, state: AppState) {
    var last by remember { mutableLongStateOf(0L) }
    Canvas(Modifier.fillMaxSize().onSizeChanged { watching.resize(it.width, it.height) }.pointerInput(watching) {
        awaitEachGesture {
            awaitFirstDown()
            // Held, it goes faster until it is let go.
            var held = false
            val up = try {
                withTimeout(HELD_MS) { waitForUpOrCancellation() }
            } catch (e: PointerEventTimeoutCancellationException) {
                if (!watching.paused && PrefManager.getVal(PrefName.FastForward)) { held = true; watching.hurry(true) }
                try { waitForUpOrCancellation() } finally { watching.hurry(false) }
            }
            if (up == null || held) return@awaitEachGesture
            val now = System.currentTimeMillis()
            watching.togglePause()
            if (now - last < TWICE_MS) { state.fullScreen = !state.fullScreen; last = 0 } else last = now
        }
    }) {
        watching.drawn
        watching.withPicture { image ->
            // While the window is made larger, the old picture is stretched until the new one is there.
            val scale = minOf(size.width / image.width, size.height / image.height)
            val (wide, high) = image.width * scale to image.height * scale
            val place = SkiaRect.makeXYWH((size.width - wide) / 2, (size.height - high) / 2, wide, high)
            drawIntoCanvas { it.nativeCanvas.drawImageRect(image, SkiaRect.makeWH(image.width.toFloat(), image.height.toFloat()), place, FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE), null, true) }
        }
    }
}

@Composable
private fun Controls(state: AppState, watching: Watching, listOpen: Boolean, toggleList: () -> Unit, hold: (Boolean) -> Unit) = Box(Modifier.fillMaxSize()) {
    val overVideo = watching.phase == Phase.Playing
    if (overVideo) Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))))
    // The window's own buttons are at the left on a Mac, except on the whole screen.
    val start = if (LocalChrome.current != null && !state.fullScreen) 92.dp else 16.dp
    Row(Modifier.fillMaxWidth().padding(start = start, end = 16.dp, top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Press(Icons.Back, R.string.player_cd_back) { state.back() }
        Column(Modifier.weight(1f)) {
            val episode = watching.episode
            Text(watching.media.userPreferredName, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (episode != null) {
                val number = text(R.string.episode_n, episode.number)
                Text(if (episode.title == number || episode.title == episode.number) number else "$number  ${episode.title}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Press(Icons.Source, R.string.player_cd_source, on = watching.changing != null, press = watching::changeStream)
        Press(Icons.AnimeList, R.string.player_episode_list, on = listOpen, press = toggleList)
    }
    if (!overVideo) return@Box
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 10.dp),
    ) {
        SeekBar(watching, hold)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Press(Icons.Previous, R.string.player_cd_prev, enabled = watching.neighbour(-1) != null, press = watching::previous)
            Pressed(Modifier.size(48.dp), press = watching::togglePause) {
                PlayPause(plays = !watching.paused, text(if (watching.paused) R.string.theme_play else R.string.theme_pause), Modifier.size(38.dp))
            }
            Press(Icons.Next, R.string.player_cd_next, enabled = watching.neighbour(1) != null) { watching.next() }
            Press(if (watching.muted || watching.volume == 0f) Icons.Silent else Icons.Loud, R.string.volume, press = watching::toggleMute)
            Bar(if (watching.muted) 0f else watching.volume / 100f, Modifier.width(84.dp), hold) { watching.setLoudness(it * 100f) }
            if (watching.volume > 100f && !watching.muted) Text("${watching.volume.roundToInt()} %", Modifier.padding(start = 4.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            Text("${clock(watching.position)} / ${clock(watching.duration)}", Modifier.padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Spacer(Modifier.weight(1f))
            val skip = WatchedEpisode.skipSeconds
            if (skip > 0) Words("+$skip") { watching.seekBy(skip) }
            Subtitles(watching)
            Sound(watching)
            val speeds = watching.speeds
            Choices(speeds.map(::times), speeds.indexOf(watching.speed), { watching.changeSpeed(speeds[it]) }) { Words(times(watching.speed), it) }
            Press(if (state.fullScreen) Icons.Small else Icons.Full, R.string.full) { state.fullScreen = !state.fullScreen }
        }
    }
}

@Composable
private fun Subtitles(watching: Watching) {
    val inVideo = watching.tracks.filter { it.type == TrackType.SUBTITLE && !it.external }
    val picks = listOf<SubtitlePick>(SubtitlePick.Off) + watching.files.indices.map { SubtitlePick.OfSource(it) } + inVideo.map { SubtitlePick.InVideo(it.id) }
    val names = listOf(text(R.string.subtitles_off)) + watching.files.map { it.title ?: it.language.orEmpty() } + inVideo.map { AudioTrackChoice.label(it).let { (name, more) -> listOfNotNull(name, more).joinToString("  ") } }
    Choices(names, picks.indexOf(watching.subtitle), { watching.chooseSubtitle(picks[it]) }) {
        Press(if (watching.subtitle == SubtitlePick.Off) Icons.NoSubtitles else Icons.Subtitles, R.string.player_cd_subtitles, enabled = picks.size > 1, press = it)
    }
}

@Composable
private fun Sound(watching: Watching) {
    val sounds = watching.tracks.filter { it.type == TrackType.AUDIO }
    if (sounds.size < 2) return
    Choices(sounds.map { AudioTrackChoice.label(it).let { (name, more) -> listOfNotNull(name, more).joinToString("  ") } }, sounds.indexOfFirst { it.selected }, { watching.chooseAudio(sounds[it]) }) {
        Press(Icons.Sound, R.string.player_cd_audio, press = it)
    }
}

@Composable
private fun Press(icon: ImageVector, name: Int, enabled: Boolean = true, on: Boolean = false, press: () -> Unit) = Pressed(Modifier.size(40.dp), enabled, on, press) {
    // Another icon grows out of the one before.
    AnimatedContent(icon, transitionSpec = { fadeIn(fading()) + scaleIn(moving(), 0.5f) togetherWith fadeOut(fading()) + scaleOut(fading(), 0.5f) }) {
        Icon(it, text(name), Modifier.size(24.dp), tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f))
    }
}

/** It gives way while it is pressed and springs back, like everything in the app. */
@Composable
private fun Pressed(modifier: Modifier, enabled: Boolean = true, on: Boolean = false, press: () -> Unit, content: @Composable () -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val over by mouse.collectIsHoveredAsState()
    val back by animateColorAsState(if (on) FAINT else if (over && enabled) Color.White.copy(alpha = 0.1f) else Color.Transparent, fading())
    Box(
        (if (enabled) Modifier.lifts(mouse, gives = 0.16f) else Modifier).then(modifier).clip(CAPSULE).background(back).clickable(mouse, null, enabled, role = Role.Button, onClick = press),
        Alignment.Center,
    ) { content() }
}

@Composable
private fun Words(words: String, press: () -> Unit) = Pressed(Modifier.height(40.dp), press = press) {
    Text(words, Modifier.padding(horizontal = 12.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

private fun times(speed: Float) = "${if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()}x"

fun clock(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)
}

/** The time under the mouse stands above it. What is loaded and what can be skipped is a little brighter. */
@Composable
private fun SeekBar(watching: Watching, hold: (Boolean) -> Unit) {
    val length = watching.duration.coerceAtLeast(1)
    var over by remember { mutableFloatStateOf(-1f) }
    var pulled by remember { mutableStateOf<Float?>(null) }
    val color = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent().let { event -> over = if (event.type == PointerEventType.Exit) -1f else event.changes.first().position.x / size.width }
        }
    }) {
        if (over in 0f..1f) {
            val wide = with(LocalDensity.current) { maxWidth.toPx() }
            Text(
                clock((over * length).toLong()), Modifier.offset { IntOffset((over * wide - 24.dp.toPx()).roundToInt().coerceIn(0, (wide - 64.dp.toPx()).roundToInt().coerceAtLeast(0)), 0) }.clip(CAPSULE).background(DIM).padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium,
            )
        }
        Bar(pulled ?: (watching.position.toFloat() / length), Modifier.fillMaxWidth().align(Alignment.BottomCenter), { on ->
            hold(on)
            if (!on) pulled?.let { watching.seekTo((it * length).toLong()); pulled = null }
        }, color, behind = {
            fun span(from: Float, to: Float, shade: Color) = drawRect(shade, Offset(size.width * from.coerceIn(0f, 1f), 0f), Size(size.width * (to - from).coerceIn(0f, 1f), size.height))
            span(0f, watching.buffered.toFloat() / length, Color.White.copy(alpha = 0.22f))
            watching.skips.forEach { span(it.from.toFloat() / length, it.to.toFloat() / length, Color.White.copy(alpha = 0.75f)) }
        }) { pulled = it; watching.seekTo((it * length).toLong(), exact = false) }
    }
}

/** A line with a handle, from 0 to 1. [hold] hears when it is taken and let go. */
@Composable
internal fun Bar(value: Float, modifier: Modifier, hold: (Boolean) -> Unit = {}, color: Color = Color.White, track: Color = FAINT, handle: Boolean = false, behind: DrawScope.() -> Unit = {}, set: (Float) -> Unit) {
    // What these do can change while it is held.
    val sets by rememberUpdatedState(set)
    val holds by rememberUpdatedState(hold)
    val mouse = remember { MutableInteractionSource() }
    val over by mouse.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }
    val thick by animateFloatAsState(if (over || held) 6f else 4f)
    Box(modifier.height(24.dp).hoverable(mouse).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            held = true
            holds(true)
            try {
                sets((down.position.x / size.width).coerceIn(0f, 1f))
                while (true) {
                    val change = awaitPointerEvent().changes.first()
                    if (!change.pressed) break
                    if (change.position != change.previousPosition) sets((change.position.x / size.width).coerceIn(0f, 1f))
                    change.consume()
                }
            } finally {
                held = false
                holds(false)
            }
        }
    }, Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(thick.dp).clip(CAPSULE).background(track).drawBehind {
            behind()
            drawRoundRect(color, size = Size(size.width * value.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
        })
        if (handle || over || held) Canvas(Modifier.fillMaxSize()) { drawCircle(color, 7.dp.toPx(), Offset(size.width * value.coerceIn(0f, 1f), center.y)) }
    }
}

@Composable
private fun Question(watching: Watching, modifier: Modifier) = Row(modifier.clip(CAPSULE).background(DIM).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Text(text(R.string.auto_update), color = Color.White, style = MaterialTheme.typography.labelLarge)
    Capsule(text(R.string.no), true, FAINT, Color.White) { watching.answerTracking(false) }
    Capsule(text(R.string.yes), true, Color.White, Color.Black) { watching.answerTracking(true) }
}

/** The same list as before the video, which goes on meanwhile. Always on dark here. */
@Composable
private fun SourceColumn(state: AppState, watching: Watching, phase: Phase.Choosing, back: Color) = MaterialTheme(remember(state.look, systemColour) { colours(state.look.theme, dark = true, black = false, systemColour) }, typography = MaterialTheme.typography) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxSize().background(back)) {
            SourceHeader(watching, works = phase.more, close = watching::leaveList)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 16.dp), Arrangement.spacedBy(2.dp)) { SourceList(watching, phase) }
        }
    }
}

@Composable
private fun Working() = Box(Modifier.fillMaxSize(), Alignment.Center) { Working(72.dp) }

/** All episodes, with the one that plays in view. */
@Composable
private fun EpisodeColumn(watching: Watching, back: Color) {
    val now by watching.titles.state.collectAsState()
    val at = now.episodes.indexOfFirst { it.key == watching.key }
    val list = rememberLazyListState(maxOf(0, at - 1))
    Column(Modifier.fillMaxSize().background(back)) {
        Text(text(R.string.eps), Modifier.padding(start = 16.dp, top = 18.dp, bottom = 10.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
            items(now.episodes, { it.key }) { EpisodeRow(it, watching) }
        }
    }
}

@Composable
private fun EpisodeRow(episode: WatchTitle.Shown, watching: Watching) {
    val plays = episode.key == watching.key
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (plays) FAINT else Color.Transparent).clickable(!plays, role = Role.Button) { watching.open(episode.key) }.padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        AsyncImage(picture(episode.picture?.url ?: watching.media.banner ?: watching.media.cover, 240, 135), null, Modifier.width(112.dp).aspectRatio(16f / 9).clip(RoundedCornerShape(8.dp)).background(FAINT), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(text(R.string.episode_n, episode.number), color = if (plays) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Text(episode.title, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The keys that video players share. True when one was meant for the player. */
fun Watching.key(event: KeyEvent, state: AppState): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed) return false
    // Before the video it is a page like any other.
    if (!onVideo) return false
    when (event.key) {
        Key.Escape -> if (changing != null) leaveList() else if ((upNext as? UpNextState.Shown)?.ring != null) stayHere() else if (state.fullScreen) state.fullScreen = false else return false
        Key.F -> state.fullScreen = !state.fullScreen
        else -> if (phase != Phase.Playing) return false else when (event.key) {
            Key.Spacebar, Key.K -> togglePause()
            Key.DirectionLeft, Key.J -> seekBy(-WatchedEpisode.seekSeconds)
            Key.DirectionRight, Key.L -> seekBy(WatchedEpisode.seekSeconds)
            Key.DirectionUp -> setLoudness(volume + 5f)
            Key.DirectionDown -> setLoudness(volume - 5f)
            Key.M -> toggleMute()
            Key.N -> next()
            Key.P -> previous()
            Key.S -> part?.let(::skip) ?: seekBy(WatchedEpisode.skipSeconds)
            Key.LeftBracket -> changeSpeed(-1)
            Key.RightBracket -> changeSpeed(1)
            else -> return false
        }
    }
    return true
}
