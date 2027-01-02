package ani.dantotsu.desktop.player

import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import ani.dantotsu.snackString
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.Sheet
import ani.dantotsu.desktop.SheetButtons
import ani.dantotsu.desktop.SheetTitle
import ani.dantotsu.desktop.rememberSheet
import ani.dantotsu.media.anime.player.ResizeMode
import ani.dantotsu.media.anime.player.PlayerButtons
import ani.dantotsu.media.anime.SleepTimer
import androidx.compose.animation.AnimatedContent
import ani.dantotsu.desktop.systemGlass
import ani.dantotsu.desktop.LocalSolid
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
import ani.dantotsu.connections.discord.rpc.DesktopDiscordPresence
import ani.dantotsu.desktop.video
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Choices
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.LocalChrome
import ani.dantotsu.desktop.LocalPageStart
import ani.dantotsu.desktop.Opened
import ani.dantotsu.desktop.MediaControls
import ani.dantotsu.desktop.MediaNow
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

internal fun systemEpisodeTitle(number: String, title: String): String {
    val label = text(R.string.episode_n, number)
    return listOfNotNull(label, title.trim().takeIf { it.isNotBlank() && it != number && it != label }).joinToString(" • ")
}

internal val EPISODES_WIDTH = 340.dp

/** What the column beside the video shows. The sources come and go by themselves. */
enum class Side { EPISODES, TRACKS }

/** With less, some controls leave. */
private val ROOMY = 800.dp
private const val SAID_MS = 900L
private const val AXIS_MS = 200L
private const val NOTCH_MS = 5_000L
internal const val LEAVES_MS = 2_800L
private const val TWICE_MS = 300L
private const val HELD_MS = 450L

/** As long as the phone shows what can be skipped. */
private const val OFFERED_MS = 5_000L

/** Over a video everything is white on dark, whatever the theme. */
internal val DIM = Color.Black.copy(alpha = 0.62f)
internal val FAINT = Color.White.copy(alpha = 0.16f)

/** How much of the lower edge the controls cover. */
private val CONTROLS_HEIGHT = 92.dp
private val SMALL_CONTROLS_HEIGHT = 30.dp

@Composable
fun PlayerPage(state: AppState, watching: Watching, closes: Boolean = true, side: Side? = null, tracksAt: Int = 0) {
    val chrome = LocalChrome.current
    val video = watching.onVideo
    DisposableEffect(watching) {
        onDispose {
            // Another page can lie over this one; coming back, it is as it was.
            if (closes && !watching.goesOnOutside) if (state.opened.none { it is Opened.Watch }) watching.close() else if (watching.phase == Phase.Playing && !watching.paused) watching.togglePause()
        }
    }
    DisposableEffect(chrome, video) {
        if (video) chrome?.watching(true)
        onDispose { chrome?.watching(false); chrome?.videoShape(0.0); windowSystem.videoShape(0.0); chrome?.keepAwake(false); windowSystem.keepAwake(false) }
    }
    val mediaControls = remember(watching, state) {
        MediaControls(
            play = { watching.pausePlayback(false) },
            pause = { watching.pausePlayback(true) },
            playPause = { watching.togglePause() },
            stop = { state.back() },
            next = { watching.next() },
            previous = { watching.previous() },
            seekTo = { watching.seekTo(it) },
            seekBy = { watching.seekTo(watching.position + it) },
        )
    }
    val canNext = watching.neighbour(1) != null
    val canPrevious = watching.neighbour(-1) != null
    LaunchedEffect(
        watching, watching.phase, watching.paused, watching.key, watching.duration,
        watching.speed, watching.episode, canNext, canPrevious, watching.position / 1000L,
    ) {
        // A player outside tells the system about itself.
        if (watching.phase == Phase.Playing && watching.outside == null) {
            val ep = watching.episode
            val title = systemEpisodeTitle(ep?.number ?: watching.key, ep?.title.orEmpty())
            windowSystem.mediaSession(
                MediaNow(
                    id = "${watching.media.id}_${watching.key}",
                    title = title,
                    subtitle = watching.media.userPreferredName,
                    artwork = ep?.picture?.url?.takeIf(String::isNotBlank) ?: watching.media.cover,
                    playing = !watching.paused,
                    positionMs = watching.position,
                    durationMs = watching.duration,
                    rate = watching.speed.toDouble(),
                    canNext = canNext,
                    canPrevious = canPrevious,
                ),
                mediaControls,
            )
        } else {
            windowSystem.mediaSession(null, null)
        }
    }
    DisposableEffect(watching) {
        onDispose { windowSystem.mediaSession(null, null) }
    }
    val discordToken = remember(watching) { DesktopDiscordPresence.createAnimeToken() }
    LaunchedEffect(watching, watching.phase, watching.paused, watching.key, watching.duration, watching.episode) {
        if (watching.phase == Phase.Playing) {
            val ep = watching.episode
            DesktopDiscordPresence.publishAnime(
                token = discordToken,
                media = watching.media,
                episodeNumber = ep?.number ?: watching.key,
                episodeTitle = ep?.title,
                positionMs = watching.position,
                durationMs = watching.duration,
                isPlaying = !watching.paused,
            )
        } else {
            DesktopDiscordPresence.clear(discordToken)
        }
    }
    DisposableEffect(discordToken) {
        onDispose { DesktopDiscordPresence.clear(discordToken) }
    }
    // Before the first picture there is only the episode's page.
    if (watching.asksForTorrents != null) AsksForTorrents(watching)
    Crossfade(video) { if (it) OnDark(state) { VideoPage(state, watching, side, tracksAt) } else EpisodePage(state, watching) }
}

