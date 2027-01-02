package ani.dantotsu.desktop.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.discord.rpc.DesktopDiscordPresence
import ani.dantotsu.desktop.ActionMenu
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.LocalChrome
import ani.dantotsu.desktop.Opened
import ani.dantotsu.desktop.controlShape
import ani.dantotsu.desktop.fading
import ani.dantotsu.desktop.moving
import ani.dantotsu.desktop.player.Bar
import ani.dantotsu.desktop.player.DIM
import ani.dantotsu.desktop.player.EPISODES_WIDTH
import ani.dantotsu.desktop.player.LEAVES_MS
import ani.dantotsu.desktop.player.OnDark
import ani.dantotsu.desktop.player.Press
import ani.dantotsu.desktop.player.Question
import ani.dantotsu.desktop.text
import ani.dantotsu.desktop.windowSystem
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data

/** The mouse this near to the upper or lower edge brings the controls. */
private val EDGE = 72.dp
private val GRAY = Color(0xFF222222)

@Composable
fun ReaderPage(state: AppState, reading: Reading, closes: Boolean = true, side: Side? = null) {
    DisposableEffect(reading) {
        // Another page can lie over this one; coming back, it is as it was.
        onDispose { if (closes && state.opened.none { it is Opened.Read }) reading.close() }
    }
    val discordToken = remember(reading) { DesktopDiscordPresence.createMangaToken() }
    val currentChapter = (reading.leaf as? Leaf.Pages)?.chapter
        ?: if (reading.pages > 0) reading.chapter else reading.chapters.firstOrNull()
    LaunchedEffect(reading, currentChapter?.number, currentChapter?.title) {
        if (currentChapter != null) {
            DesktopDiscordPresence.publishManga(
                token = discordToken,
                media = reading.media,
                chapterNumber = currentChapter.number,
                chapterTitle = currentChapter.title,
            )
        }
    }
    DisposableEffect(discordToken) {
        onDispose { DesktopDiscordPresence.clear(discordToken) }
    }
    val usual = MaterialTheme.colorScheme.surface
    ReaderFrame(
        state, when (reading.settings.backgroundColor) { 1 -> Color.Black; 2 -> GRAY; 3 -> Color.White; else -> usual }, reading.settings.keepScreenOn,
        stays = reading.asks != null || reading.leaf == null, hint = if (!reading.settings.hidePageNumbers && reading.pages > 0) place(reading) else null,
        side, Side.CHAPTERS, top = { open, toggle -> TopBar(state, reading, open, toggle) }, bottom = if (reading.pages > 0) ({ hold -> BottomBar(reading, hold) }) else null,
        drawer = { shown, choose, close -> ReaderDrawer(state, reading, shown, choose, close) }, over = {
            if (reading.asks != null) {
                // Who leaves without an answer sees only the question.
                if (reading.insists) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
                Question(R.string.auto_update_reader, Modifier.align(if (reading.insists) Alignment.Center else Alignment.TopCenter).padding(top = if (reading.insists) 0.dp else 72.dp)) { yes ->
                    val leaves = reading.insists
                    reading.answer(yes)
                    if (leaves) state.back()
                }
            }
        },
    ) { touch -> Pages(reading, touch) }
}

/**
 * What all readers have: pages on [back], with bars over them that come and go, and a column beside them for one of the [S]. The bars
 * stay while [stays]; without them [hint] says where one is.
 */
