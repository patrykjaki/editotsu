@file:OptIn(ExperimentalFoundationApi::class)

package ani.dantotsu.desktop.reader

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ContextMenuDataProvider
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.LocalTextContextMenu
import androidx.compose.foundation.text.TextContextMenu
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.MenuEntry
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.LocalCalm
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.text
import ani.dantotsu.media.novel.BookPart
import ani.dantotsu.media.novel.BookText
import ani.dantotsu.media.novel.novelreader.NovelLook
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private val LEAST_EDGE = 28.dp
private val TOP = 64.dp
private val BOTTOM = 56.dp
private val BETWEEN = 56.dp

/** Two columns narrower than this are read worse than one. */
private val LEAST_COLUMN = 380.dp

/** This part of the window at its sides turns the page. */
private const val SIDES = 0.16f

/** What can be done with selected words. */
internal class WordActions(val dictionary: (String) -> Unit, val translate: (String) -> Unit, val aloud: ((String) -> Unit)?)

@Composable
internal fun NovelPages(reading: NovelReading, ink: Color, actions: WordActions, press: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val print = remember(reading.type, reading.settings, ink, accent) { NovelPrint.of(reading.type, reading.settings, ink, accent) }
    val browser = LocalUriHandler.current
    val linked = remember { LongArray(1) }
    val follow = { link: String -> linked[0] = System.currentTimeMillis(); reading.follow(link)?.let(browser::openUri); Unit }
    val usual = LocalTextContextMenu.current
    val menu = remember(usual, actions) {
        object : TextContextMenu {
            @Composable
            override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) = ContextMenuDataProvider({
                val words = textManager.selectedText.text.trim()
                if (words.isEmpty()) emptyList() else listOfNotNull(
                    MenuEntry(text(R.string.novel_dictionary), "character.book.closed") { actions.dictionary(words) },
                    MenuEntry(text(R.string.translate_sheet_title), "translate") { actions.translate(words) },
                    actions.aloud?.let { MenuEntry(text(R.string.reader_tts), "speaker.wave.2") { it(words) } },
                )
            }) { usual.Area(textManager, state, content) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().pointerInput(reading) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val since = System.currentTimeMillis()
            var gone = Offset.Zero
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                gone += change.position - change.previousPosition
                if (!change.pressed) break
            }
            // Who selects words drags, and a link does something else.
            if (gone.getDistance() > viewConfiguration.touchSlop || linked[0] >= since) return@awaitEachGesture
            val at = down.position.x / size.width
            if (reading.isPaged && at < SIDES) reading.step(-1) else if (reading.isPaged && at > 1 - SIDES) reading.step(1) else press()
        }
    }) {
        val text = reading.textOf(reading.file)
        if (text == null) Box(Modifier.fillMaxSize(), Alignment.Center) { if (reading.state(reading.file) == Waiting.FAILED) Failure(R.string.failed_to_load, R.string.retry, ink, reading::retry) else Working(72.dp) }
        else CompositionLocalProvider(LocalTextContextMenu provides menu, LocalTextSelectionColors provides TextSelectionColors(accent, accent.copy(alpha = 0.35f))) {
            if (reading.isPaged) Paged(reading, print, ink, follow, maxWidth, maxHeight) else Scrolled(reading, text, print, follow, maxWidth, maxHeight)
        }
    }
}

@Composable
private fun edge(reading: NovelReading, wide: Dp) = maxOf(LEAST_EDGE, wide * 0.06f * NovelLook.marginFactor(reading.settings.margin).toFloat()).coerceAtMost(wide * 0.3f)