@Composable
private fun VideoPage(state: AppState, watching: Watching, sideOpen: Side?, tracksAt: Int) {
    val chrome = LocalChrome.current
    var touched by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(true) }
    var held by remember { mutableStateOf(false) }
    var side by remember { mutableStateOf(sideOpen) }
    var said by remember { mutableStateOf(false) }
    val small = watching.small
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
    LaunchedEffect(chrome, controls, small) { chrome?.windowButtons(controls && !small) }
    // The keys and two fingers change it too, where no control shows it.
    val loudness = if (watching.muted) 0f else watching.volume
    var before by remember { mutableFloatStateOf(loudness) }
    LaunchedEffect(loudness) { if (loudness != before) { before = loudness; said = true; delay(SAID_MS); said = false } }
    // Two fingers to the side go through the video here, so they can't go back as well.
    DisposableEffect(chrome, playing) {
        if (playing) chrome?.holdSwipe(true)
        onDispose { if (playing) chrome?.holdSwipe(false) }
    }
    LaunchedEffect(chrome, watching.shape) { chrome?.videoShape(watching.shape) ?: windowSystem.videoShape(watching.shape) }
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
        val controlled = (if (small) SMALL_CONTROLS_HEIGHT else CONTROLS_HEIGHT) / maxHeight
        LaunchedEffect(playing, controls, controlled) { if (playing) watching.liftSubtitles(if (controls) controlled else 0f) }
        val open by animateFloatAsState(if (!small && (side != null || watching.changing != null)) 1f else 0f)
        Box(Modifier.fillMaxSize().padding(end = if (beside) EPISODES_WIDTH * open else 0.dp)) {
            Video(watching, state)
            if (!playing || watching.waits) Working(72.dp, Modifier.align(Alignment.Center))
            if (watching.waits) watching.waitWords?.let { words ->
                Text(words, Modifier.align(Alignment.Center).offset(y = 64.dp).clip(CAPSULE).background(DIM).padding(horizontal = 14.dp, vertical = 6.dp), Color.White, style = MaterialTheme.typography.labelLarge)
            }
            AnimatedVisibility(controls, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
                if (small) SmallControls(watching) { held = it }
                else Controls(state, watching, side.takeIf { watching.changing == null }, { side = if (side == it && watching.changing == null) null else it; if (watching.changing != null) watching.leaveList() }) { held = it }
            }
            if (playing && !small) {
                Column(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 104.dp), Arrangement.spacedBy(10.dp), Alignment.End) { Offers(watching, controls) }
                AnimatedVisibility(watching.hurries, Modifier.align(Alignment.TopCenter).padding(top = 64.dp), fadeIn(fading()), fadeOut(fading())) {
                    Row(Modifier.clip(CAPSULE).background(DIM).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Icon(Icons.Forward, contentDescription = null, Modifier.size(20.dp), tint = Color.White)
                        Text(times(maxOf(holdSpeed(), watching.speed)), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
                AnimatedVisibility(said && !controls, Modifier.align(Alignment.TopCenter).padding(top = 64.dp), fadeIn(fading()), fadeOut(fading())) {
                    Row(Modifier.clip(CAPSULE).background(DIM).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Icon(if (loudness == 0f) Icons.Silent else Icons.Loud, contentDescription = null, Modifier.size(20.dp), tint = Color.White)
                        Text("${loudness.roundToInt()} %", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (watching.asksToTrack) Question(R.string.auto_update, Modifier.align(Alignment.TopCenter).padding(top = 64.dp), watching::answerTracking)
            }
        }
        if (open > 0f) Box(Modifier.align(Alignment.CenterEnd).offset { IntOffset(((1f - open) * EPISODES_WIDTH.toPx()).roundToInt(), 0) }.width(EPISODES_WIDTH).fillMaxHeight()) {
            val back = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (beside) 1f else 0.92f)
            // It slides out with what was in it.
            var sources by remember { mutableStateOf<Phase.Choosing?>(null) }
            var last by remember { mutableStateOf(side ?: Side.EPISODES) }
            watching.changing?.let { sources = it } ?: side?.let { sources = null; last = it }
            val phase = sources
            val ground = Modifier.background(back)
            val panel = if (open == 1f && chrome != null && !LocalSolid.current)
                Modifier.systemGlass(0.dp, ground).background(back.copy(alpha = 0.52f))
            else ground
            Column(Modifier.fillMaxSize().then(panel)) {
                if (phase != null) SourceColumn(watching, phase) else if (last == Side.TRACKS) TracksColumn(watching, tracksAt) { side = null } else EpisodeColumn(watching) { side = null }
            }
        }
    }
}

/** Torrents are off until somebody agrees to them, here where one was picked. */
@Composable
private fun AsksForTorrents(watching: Watching) {
    var yes by remember { mutableStateOf(false) }
    val sheet = rememberSheet { watching.answerTorrents(yes) }
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.torrent_turn_on_title), text(R.string.torrent_turn_on_message))
        SheetButtons(R.string.torrent_turn_on, true, sheet::leave) { yes = true; sheet.leave() }
    }
}

