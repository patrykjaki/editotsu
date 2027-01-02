package ani.dantotsu.desktop.reader

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import ani.dantotsu.desktop.holdForPages
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import ani.dantotsu.R
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.LocalCalm
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.text
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.mangareader.PageOnScreen
import ani.dantotsu.media.manga.mangareader.PressPos
import ani.dantotsu.media.manga.mangareader.TapZones
import ani.dantotsu.media.manga.mangareader.tapZone
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.CurrentReaderSettings.ImageQuality
import ani.dantotsu.settings.CurrentReaderSettings.Layouts
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.reflect.KMutableProperty0
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Like a printed page, until its picture says otherwise. */
private const val USUAL_RATIO = 0.7f

/** A strip as wide as a computer's window would show a third of a page at once. */
private val STRIP_WIDTH = 860.dp
private val GAP = 16.dp
private const val TWICE_MS = 300L
private const val QUIET_MS = 110L

/** A swipe this far over the page, or quicker, turns it. */
private const val TURNS_AT = 0.16f
private val WHEEL = 10.dp

@Composable
internal fun Pages(reading: Reading, press: () -> Unit) {
    val scope = rememberCoroutineScope()
    val last = remember { longArrayOf(0L) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().pointerInput(reading) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).let { event -> reading.zoom.mouse = if (event.type == PointerEventType.Exit) Offset.Unspecified else event.changes.first().position }
        }
    }.pointerInput(reading) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var gone = Offset.Zero
            while (true) {
                val change = awaitPointerEvent().changes.first()
                val by = change.position - change.previousPosition
                gone += by
                if (reading.zoom.isOn && gone.getDistance() > viewConfiguration.touchSlop) { reading.zoom.move(by); change.consume() }
                if (!change.pressed) break
            }
            if (gone.getDistance() > viewConfiguration.touchSlop || currentEvent.changes.any { it.isConsumed }) return@awaitEachGesture
            val zones = if (reading.isPaged && !reading.zoom.isOn) TapZones[reading.settings.tapZones] ?: TapZones.EDGES else TapZones.OFF
            val side = tapZone(zones, down.position.x.toInt(), down.position.y.toInt(), size.width, reading.settings.direction)
            if (side != PressPos.CENTER) return@awaitEachGesture reading.flips(if ((side == PressPos.RIGHT) != (reading.settings.direction == Directions.BOTTOM_TO_TOP)) 1 else -1)
            val now = System.currentTimeMillis()
            press()
            if (now - last[0] < TWICE_MS) {
                last[0] = 0
                if (reading.zoom.isOn) reading.zoom.reset() else scope.launch { animate(1f, 2f) { to, _ -> reading.zoom.by(to / reading.zoom.scale, down.position) } }
            } else last[0] = now
        }
    }) {
        val roomy = maxWidth > maxHeight
        LaunchedEffect(roomy) { reading.room(roomy) }
        reading.zoom.room = androidx.compose.ui.geometry.Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        if (reading.leaf == null) Box(Modifier.fillMaxSize(), Alignment.Center) { if (reading.state(reading.chapter) == Waiting.FAILED) Failure(R.string.failed_to_load) { reading.retry(reading.chapter) } else Working(72.dp) }
        else if (reading.isPaged) Turned(reading, reading::leaf, reading::beside, reading::to, reading::flips, reading.isVertical, reading.isReversed, maxWidth, maxHeight, reading.zoom) { LeafView(reading, it, maxWidth, maxHeight) } else Strip(reading, maxWidth, maxHeight)
    }
}

/**
 * One [leaf] of [book] at a time. Two fingers pull it along, and it stays there until they are lifted. While this is there, [flips] turns
 * with the same motion.
 */