@Composable
private fun Paged(reading: NovelReading, print: NovelPrint, ink: Color, follow: (String) -> Unit, wide: Dp, high: Dp) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(0)
    val edge = edge(reading, wide)
    val most = reading.settings.maxInlineSize.dp
    val half = (wide - edge * 2 - BETWEEN) / 2
    val two = when (reading.settings.dualPageMode) { DualPageModes.No -> false; DualPageModes.Automatic -> wide > high && half >= LEAST_COLUMN; DualPageModes.Force -> true }
    val column = with(density) { minOf(if (two) half else wide - edge * 2, most).coerceAtLeast(120.dp).roundToPx() }
    val tall = with(density) { minOf(high - TOP - BOTTOM, reading.settings.maxBlockSize.dp).coerceAtLeast(120.dp).roundToPx() }
    val columns = if (two) 2 else 1
    val room = listOf(print, column, tall, columns)
    for (file in listOf(reading.file, reading.file + 1, reading.file - 1)) androidx.compose.runtime.key(file) {
        val text = reading.textOf(file)
        // Pictures change what fits on a page once one knows how large they are.
        val sizes = text?.parts.orEmpty().filterIsInstance<BookPart.Picture>().associate { one -> one.address to reading.picture(file, one.address)?.let { IntSize(it.width, it.height) } }
        LaunchedEffect(text, room, sizes) { if (text != null) reading.lay(file, print.pages(text, column, tall, measurer, density) { sizes[it] }, columns) }
    }
    if (reading.spread == null) return Box(Modifier.fillMaxSize(), Alignment.Center) { Working(48.dp) }
    Turned(reading, reading::spread, reading::beside, reading::to, reading::flips, vertical = false, reversed = false, wide, high) { spread ->
        val text = reading.textOf(spread.file)
        val pages = reading.pages(spread.file)
        if (text != null && pages != null) SelectionContainer(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(top = TOP, bottom = BOTTOM), Arrangement.spacedBy(BETWEEN, Alignment.CenterHorizontally)) {
                repeat(columns) { at -> Box(Modifier.width(with(density) { column.toDp() }).fillMaxHeight()) { pages.getOrNull(spread.first + at)?.let { OnePage(reading, spread.file, text, it, print, follow, column, tall) } } }
            }
        }
        // As at the foot of a printed page.
        if (pages != null) Row(Modifier.fillMaxSize().padding(bottom = 20.dp), Arrangement.spacedBy(BETWEEN, Alignment.CenterHorizontally), Alignment.Bottom) {
            repeat(columns) { at ->
                Box(Modifier.width(with(density) { column.toDp() }), Alignment.Center) { if (spread.first + at < pages.size) Text("${spread.first + at + 1}", color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
private fun OnePage(reading: NovelReading, file: Int, text: BookText, page: NovelPage, print: NovelPrint, follow: (String) -> Unit, wide: Int, high: Int) = Column(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    page.slices.forEach { slice ->
        Spacer(Modifier.height(with(density) { slice.space.toDp() }))
        Box(Modifier.fillMaxWidth().height(with(density) { slice.height.toDp() }).clipToBounds()) {
            // All of its lines are laid out, and the page shows those that belong to it.
            Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).offset { IntOffset(0, -slice.top) }) { PartView(reading, file, text, slice.part, print, follow, wide, high) }
        }
    }
}

@Composable
private fun PartView(reading: NovelReading, file: Int, text: BookText, at: Int, print: NovelPrint, follow: (String) -> Unit, wide: Int, high: Int) {
    val density = LocalDensity.current
    when (val part = text.parts[at]) {
        is BookPart.Words -> {
            val said = reading.spoken?.takeIf { it.file == file && it.part == at }?.let { it.from..<it.to }
            val latest by rememberUpdatedState(follow)
            val words = remember(part, print, said) { print.words(part, { latest(it) }, said) }
            val inset = print.inset(part)
            Box(Modifier.fillMaxWidth()) {
                if (part.kind == BookPart.Kind.QUOTE) Box(Modifier.matchParentSize()) { Box(Modifier.offset(inset / 3).width(3.dp).fillMaxHeight().clip(CircleShape).background(print.accent.copy(alpha = 0.5f))) }
                BasicText(words, Modifier.padding(start = inset).fillMaxWidth(), print.style(part))
            }
        }
        is BookPart.Picture -> {
            val picture = reading.picture(file, part.address)
            val size = print.fits(picture?.let { IntSize(it.width, it.height) }, wide, high, density)
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                Box(Modifier.size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() }).clip(cardShape(12.dp)).then(if (picture == null) Modifier.background(print.ink.copy(alpha = 0.06f)) else Modifier), Alignment.Center) {
                    if (picture != null) Image(picture, part.words.ifEmpty { null }, Modifier.fillMaxSize())
                    else if (part.words.isNotEmpty()) Text(part.words, Modifier.padding(16.dp), color = print.ink.copy(alpha = 0.6f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        BookPart.Rule -> Row(Modifier.fillMaxWidth().height(with(density) { (print.size * print.line).let { it.dp } }), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            repeat(3) { Box(Modifier.size(5.dp).clip(CircleShape).background(print.accent)) }
        }
    }
}

/** One chapter as one long page, with the way to the next one at its end. */
@Composable
private fun Scrolled(reading: NovelReading, text: BookText, print: NovelPrint, follow: (String) -> Unit, wide: Dp, high: Dp) {
    val density = LocalDensity.current
    val calm = LocalCalm.current
    val list = androidx.compose.runtime.key(reading.file) { rememberLazyListState(text.partAt(reading.at)) }
    val edge = edge(reading, wide)
    val column = minOf(wide - edge * 2, reading.settings.maxInlineSize.dp)
    val across = with(density) { column.roundToPx() }
    val tall = with(density) { high.toPx() }
    // Only after the place one wants to be at was reached it is known where one is.
    val settled = remember(reading.file) { mutableStateOf(-1) }
    LaunchedEffect(list, reading.turn, print) {
        if (text.length > 0 && reading.at >= text.length - 1) {
            list.scrollToItem(text.parts.size)
            withFrameNanos { }
            list.scrollBy(tall)
        } else {
            val part = text.partAt(reading.at)
            list.scrollToItem(part)
            // Into the middle of a long one.
            val inside = (reading.at - text.starts[part]).toFloat() / with(BookText) { text.parts.getOrNull(part)?.length ?: 1 }
            withFrameNanos { }
            list.layoutInfo.visibleItemsInfo.find { it.index == part }?.let { list.scrollBy(it.size * inside - if (part == 0) 0f else tall * 0.12f) }
        }
        settled.value = reading.turn
    }
    LaunchedEffect(list) {
        snapshotFlow { if (settled.value != reading.turn) null else list.layoutInfo.visibleItemsInfo.map { Triple(it.index, it.offset, it.size) } to list.canScrollForward }.collectLatest { shown ->
            val (items, more) = shown ?: return@collectLatest
            val parts = items.filter { it.first < text.parts.size && it.third > 0 }
            fun letter(item: Triple<Int, Int, Int>, y: Float) = text.starts[item.first] + ((text.starts[item.first + 1] - text.starts[item.first]) * ((y - item.second) / item.third).coerceIn(0f, 1f)).toInt()
            val first = parts.find { it.second + it.third > tall * 0.12f } ?: parts.lastOrNull() ?: return@collectLatest
            val at = letter(first, tall * 0.12f)
            reading.onScreen = at..letter(parts.last(), tall * 0.85f)
            reading.arrive(reading.file, minOf(at, maxOf(0, text.length - 1)), !more)
        }
    }
    LaunchedEffect(list, reading.push, settled.value) { if (settled.value == reading.turn && reading.push.second > pushed(reading)) { seen[reading] = reading.push.second; (reading.push.first * (tall - with(density) { (TOP + BOTTOM).toPx() })).let { if (calm) list.scrollBy(it) else list.animateScrollBy(it, spring(Spring.DampingRatioNoBouncy, 380f)) } } }
    LaunchedEffect(list, reading.scrolls, reading.type.speed) {
        if (!reading.scrolls) return@LaunchedEffect
        // On the phone it counts pixels, of which one has about two and a half to a dp.
        val speed = with(density) { (reading.type.speed * 60 / 2.5f / 3).dp.toPx() }
        var before = withFrameNanos { it }
        var rest = 0f
        while (list.canScrollForward) {
            val now = withFrameNanos { it }
            rest += speed * (now - before).coerceAtMost(50_000_000L) / 1e9f
            before = now
            rest -= list.scrollBy(rest)
            if (abs(rest) > 4f) rest = 0f
        }
        // Time to read the last lines.
        delay(END_MS)
        if (reading.file < reading.book.files - 1) reading.turn(1) else reading.scrolls = false
    }
    SelectionContainer(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = TOP, bottom = BOTTOM), horizontalAlignment = Alignment.CenterHorizontally) {
            items(text.parts.size, { it }) { at ->
                Box(Modifier.width(column).padding(top = print.space(text, at))) { PartView(reading, reading.file, text, at, print, follow, across, (tall * 0.85f).roundToInt()) }
            }
            item("end") { Box(Modifier.width(column).padding(top = 48.dp, bottom = 24.dp), Alignment.Center) { NextChapter(reading, print.ink) } }
        }
    }
}

private val seen = java.util.WeakHashMap<NovelReading, Int>()
private fun pushed(reading: NovelReading) = seen[reading] ?: 0
private const val END_MS = 2_500L

@Composable
private fun NextChapter(reading: NovelReading, ink: Color) {
    val next = reading.book.chapters.firstOrNull { it.file > reading.file }
    Column(Modifier.widthIn(max = 460.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        if (next == null) Text(text(R.string.transition_no_next), color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.titleSmall)
        else {
            Text(text(R.string.transition_next), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text(next.name, color = ink, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Capsule(text(R.string.transition_read_next), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Icons.Next) { reading.turn(1) }
        }
    }
}