/** What one can jump over, and the next episode when this one is nearly over. */
@Composable
private fun Offers(watching: Watching, controls: Boolean) {
    val part = watching.part
    var old by remember(part) { mutableStateOf(false) }
    LaunchedEffect(part) { delay(OFFERED_MS); old = true }
    val wanted = PrefManager.getVal<Boolean>(PrefName.ShowTimeStampButton) && (!old || controls || !PrefManager.getVal<Boolean>(PrefName.AutoHideTimeStamps))
    if (part != null && wanted) Capsule("${text(R.string.skip)} ${part.name}", true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Icons.Forward) { watching.skip(part) }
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
    Canvas(Modifier.fillMaxSize().onSizeChanged { watching.resize(it.width, it.height) }.twoFingers(watching).pointerInput(watching) {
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
            if (now - last < TWICE_MS) { if (watching.small) watching.small = false else state.fullScreen = !state.fullScreen; last = 0 } else last = now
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

/** The movie itself is drawn in Compose. Keep a dark tint over the native material for the white symbols. */
@Composable
private fun Modifier.playerGlass(): Modifier {
    if (LocalChrome.current == null || LocalSolid.current) return this
    return systemGlass(20.dp, Modifier).background(Color.Black.copy(alpha = 0.46f), CAPSULE).padding(horizontal = 6.dp)
}

@Composable
private fun Controls(state: AppState, watching: Watching, side: Side?, toggle: (Side) -> Unit, hold: (Boolean) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // What a key or two fingers do as well goes first where there is little room.
    val wide = maxWidth >= ROOMY
    val overVideo = watching.phase == Phase.Playing
    if (overVideo) Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))))
    // The window's own buttons are at the left on a Mac, except on the whole screen.
    val start = if (LocalChrome.current != null && !state.fullScreen) 92.dp else 16.dp
    Row(Modifier.fillMaxWidth().padding(start = start, end = 16.dp, top = 8.dp).playerGlass(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Press(Icons.Back, R.string.player_cd_back) { state.back() }
        Column(Modifier.weight(1f)) {
            val episode = watching.episode
            Text(watching.media.userPreferredName, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (episode != null) {
                val number = text(R.string.episode_n, episode.number)
                Text(if (episode.title == number || episode.title == episode.number) number else "$number  ${episode.title}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (overVideo) {
            if (watching.skips.isNotEmpty() && PlayerButtons.AutoSkip.shown) {
                var on by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AutoSkipOPED)) }
                Press(if (on) Icons.Forward else Icons.SkipsNothing, if (on) R.string.player_cd_auto_skip_on else R.string.player_cd_auto_skip_off) {
                    on = !on
                    PrefManager.setVal(PrefName.AutoSkipOPED, on)
                    snackString(text(if (on) R.string.auto_skip else R.string.disabled_auto_skip))
                }
            }
            if (!watching.isOwnFile) Press(Icons.Download, R.string.download) { state.downloads.video(watching) }
            if (PlayerButtons.Screenshot.shown) Press(Icons.Screenshot, R.string.player_cd_screenshot) { watching.screenshot() }
            if (PlayerButtons.SleepTimer.shown) Sleep(watching)
        }
        if (!watching.isOwnFile) Press(Icons.Source, R.string.player_cd_source, on = watching.changing != null, press = watching::changeStream)
        if (PlayerButtons.EpisodeList.shown) Press(Icons.AnimeList, R.string.player_episode_list, on = side == Side.EPISODES) { toggle(Side.EPISODES) }
    }
    if (!overVideo) return@BoxWithConstraints
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))).padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = 10.dp),
    ) {
        SeekBar(watching, hold)
        Row(Modifier.fillMaxWidth().playerGlass(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Press(Icons.Previous, R.string.player_cd_prev, enabled = watching.neighbour(-1) != null, press = watching::previous)
            BigPlay(watching, 44.dp)
            Press(Icons.Next, R.string.player_cd_next, enabled = watching.neighbour(1) != null) { watching.next() }
            Press(if (watching.muted || watching.volume == 0f) Icons.Silent else Icons.Loud, R.string.volume, press = watching::toggleMute)
            if (wide) Bar(if (watching.muted) 0f else watching.volume / 100f, Modifier.width(84.dp), hold, MaterialTheme.colorScheme.primary) { watching.setLoudness(it * 100f) }
            if (watching.volume > 100f && !watching.muted) Text("${watching.volume.roundToInt()} %", Modifier.padding(start = 4.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            Text("${clock(watching.placeShown)} / ${clock(watching.duration)}", Modifier.padding(start = 12.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            if (wide && watching.quality > 0 && PlayerButtons.VideoInfo.shown) Text(text(R.string.video_quality, watching.quality), Modifier.padding(start = 8.dp), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Spacer(Modifier.weight(1f))
            val skip = WatchedEpisode.skipSeconds
            if (wide && skip > 0) Words("+$skip") { watching.seekBy(skip) }
            Press(if (watching.subtitle == SubtitlePick.Off) Icons.NoSubtitles else Icons.Subtitles, R.string.player_cd_subtitles, on = side == Side.TRACKS) { toggle(Side.TRACKS) }
            if (PlayerButtons.Audio.shown) Sound(watching)
            val speeds = watching.speeds
            if (PlayerButtons.Speed.shown) Choices(speeds.map(::times), speeds.indexOf(watching.speed), { watching.changeSpeed(speeds[it]) }) { Words(times(watching.speed), it) }
            // In a window the picture has the window's shape already.
            if (PlayerButtons.Scaling.shown && (state.fullScreen || LocalChrome.current == null && !windowSystem.fitsVideo)) Choices(SCALES.map { text(it) }, watching.fills.ordinal, { watching.fill(ResizeMode.entries[it]) }) {
                Press(Icons.Scaling, R.string.player_cd_scaling, press = it)
            }
            if (windowSystem.floats && PrefManager.getVal(PrefName.Pip)) Press(Icons.Float, R.string.player_cd_pip) { state.fullScreen = false; watching.small = true }
            Press(if (state.fullScreen) Icons.Small else Icons.Full, R.string.full) { state.fullScreen = !state.fullScreen }
        }
    }
}

/** Round while it waits to be pressed, squarer while it plays. */
@Composable
private fun BigPlay(watching: Watching, size: Dp) {
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val corner by animateFloatAsState(if (watching.paused) 0.5f else 0.34f, moving())
    Box(
        Modifier.padding(horizontal = 4.dp).lifts(mouse, gives = 0.16f).size(size).clip(RoundedCornerShape(size * corner.coerceIn(0f, 0.5f))).background(colors.primary).clickable(mouse, null, role = Role.Button, onClick = watching::togglePause),
        Alignment.Center,
    ) { PlayPause(plays = !watching.paused, text(if (watching.paused) R.string.theme_play else R.string.theme_pause), Modifier.size(size * 0.72f), colors.onPrimary) }
}

private val SCALES = listOf(R.string.player_scale_original, R.string.player_scale_zoom, R.string.player_scale_stretch)

@Composable
private fun Sleep(watching: Watching) {
    val names = SleepTimer.CHOICES_MINUTES.map { if (it == 0) text(R.string.sleep_timer_off) else if (it < 0) text(R.string.sleep_timer_end_of_episode) else text(R.string.sleep_timer_minutes, it) }
    val on = watching.sleeps != SleepTimer.Mode.Off
    Choices(names.toList(), watching.sleepChoice, { watching.sleepIn(SleepTimer.CHOICES_MINUTES[it]) }) { Press(Icons.Time, R.string.sleep_timer, on = on, press = it) }
}

/** In the corner there is room for the most needed only. */
@Composable
private fun SmallControls(watching: Watching, hold: (Boolean) -> Unit) = Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
    Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Press(Icons.Full, R.string.player_cd_back) { watching.small = false } }
    Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Press(Icons.Previous, R.string.player_cd_prev, enabled = watching.neighbour(-1) != null, press = watching::previous)
        BigPlay(watching, 48.dp)
        Press(Icons.Next, R.string.player_cd_next, enabled = watching.neighbour(1) != null) { watching.next() }
    }
    Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp)) { SeekBar(watching, hold) }
}