@Composable
internal fun <L : Any> Turned(
    book: Any, leaf: () -> L?, beside: (L, Int) -> L?, to: (L) -> Unit, flips: KMutableProperty0<(Int) -> Unit>, vertical: Boolean, reversed: Boolean,
    wide: Dp, high: Dp, zoom: Zoom? = null, view: @Composable (L) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val way = if (reversed) -1 else 1
    val length = with(LocalDensity.current) { (if (vertical) high else wide).toPx() }

    /** How far the next leaf is in, from -1 to 1. */
    val pulled = remember { mutableFloatStateOf(0f) }
    val runs = remember { arrayOfNulls<Job>(1) }
    fun settle(by: Int) {
        val now = leaf() ?: return
        val next = if (by == 0) null else beside(now, by)
        runs[0]?.cancel()
        runs[0] = scope.launch {
            if (!calm) animate(pulled.floatValue, if (next != null) by.toFloat() else 0f, animationSpec = spring(0.95f, 520f, 0.001f)) { at, _ -> pulled.floatValue = at }
            Snapshot.withMutableSnapshot {
                pulled.floatValue = 0f
                if (next != null) to(next)
            }
            if (next != null) zoom?.reset()
        }
    }
    DisposableEffect(book, vertical, way, calm) {
        val usual = flips.get()
        flips.set { by ->
            // Pressed again before it is there: that page counts as turned.
            val now = leaf()
            if (runs[0]?.isActive == true && abs(pulled.floatValue) > 0.02f && now != null) {
                runs[0]?.cancel()
                beside(now, if (pulled.floatValue > 0) 1 else -1)?.let(to)
                pulled.floatValue = 0f
            }
            settle(by)
        }
        onDispose { flips.set(usual) }
    }
    Box(Modifier.fillMaxSize().holdForPages(true).pointerInput(book, vertical, way) {
        awaitPointerEventScope {
            var quiet: Job? = null
            var fast = 0f
            var done = false
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val by = event.changes.first().scrollDelta
                event.changes.forEach { it.consume() }
                if (zoom?.isOn == true) { zoom.move(Offset(-by.x, -by.y) * WHEEL.toPx()); continue }
                val along = if (abs(by.x) > abs(by.y)) by.x * (if (vertical) 1 else way) else by.y * (if (vertical) way else 1)
                // A wheel moves in whole steps, each of them one page.
                if (by.x == 0f && abs(by.y) >= 1f && by.y % 1f == 0f && pulled.floatValue == 0f) { if (!done) flips.get()(if (along > 0) 1 else -1); done = true }
                else if (!done) {
                    runs[0]?.cancel()
                    val far = (pulled.floatValue + along * WHEEL.toPx() / length).coerceIn(-1f, 1f)
                    val there = leaf()?.let { beside(it, if (far > 0) 1 else -1) } != null
                    pulled.floatValue = if (there) far else far * 0.5f
                    fast = along
                    if (abs(pulled.floatValue) > TURNS_AT * 2 && there) { done = true; settle(if (pulled.floatValue > 0) 1 else -1) }
                }
                quiet?.cancel()
                quiet = scope.launch {
                    delay(QUIET_MS)
                    if (!done && pulled.floatValue != 0f) settle(if (abs(pulled.floatValue) > TURNS_AT) { if (pulled.floatValue > 0) 1 else -1 } else 0)
                    done = false
                }
            }
        }
    }) {
        val now = leaf() ?: return@Box
        val side = if (pulled.floatValue > 0f) 1 else if (pulled.floatValue < 0f) -1 else 0
        val shown = listOfNotNull(0 to now, if (side != 0) beside(now, side)?.let { side to it } else null)
        shown.forEach { (place, one) ->
            androidx.compose.runtime.key(one) {
                Box(Modifier.fillMaxSize().offset { ((place - pulled.floatValue) * length * way).roundToInt().let { if (vertical) IntOffset(0, it) else IntOffset(it, 0) } }.then(if (place == 0 && zoom != null) with(zoom) { Modifier.zoomed() } else Modifier)) {
                    view(one)
                }
            }
        }
    }
}

