package ani.dantotsu.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import ani.dantotsu.R
import ani.dantotsu.sections.RowList
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * [rows] of one [height] under each other. One that is pulled follows the mouse and the others make room for it. [move] is asked each
 * time it comes over another place and says whether it may be there. [out] hears of one that was let go beside the list.
 */
@Composable
fun <T : Any> PulledRows(
    rows: List<T>, height: Dp, modifier: Modifier = Modifier, space: (Int) -> Dp = { 0.dp }, out: ((T) -> Boolean)? = null,
    move: (T, Int) -> Boolean, settled: () -> Unit, behind: @Composable () -> Unit = {}, row: @Composable (T, held: Boolean) -> Unit,
) {
    // The spaces can change while the order stays.
    val tops = buildList { var top = 0.dp; rows.indices.forEach { top += space(it); add(top); top += height } }
    val latest by rememberUpdatedState(rows)
    val places by rememberUpdatedState(tops)
    val mayMove by rememberUpdatedState(move)
    val done by rememberUpdatedState(settled)
    val leaves by rememberUpdatedState(out)
    var held by remember { mutableStateOf<T?>(null) }
    // What can't go where it is held.
    var refused by remember { mutableStateOf<T?>(null) }
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val whole by animateDpAsState((tops.lastOrNull() ?: 0.dp) + if (rows.isEmpty()) 0.dp else height, if (calm) snap() else spring(0.86f, 480f))
    Box(modifier.fillMaxWidth().height(whole)) {
        behind()
        rows.forEachIndexed { index, item ->
            key(item) {
                val own = held == item
                val top by animateFloatAsState(if (own) y else tops[index].value, if (own || calm) snap() else spring(0.86f, 480f))
                val lift by animateFloatAsState(if (own) 1f else 0f, moving())
                val shake = remember { Animatable(0f) }
                fun letGo() {
                    val gone = held ?: return
                    val beside = leaves != null && abs(x) > OUT
                    held = null
                    val stays = beside && leaves?.invoke(gone) == false || refused == gone
                    refused = null
                    if (stays && !calm) scope.launch { shake.animateTo(0f, spring(0.3f, 800f), 900f) }
                    done()
                }
                Box(
                    Modifier.zIndex(if (own) 2f else if (lift > 0.01f) 1f else 0f).fillMaxWidth().height(height)
                        .offset { IntOffset(((if (own && leaves != null) x else 0f).dp.toPx() + shake.value.dp.toPx()).roundToInt(), top.dp.roundToPx()) }
                        .graphicsLayer { scaleX = 1f + 0.015f * lift; scaleY = 1f + 0.015f * lift }
                        .pointerInput(item) {
                            detectDragGestures(
                                onDragStart = {
                                    x = 0f
                                    y = places[latest.indexOf(item)].value
                                    held = item
                                },
                                onDragEnd = ::letGo, onDragCancel = ::letGo,
                            ) { change, by ->
                                change.consume()
                                x += by.x / density
                                y = (y + by.y / density).coerceIn(-height.value / 2, places.last().value + height.value / 2)
                                val at = latest.indexOf(item)
                                val to = places.indices.minBy { abs(places[it].value - y) }
                                if (to != at) refused = if (mayMove(item, to)) null else item
                                else refused = null
                            }
                        },
                ) { row(item, own) }
            }
        }
    }
}

/** So far beside its list a row isn't meant to be in it any more. */
private const val OUT = 120f

/** What a page or the sidebar is made of. [load] reads it as it was saved, and every change is saved at once. */
class Pieces<T : Any>(
    val name: @Composable (T) -> String, val icon: (T) -> ImageVector? = { null },
    val load: () -> RowList<T>, val save: (RowList<T>) -> Unit,
    /** Some parts exist only on the phone. They keep their places and aren't listed. */
    val here: (T) -> Boolean = { true },
    val canHide: (T) -> Boolean = { true },
)