/**
 * Two fingers up and down change the volume, to the side they go through the video. Whichever came first holds until they are lifted.
 * A mouse's wheel does the same, with Shift to the side. It is told by its whole notches, which each go further than fingers do.
 */
private fun Modifier.twoFingers(watching: Watching) = pointerInput(watching) {
    awaitPointerEventScope {
        var last = 0L
        var through = false
        var notches = false
        while (true) {
            val event = awaitPointerEvent()
            if (event.type != PointerEventType.Scroll || watching.phase != Phase.Playing) continue
            val by = event.changes.first().scrollDelta
            if (by == Offset.Zero) continue
            val now = event.changes.first().uptimeMillis
            val whole = by.x % 1f == 0f
            if (now - last > AXIS_MS) { through = abs(by.x) > abs(by.y); notches = whole } else if (!whole) notches = false
            last = now
            when {
                !through -> watching.setLoudness(watching.volume - by.y * 2f)
                by.x == 0f -> Unit
                notches -> watching.aimBy((by.x * NOTCH_MS).toLong())
                else -> watching.seekTo(watching.position + (by.x * 1000).toLong(), exact = false)
            }
            event.changes.forEach { it.consume() }
        }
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
internal fun Press(icon: ImageVector, name: Int, enabled: Boolean = true, on: Boolean = false, press: () -> Unit) = Pressed(Modifier.size(40.dp), enabled, on, press) {
    // Another icon grows out of the one before.
    AnimatedContent(icon, transitionSpec = { fadeIn(fading()) + scaleIn(moving(), 0.5f) togetherWith fadeOut(fading()) + scaleOut(fading(), 0.5f) }) {
        Icon(it, text(name), Modifier.size(24.dp), tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f))
    }
}

/** It gives way while it is pressed and springs back, like everything in the app. */
@Composable
internal fun Pressed(modifier: Modifier, enabled: Boolean = true, on: Boolean = false, press: () -> Unit, content: @Composable () -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val over by mouse.collectIsHoveredAsState()
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (on) colors.secondaryContainer else if (over && enabled) Color.White.copy(alpha = 0.1f) else Color.Transparent, fading())
    Box(
        (if (enabled) Modifier.lifts(mouse, gives = 0.16f) else Modifier).then(modifier).clip(if (on) RoundedCornerShape(12.dp) else CAPSULE).background(back).clickable(mouse, null, enabled, role = Role.Button, onClick = press),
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
        Bar(pulled ?: (watching.placeShown.toFloat() / length), Modifier.fillMaxWidth().align(Alignment.BottomCenter), { on ->
            hold(on)
            if (!on) pulled?.let { watching.seekTo((it * length).toLong()); pulled = null }
        }, color, handle = true, behind = {
            fun span(from: Float, to: Float, shade: Color) = drawRect(shade, Offset(size.width * from.coerceIn(0f, 1f), 0f), Size(size.width * (to - from).coerceIn(0f, 1f), size.height))
            span(0f, watching.loadedTo.toFloat() / length, Color.White.copy(alpha = 0.22f))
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
        if (handle || over || held) Canvas(Modifier.fillMaxSize()) {
            val pin = Size(4.dp.toPx(), (if (held) 22 else 18).dp.toPx())
            drawRoundRect(color, Offset((size.width * value.coerceIn(0f, 1f) - pin.width / 2).coerceIn(0f, size.width - pin.width), center.y - pin.height / 2), pin, CornerRadius(pin.width / 2))
        }
    }
}

@Composable
internal fun Question(words: Int, modifier: Modifier, answer: (Boolean) -> Unit) = Row(modifier.clip(CAPSULE).background(DIM).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Text(text(words), color = Color.White, style = MaterialTheme.typography.labelLarge)
    Capsule(text(R.string.no), true, FAINT, Color.White) { answer(false) }
    Capsule(text(R.string.yes), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { answer(true) }
}

/** What lies over and beside a video is always dark, in the theme's colours. */
@Composable
internal fun OnDark(state: AppState, dark: Boolean = true, content: @Composable () -> Unit) = MaterialTheme(remember(state.look, systemColour, dark) { colours(state.look.theme, dark, black = false, systemColour) }, typography = MaterialTheme.typography) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { content() }
}

/** The same list as before the video, which goes on meanwhile. */
@Composable
private fun SourceColumn(watching: Watching, phase: Phase.Choosing) {
    val filters = rememberSourceListState(watching.media.id)
    SourceHeader(watching, works = phase.more, close = watching::leaveList, filters = filters, phase = phase)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 16.dp), Arrangement.spacedBy(2.dp)) { SourceList(watching, phase, filters) }
}