/** All pages in one long strip, which grows at its ends. */
@Composable
private fun Strip(reading: Reading, wide: Dp, high: Dp) {
    val strip = reading.strip
    val density = LocalDensity.current
    val calm = LocalCalm.current
    fun indexOf(pages: Leaf.Pages) = reading.strip.indexOfFirst { it is Leaf.Pages && it.chapter === pages.chapter && pages.first in it.first..it.last }.coerceAtLeast(0)
    val list = androidx.compose.runtime.key(reading.settings.layout, reading.settings.direction) { rememberLazyListState(reading.jump?.to?.let(::indexOf) ?: 0) }
    LaunchedEffect(list, reading.jump) { reading.jump?.let { jump -> if (!list.isScrollInProgress || list.firstVisibleItemIndex != indexOf(jump.to)) list.scrollToItem(indexOf(jump.to)) } }
    val length = with(density) { (if (reading.isVertical) high else wide).toPx() }
    LaunchedEffect(list, reading.push) { if (reading.push.second > 0) list.animateScrollBy(reading.push.first * length, spring(Spring.DampingRatioNoBouncy, 380f)) }
    LaunchedEffect(list, reading) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.map { Triple(it.index, it.offset, it.offset + it.size) } to (list.layoutInfo.viewportEndOffset - list.layoutInfo.viewportStartOffset) }.collectLatest { (spans, screen) ->
            val all = reading.strip
            val pages = spans.mapNotNull { (at, from, to) -> (all.getOrNull(at) as? Leaf.Pages)?.let { it to PageOnScreen.Span(from, to) } }
            pages.getOrNull(PageOnScreen.pick(pages.map { it.second }, screen))?.first?.let { reading.arrive(it.chapter, it.first, it.last) }
        }
    }
    LaunchedEffect(list, reading.scrolls, reading.settings.autoScrollSpeed) {
        if (!reading.scrolls) return@LaunchedEffect
        var before = withFrameNanos { it }
        // On the phone it counts pixels, of which one has about two and a half to a dp.
        val speed = with(density) { (reading.settings.autoScrollSpeed * 60 / 2.5f).dp.toPx() }
        while (true) {
            val now = withFrameNanos { it }
            if (list.scrollBy(speed * (now - before).coerceAtMost(50_000_000L) / 1e9f) == 0f && !list.canScrollForward) break
            before = now
        }
        reading.scrolls = false
    }
    val whole = reading.settings.layout == Layouts.CONTINUOUS_PAGED
    val wraps = reading.settings.wrapImages
    val side = (wide * (reading.settings.continuousSidePadding.coerceIn(0, 25) / 100f))
    val gap = if (reading.settings.padding) GAP else 0.dp
    val scope = rememberCoroutineScope()
    val quiet = remember { arrayOfNulls<Job>(1) }
    val zoom = reading.zoom
    val moves = Modifier.fillMaxSize().holdForPages(!reading.isVertical || zoom.isOn).pointerInput(list, reading, whole) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val by = event.changes.first().scrollDelta
                val sideways = !reading.isVertical
                if (zoom.isOn || sideways) {
                    event.changes.forEach { it.consume() }
                    val far = by * WHEEL.toPx()
                    // First the strip, then what its larger picture still hides at the ends.
                    val along = if (!sideways) far.y else if (abs(far.x) > abs(far.y)) far.x * (if (reading.isReversed) -1 else 1) else far.y
                    val went = list.dispatchRawDelta((if (reading.isVertical && reading.isReversed) -along else along) / zoom.scale) * zoom.scale
                    if (zoom.isOn) zoom.move(if (sideways) Offset(if (went == 0f) -far.x else 0f, -far.y) else Offset(-far.x, if (abs(went) < abs(far.y) / 2) -far.y else 0f))
                }
                if (whole) {
                    quiet[0]?.cancel()
                    quiet[0] = scope.launch { delay(QUIET_MS); list.rest(calm) }
                }
            }
        }
    }.then(with(zoom) { Modifier.zoomed() })
    val key = { leaf: Leaf -> leaf.name(reading) }
    if (reading.isVertical) LazyColumn(moves, list, reverseLayout = reading.isReversed, verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
        items(strip, key) { leaf ->
            if (leaf is Leaf.Pages && whole && wraps) LeafView(reading, leaf, wide - side * 2, high, wraps = true)
            else if (leaf is Leaf.Turn || whole) Box(Modifier.width(wide - side * 2).height(high)) { LeafView(reading, leaf, wide - side * 2, high) }
            else LeafView(reading, leaf, minOf(wide - side * 2, STRIP_WIDTH * if (leaf is Leaf.Pages && leaf.second != null) 2 else 1), Dp.Infinity)
        }
    } else LazyRow(moves, list, reverseLayout = reading.isReversed, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        items(strip, key) { leaf ->
            if (leaf is Leaf.Pages && whole && wraps) LeafView(reading, leaf, wide, high - side * 2, wraps = true)
            else if (leaf is Leaf.Turn || whole) Box(Modifier.width(wide).height(high - side * 2)) { LeafView(reading, leaf, wide, high - side * 2) }
            else LeafView(reading, leaf, Dp.Infinity, high - side * 2)
        }
    }
}

private fun Leaf.name(reading: Reading): String {
    fun MangaChapter?.at() = this?.let { one -> reading.chapters.indexOfFirst { it === one } }
    return when (this) { is Leaf.Pages -> "${chapter.at()} $first"; is Leaf.Turn -> "${from.at()} to ${to.at()}" }
}