@Composable
internal fun <S : Any> ReaderFrame(
    state: AppState, back: Color, awake: Boolean, stays: Boolean, hint: String?, side: S?, usual: S,
    top: @Composable (S?, (S) -> Unit) -> Unit, bottom: (@Composable ((Boolean) -> Unit) -> Unit)?,
    drawer: @Composable (S, (S) -> Unit, () -> Unit) -> Unit, over: @Composable BoxScope.() -> Unit = {}, pages: @Composable (() -> Unit) -> Unit,
) {
    val chrome = LocalChrome.current
    DisposableEffect(chrome) {
        chrome?.watching(true)
        onDispose { chrome?.watching(false); chrome?.keepAwake(false); windowSystem.keepAwake(false) }
    }
    LaunchedEffect(chrome, awake) { chrome?.keepAwake(awake); windowSystem.keepAwake(awake) }
    var shown by remember { mutableStateOf(true) }
    var near by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(side) }
    var last by remember { mutableStateOf(side ?: usual) }
    LaunchedEffect(Unit) { delay(LEAVES_MS); if (touched == 0) shown = false }
    val controls = shown || near || held || stays
    LaunchedEffect(chrome, controls) { chrome?.windowButtons(controls) }
    BoxWithConstraints(Modifier.fillMaxSize().background(back).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).let { event -> near = event.type != PointerEventType.Exit && event.changes.first().position.y.let { it < EDGE.toPx() || it > size.height - EDGE.toPx() } }
        }
    }) {
        // In a window the pages make room, on the whole screen the column lies over them.
        val beside = !state.fullScreen && maxWidth >= 900.dp
        val out by animateFloatAsState(if (open != null) 1f else 0f, fading())
        open?.let { last = it }
        Box(Modifier.fillMaxSize().padding(end = if (beside) EPISODES_WIDTH * out else 0.dp)) {
            OnDark(state, dark = back.luminance() < 0.5f) {
                pages { touched++; shown = !controls || near }
                if (!controls && hint != null) Text(
                    hint, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).clip(CAPSULE).background(DIM).padding(horizontal = 10.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelMedium,
                )
            }
            OnDark(state) {
                AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter), fadeIn(fading()) + slideInVertically(moving()) { -it / 3 }, fadeOut(fading()) + slideOutVertically(fading()) { -it / 3 }) {
                    top(open) { open = if (open == it) null else it }
                }
                AnimatedVisibility(controls && bottom != null, Modifier.align(Alignment.BottomCenter), fadeIn(fading()) + slideInVertically(moving()) { it / 3 }, fadeOut(fading()) + slideOutVertically(fading()) { it / 3 }) {
                    bottom?.invoke { held = it }
                }
                over()
            }
        }
        if (out > 0f) Box(Modifier.align(Alignment.CenterEnd).offset { IntOffset(((1f - out) * EPISODES_WIDTH.toPx()).roundToInt(), 0) }.width(EPISODES_WIDTH).fillMaxHeight()) {
            OnDark(state) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (beside) 1f else 0.96f)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
                    drawer(last, { open = it }) { open = null }
                }
            }
        }
    }
}

private fun place(reading: Reading) = "${here(reading)} / ${reading.pages}"

/** "3", or "3-4" while two pages lie beside each other. */
private fun here(reading: Reading) = reading.shown.let { if (it.first == it.last) "${it.first + 1}" else "${it.first + 1}-${it.last + 1}" }

/** Solid, as the pages under it are mostly white. */
@Composable
internal fun Floating(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.shadow(6.dp, controlShape).clip(controlShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), controlShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 6.dp, vertical = 4.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically, content,
)

@Composable
private fun TopBar(state: AppState, reading: Reading, side: Side?, toggle: (Side) -> Unit) {
    val from = reading.titles.state.value.from
    val source = from.sources.getOrNull(from.source).takeIf { PrefManager.getVal(PrefName.ShowSource) }
    ReaderTop(state, reading.chapter.displayName(), listOfNotNull(reading.media.userPreferredName, source).joinToString(" • ")) {
        if (!reading.isPaged) Press(if (reading.scrolls) Icons.Pause else Icons.Scroll, R.string.reader_play_pause, on = reading.scrolls) { reading.scrolls = !reading.scrolls }
        Press(Icons.MangaList, R.string.chaps, on = side == Side.CHAPTERS) { toggle(Side.CHAPTERS) }
        Press(Icons.Tiles, R.string.reader_pages, on = side == Side.PAGES) { toggle(Side.PAGES) }
        Press(Icons.Settings, R.string.reader_settings, on = side == Side.LAYOUT) { toggle(Side.LAYOUT) }
    }
}

@Composable
internal fun ReaderTop(state: AppState, name: String, about: String, buttons: @Composable RowScope.() -> Unit) = Row(
    // The window's own buttons are at the left on a Mac, except on the whole screen.
    Modifier.fillMaxWidth().padding(start = if (LocalChrome.current != null && !state.fullScreen) 92.dp else 12.dp, end = 12.dp, top = 10.dp),
    Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Floating(Modifier.weight(1f, fill = false)) {
        Press(Icons.Back, R.string.player_cd_back) { state.back() }
        Column(Modifier.widthIn(max = 420.dp).padding(start = 4.dp, end = 18.dp)) {
            Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.width(12.dp))
    Floating {
        buttons()
        Press(if (state.fullScreen) Icons.Small else Icons.Full, R.string.full) { state.fullScreen = !state.fullScreen }
    }
}

/** The chapters around this one and the pages of it, in the direction one reads. */
@Composable
private fun BottomBar(reading: Reading, hold: (Boolean) -> Unit) = Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Alignment.Center) {
    val turned = reading.isReversed
    Floating(Modifier.widthIn(max = 760.dp)) {
        val (left, right) = if (turned) 1 to -1 else -1 to 1
        Beside(reading, left, Icons.Previous)
        if (reading.settings.hideScrollBar || reading.pages < 2) Spacer(Modifier.weight(1f)) else {
            val end = reading.pages - 1
            Count(if (turned) "${reading.pages}" else here(reading))
            // Who reads to the left fills it from the right.
            Bar(reading.page.toFloat() / end, Modifier.weight(1f).graphicsLayer { scaleX = if (turned) -1f else 1f }, hold, MaterialTheme.colorScheme.primary, handle = true) { part ->
                val at = (part * end).roundToInt()
                if (at != reading.page) reading.show(at)
            }
            Count(if (turned) here(reading) else "${reading.pages}")
        }
        Beside(reading, right, Icons.Next)
    }
}

