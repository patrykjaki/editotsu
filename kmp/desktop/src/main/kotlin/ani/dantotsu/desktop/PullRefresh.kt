package ani.dantotsu.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.player.Phase
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Decide once per stroke. Reaching the top partway through a scroll must never arm it. */
internal class Pull {
    private var allowed = false
    var distance by mutableFloatStateOf(0f)
        private set

    fun start(top: Boolean) {
        distance = 0f
        allowed = top
    }

    fun move(x: Float, y: Float): Boolean {
        if (!allowed || (x == 0f && y == 0f)) return false
        if (abs(x) >= abs(y) || (distance == 0f && y < 0f)) {
            allowed = false
            distance = 0f
            return false
        }
        distance = (distance + y).coerceIn(0f, 260f)
        return true
    }

    fun release(cancel: Boolean): Boolean {
        val refresh = !cancel && allowed && distance >= 148f
        start(false)
        return refresh
    }
}

private val LocalScrolls = staticCompositionLocalOf<MutableSet<ScrollableState>?> { null }

@Composable
internal fun RefreshScroll(scroll: ScrollableState) {
    val scrolls = LocalScrolls.current ?: return
    DisposableEffect(scrolls, scroll) {
        scrolls.add(scroll)
        onDispose { scrolls.remove(scroll) }
    }
}

internal fun AppState.refreshBusy() = when (val page = opened.lastOrNull()) {
    is Opened.Title -> details[page.media.id] == Load.Loading
    is Opened.Watch -> watching?.phase.let { it == Phase.Starting || (it as? Phase.Choosing)?.more == true }
    null -> when (tab) {
        Tab.HOME -> home == Load.Loading
        Tab.CALENDAR -> week == Load.Loading
        Tab.FEED -> feed?.load == Load.Loading
        Tab.ANIME, Tab.MANGA -> rows[tab.kind] == Load.Loading
        Tab.ANIME_LIST, Tab.MANGA_LIST -> lists[tab.list] == Load.Loading
        else -> false
    }
    else -> false
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
@Composable
internal fun RefreshArea(state: AppState, modifier: Modifier = Modifier, card: Boolean = false, content: @Composable () -> Unit) {
    val chrome = LocalChrome.current
    val pull = remember { Pull() }
    val scrolls = remember { mutableSetOf<ScrollableState>() }
    val window = (LocalWindowDensity.current ?: LocalDensity.current).density
    val page = LocalPage.current?.transition
    val start = if (card) 0.dp else pageStart
    val inset = with(LocalDensity.current) { start.toPx() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    fun ready() = openSheets == 0 && !state.onVideo && state.swiped == 0f && !state.pinching &&
        page?.currentState == page?.targetState && !state.refreshBusy()
    fun begin() = pull.start(ready() && scrolls.none { it.canScrollBackward })
    fun end(cancel: Boolean) {
        if (pull.release(cancel) && ready()) state.refresh()
    }

    // AppKit gives actual finger lift, cancellation and momentum separately.
    val native by rememberUpdatedState<(Int, Float, Float, Float, Float) -> Unit> { phase: Int, x: Float, y: Float, dx: Float, dy: Float ->
        if (phase == 0) {
            if (bounds.contains(Offset(x * window, y * window)) && x * window >= bounds.left + inset) begin()
            else pull.start(false)
        }
        if (phase < 2) { pull.move(dx, dy) } else end(phase == 3)
    }
    if (chrome != null) DisposableEffect(chrome) {
        val listener = { phase: Int, x: Float, y: Float, dx: Float, dy: Float -> native(phase, x, y, dx, dy) }
        chrome.pulls.add(listener)
        onDispose { chrome.pulls.remove(listener) }
    }

    // Windows precision scrolling arrives as a burst of wheel events. GTK supplies pan offsets and an explicit end.
    // A mouse's wheel is told by its whole notches. It only scrolls: turned a little too far at the top, it would ask anew each time.
    var last by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(last) {
        if (last >= 0) {
            delay(160)
            end(false)
            last = -1L
        }
    }
    val gtk = LocalHeaderAbove.current
    val input = if (chrome != null) Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }
    else Modifier.pointerInput(state, inset, page) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                when (event.type) {
                    PointerEventType.PanStart -> {
                        if (change.position.x < inset) pull.start(false) else begin()
                        continue
                    }
                    PointerEventType.PanMove -> {
                        val delta = change.panOffset / density
                        if (pull.move(delta.x, -delta.y)) change.consume()
                        continue
                    }
                    PointerEventType.PanEnd -> {
                        end(false)
                        continue
                    }
                    PointerEventType.Scroll -> if (gtk || change.scrollDelta.y % 1f == 0f && change.scrollDelta.x == 0f) continue
                    else -> continue
                }
                if (last < 0) {
                    if (change.position.x < inset) pull.start(false) else begin()
                }
                last = change.uptimeMillis
                val delta = change.scrollDelta
                if (pull.move(delta.x * 32f, -delta.y * 32f)) event.changes.forEach { it.consume() }
            }
        }
    }
    Box(modifier.then(input)) {
        CompositionLocalProvider(LocalScrolls provides scrolls, content = content)
        val initial = remember { state.refreshNumber }
        var hold by remember { mutableStateOf(false) }
        LaunchedEffect(state.refreshNumber) {
            if (initial != state.refreshNumber) {
                hold = true
                delay(450)
                hold = false
            }
        }
        val busy = hold || (initial != state.refreshNumber && state.refreshBusy())
        val toolbar = if (chrome != null && !card && state.opened.isEmpty() && (state.tab == Tab.CALENDAR || state.tab == Tab.FEED)) PAGE_TOP else 0.dp
        val drop by animateFloatAsState(
            if (busy) 52f else (pull.distance / 2f).coerceAtMost(92f),
            if (pull.distance > 0f || LocalCalm.current) snap() else spring(0.82f),
        )
        if (drop > 1f) {
            val colors = MaterialTheme.colorScheme
            Box(Modifier.align(Alignment.TopCenter).padding(start = start).offset(y = toolbar + (drop - 44f).dp)
                .size(44.dp).shadow(4.dp, CircleShape).background(colors.primaryContainer, CircleShape), Alignment.Center) {
                LoadingIndicator(Modifier.size(28.dp), color = colors.onPrimaryContainer)
            }
        }
    }
}