/** The leaf that is in most of the window comes to fill it. */
private suspend fun LazyListState.rest(calm: Boolean) {
    val screen = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    val near = layoutInfo.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - screen / 2) } ?: return
    val by = near.offset + near.size / 2f - screen / 2f
    if (by != 0f) if (calm) scrollBy(by) else animateScrollBy(by, spring(0.9f, 300f))
}

/** One or two pages as large as the room allows, in the middle of it unless it [wraps] them; with an endless [wide] or [high] only the other one counts. */
@Composable
private fun LeafView(reading: Reading, leaf: Leaf, wide: Dp, high: Dp, wraps: Boolean = false) {
    if (leaf is Leaf.Turn) return Between(reading, leaf)
    leaf as Leaf.Pages
    val pages = listOfNotNull(leaf.first, leaf.second).let { if (reading.firstIsRight) it.reversed() else it }.mapNotNull { at -> reading.image(leaf.chapter, at)?.let { at to it } }
    val ratios = pages.map { (_, image) -> reading.pictures.of(image).size?.let { it.width.toFloat() / it.height } ?: USUAL_RATIO }
    // Both as high as each other, as they lie in the book.
    val all = ratios.sum().coerceAtLeast(0.01f)
    val tall = if (!high.isFinite) wide / all else if (!wide.isFinite) high else minOf(high, wide / all)
    Box(if (!wraps && high.isFinite && wide.isFinite) Modifier.fillMaxSize() else Modifier, Alignment.Center) {
        // The halves of a drawing touch each other.
        Row(Modifier.height(tall)) {
            pages.forEachIndexed { index, (at, image) -> PageMenu(reading, leaf.chapter, at) { OnePage(reading, image, tall * ratios[index], tall) } }
        }
    }
}

@Composable
private fun OnePage(reading: Reading, image: ani.dantotsu.parsers.MangaImage, wide: Dp, high: Dp) {
    val page = reading.pictures.of(image)
    DisposableEffect(image) {
        reading.pictures.appears(image)
        onDispose { reading.pictures.leaves(image) }
    }
    val quality = reading.settings.imageQuality
    val whole = page.picture
    val (w, h) = with(LocalDensity.current) { wide.roundToPx() to high.roundToPx() }
    val zoomed = reading.zoom.isOn
    // Made as large as it is shown beforehand, which a graphics card alone doesn't do as well.
    val fine by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, whole, w, h, quality, zoomed) {
        value = if (whole == null || quality == ImageQuality.FAST || zoomed || w >= whole.width || w < 1) null else withContext(Dispatchers.Default) { whole.scaled(w, h, quality == ImageQuality.LANCZOS) }
    }
    Box(Modifier.size(wide, high), Alignment.Center) {
        val shown = fine ?: whole
        when {
            shown != null -> Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = if (fine != null) FilterQuality.Low else FilterQuality.Medium)
            page.failed -> Failure(R.string.reader_page_failed) { reading.pictures.retry(image) }
            // Coming back to it, its small picture is there at once.
            else -> { page.small?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }; Working(48.dp) }
        }
    }
}

@Composable
internal fun Failure(words: Int, action: Int = R.string.reader_page_retry, color: Color = Color.Unspecified, again: () -> Unit) = Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
    Text(text(words), color = color, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Capsule(text(action), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Icons.Refresh, again)
}

/** What was read and what comes, between two chapters. */
@Composable
private fun Between(reading: Reading, turn: Leaf.Turn) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    // Seen from the chapter one is in.
    val back = turn.to != null && turn.to === reading.chapter
    val other = if (back) turn.from else turn.to
    Column(Modifier.widthIn(max = 460.dp).padding(32.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        if (back) { Named(R.string.transition_previous, turn.from); Named(R.string.transition_current, turn.to) }
        else { Named(R.string.transition_finished, turn.from); if (turn.to != null) Named(R.string.transition_next, turn.to) else Text(text(R.string.transition_no_next), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium) }
        if (other != null) when {
            reading.state(other) == Waiting.FAILED -> Capsule(text(R.string.retry), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, Icons.Refresh) { reading.retry(other) }
            reading.state(other) == Waiting.LOADING -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Working(48.dp)
                Text(text(if (back) R.string.transition_loading_previous else R.string.transition_loading_next), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            reading.isPaged -> Capsule(text(if (back) R.string.transition_read_previous else R.string.transition_read_next), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, if (back) Icons.Previous else Icons.Next) { reading.flips(if (back) -1 else 1) }
        }
    }
}

@Composable
private fun Named(what: Int, chapter: MangaChapter?) {
    if (chapter == null) return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text(what), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(chapter.displayName(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