@Composable
internal fun Count(number: String) = Text(number, Modifier.widthIn(min = 28.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)

@Composable
private fun Beside(reading: Reading, by: Int, icon: ImageVector) =
    Press(icon, if (by > 0) R.string.next else R.string.previous, enabled = reading.neighbour(reading.chapter, by) != null) { reading.turn(by) }

/** What the phone offers when a page is held. */
@Composable
internal fun PageMenu(reading: Reading, chapter: MangaChapter, at: Int, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    ActionMenu({
        val file = reading.image(chapter, at)?.let { reading.pictures.of(it).file }
        listOfNotNull(
            file?.let { Triple(text(R.string.save), "square.and.arrow.down") { scope.launch { save(reading, chapter, at, it) }; Unit } },
            Triple(text(R.string.transition_read_next), "forward.end") { reading.turn(1) },
            Triple(text(R.string.transition_read_previous), "backward.end") { reading.turn(-1) },
        )
    }, content)
}

private suspend fun save(reading: Reading, chapter: MangaChapter, at: Int, file: ByteArray) {
    val ending = runCatching { Data.makeFromBytes(file).use { data -> Codec.makeFromData(data).use { it.encodedImageFormat.name.lowercase() } } }.getOrNull() ?: "jpeg"
    val name = "${reading.media.userPreferredName} ${chapter.number} ${at + 1}".replace(Regex("""[/\\:*?"<>|]"""), " ").trim()
    val target = windowSystem.saveFile("$name.${if (ending == "jpeg") "jpg" else ending}") ?: return
    withContext(Dispatchers.IO) { target.writeBytes(file) }
}

/** The keys that readers share. True when one was meant for this one. */
fun Reading.key(event: KeyEvent, state: AppState): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || state.opened.lastOrNull() !is Opened.Read) return false
    // An arrow goes where it points, whatever direction one reads in.
    fun arrow(upright: Boolean, by: Int) {
        val along = upright == isVertical
        if (zoom.isOn && isPaged) { val far = zoom.room.minDimension * 0.15f * -by; zoom.move(if (upright) androidx.compose.ui.geometry.Offset(0f, far) else androidx.compose.ui.geometry.Offset(far, 0f)) }
        else if (isPaged) step(if (along || settings.direction == Directions.RIGHT_TO_LEFT) (if (isReversed) -by else by) else by)
        else if (along) push(0.16f * (if (isReversed) -by else by)) else step(by)
    }
    when (event.key) {
        Key.Escape -> if (zoom.isOn) zoom.reset() else if (state.fullScreen) state.fullScreen = false else return false
        Key.F -> state.fullScreen = !state.fullScreen
        Key.DirectionLeft -> arrow(false, -1)
        Key.DirectionRight -> arrow(false, 1)
        Key.DirectionUp -> arrow(true, -1)
        Key.DirectionDown -> arrow(true, 1)
        Key.Spacebar, Key.PageDown, Key.PageUp -> { val by = if (event.key == Key.PageUp || event.isShiftPressed) -1 else 1; if (isPaged) step(by) else push(0.9f * by) }
        Key.MoveHome -> show(0)
        Key.MoveEnd -> show(pages - 1)
        Key.N -> turn(1)
        Key.P -> turn(-1)
        Key.A -> if (isPaged) return false else scrolls = !scrolls
        Key.Equals, Key.Plus, Key.NumPadAdd -> zoom.by(1.25f)
        Key.Minus, Key.NumPadSubtract -> zoom.by(0.8f)
        Key.Zero -> zoom.reset()
        else -> return false
    }
    return true
}