/** All episodes, with the one that plays in view. */
@Composable
private fun EpisodeColumn(watching: Watching, close: () -> Unit) {
    val now by watching.titles.state.collectAsState()
    val at = now.episodes.indexOfFirst { it.key == watching.key }
    val list = rememberLazyListState(maxOf(0, at - 1))
    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 16.dp, end = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(text(R.string.eps), style = MaterialTheme.typography.titleMedium)
        Round(Icons.Close, text(R.string.close), press = close)
    }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        items(now.episodes, { it.key }) { EpisodeRow(it, watching) }
    }
}

@Composable
private fun EpisodeRow(episode: WatchTitle.Shown, watching: Watching) {
    val plays = episode.key == watching.key
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (plays) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable(!plays, role = Role.Button) { watching.open(episode.key) }.padding(8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        AsyncImage(picture(episode.picture?.url ?: watching.media.banner ?: watching.media.cover, 240, 135), null, Modifier.width(112.dp).aspectRatio(16f / 9).clip(RoundedCornerShape(8.dp)).background(FAINT), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            val number = text(R.string.episode_n, episode.number)
            val named = episode.title != number && episode.title != episode.number
            if (named) Text(number, color = if (plays) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            Text(if (named) episode.title else number, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The keys that video players share. True when one was meant for the player. */
fun Watching.key(event: KeyEvent, state: AppState): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed) return false
    // Before the video it is a page like any other.
    if (!onVideo) return false
    when (event.key) {
        Key.Escape -> if (small) small = false else if (changing != null) leaveList() else if ((upNext as? UpNextState.Shown)?.ring != null) stayHere() else if (state.fullScreen) state.fullScreen = false else return false
        Key.F -> if (small) small = false else state.fullScreen = !state.fullScreen
        else -> if (phase != Phase.Playing) return false else when (event.key) {
            Key.Spacebar, Key.K -> togglePause()
            Key.DirectionLeft, Key.J -> seekBy(-WatchedEpisode.seekSeconds)
            Key.DirectionRight, Key.L -> seekBy(WatchedEpisode.seekSeconds)
            Key.DirectionUp -> setLoudness(volume + 5f)
            Key.DirectionDown -> setLoudness(volume - 5f)
            Key.M -> toggleMute()
            Key.N -> next()
            Key.P -> previous()
            Key.I -> { state.fullScreen = false; if (windowSystem.floats) small = !small }
            Key.C -> screenshot()
            Key.S -> part?.let(::skip) ?: seekBy(WatchedEpisode.skipSeconds)
            Key.LeftBracket -> changeSpeed(-1)
            Key.RightBracket -> changeSpeed(1)
            else -> return false
        }
    }
    return true
}