/** What lies behind the rows while they move over it. */
@Composable
private fun Cards(number: Int, height: Dp) {
    if (!separateRows) return Box(Modifier.fillMaxWidth().height(height).card(cardShape(14.dp)))
    Column(Modifier.fillMaxWidth().height(height).clipToBounds(), Arrangement.spacedBy(ROW_GAP)) {
        repeat(number) { at ->
            val outer = cardShape(14.dp).topStart
            val inner = CornerSize(ROW_CORNER)
            val above = if (at == 0) outer else inner
            val below = if (at == number - 1) outer else inner
            Box(Modifier.fillMaxWidth().height(if (at == number - 1) ROW else ROW - ROW_GAP).card(RoundedCornerShape(above, above, below, below)))
        }
    }
}

private val ROW = 52.dp
private val HIDDEN = 44.dp

/** The phone's list of rows to move and hide: the shown ones, and under a heading the hidden ones. Also with Option or Alt and the arrow keys. */
@Composable
fun <T : Any> Arranger(pieces: Pieces<T>, turn: Int = 0) {
    val all = remember(pieces, turn) { pieces.load() }
    var change by remember { mutableIntStateOf(0) }
    val shown = remember(all, change) { all.shown.filter(pieces.here) }
    val hidden = remember(all, change) { all.hidden.filter(pieces.here) }
    val rows = shown + hidden

    fun move(item: T, to: Int): Boolean {
        val now = all.shown.filter(pieces.here)
        if (item in now && to >= now.size) {
            if (!pieces.canHide(item)) return false
            all.set(item, false)
        } else if (to < now.size) {
            if (item !in now) all.set(item, true)
            all.move(all.shown.indexOf(item), all.shown.indexOf(now[to]))
        }
        change++
        return true
    }

    fun set(item: T, on: Boolean) {
        all.set(item, on)
        change++
        pieces.save(all)
    }
    PulledRows(rows, ROW, space = { if (it == shown.size && hidden.isNotEmpty()) HIDDEN else 0.dp }, move = ::move, settled = { pieces.save(all) }, behind = {
        val upper by animateDpAsState(ROW * shown.size, if (LocalCalm.current) snap() else spring(0.86f, 480f))
        Cards(shown.size, upper)
        if (hidden.isNotEmpty()) {
            Box(Modifier.offset(y = upper).fillMaxWidth().height(HIDDEN).padding(bottom = 8.dp), Alignment.BottomStart) { RowsHeading(text(R.string.home_rows_hidden)) }
            Box(Modifier.offset(y = upper + HIDDEN)) { Cards(hidden.size, ROW * hidden.size) }
        }
    }) { item, held ->
        val colors = MaterialTheme.colorScheme
        val mouse = remember { MutableInteractionSource() }
        val focused by mouse.collectIsFocusedAsState()
        val at = rows.indexOf(item)
        val on = at < shown.size
        val shape = cardShape(14.dp)
        fun step(by: Int): Boolean {
            if (!on || at + by !in shown.indices) return false
            return move(item, at + by).also { pieces.save(all) }
        }
        val up = text(R.string.row_move_up)
        val down = text(R.string.row_move_down)
        Row(
            Modifier.fillMaxSize().then(if (held) Modifier.shadow(10.dp, shape).background(colors.surfaceContainerHighest, shape) else Modifier)
                .then(if (focused) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                .onPreviewKeyEvent {
                    if (!it.isAltPressed || it.key != Key.DirectionUp && it.key != Key.DirectionDown) return@onPreviewKeyEvent false
                    if (it.type == KeyEventType.KeyDown) step(if (it.key == Key.DirectionUp) -1 else 1)
                    true
                }
                .semantics { if (on) customActions = listOf(CustomAccessibilityAction(up) { step(-1) }, CustomAccessibilityAction(down) { step(1) }) }
                .focusable(interactionSource = mouse).padding(horizontal = 16.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Grip, contentDescription = null, Modifier.size(20.dp), tint = colors.onSurfaceVariant.copy(alpha = if (on) 0.8f else 0.3f))
            pieces.icon(item)?.let { SystemIcon(it, Modifier, colors.primary.copy(alpha = if (on) 1f else 0.5f)) }
            Text(pieces.name(item), Modifier.weight(1f), color = if (on) colors.onSurface else colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            if (pieces.canHide(item)) Toggle(on) { set(item, it) } else Icon(Icons.Lock, contentDescription = null, Modifier.padding(end = 13.dp).size(16.dp), tint = colors.onSurfaceVariant)
        }
    }
}
