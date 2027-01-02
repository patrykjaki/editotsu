package ani.dantotsu.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import kotlin.math.roundToInt

private val PANEL_WIDTH = 280.dp
private val PANEL_GAP = 8.dp
/** Beside the page it reaches from top to bottom. */
private val PANEL_EDGE = RoundedCornerShape(0.dp)
private val PANEL_SHAPE @Composable get() = cardShape(18.dp)

/** Narrower than this, the panel lies over the page instead of beside it. */
private val ROOM_FOR_PANEL = 1100.dp

/** Where a page ends: at the window's edge or at the panel. */
val LocalPageEnd = compositionLocalOf { PAGE_END }
val pageEnd: Dp @Composable get() = LocalPageEnd.current

/** What the panel takes of the page. Nothing runs on behind it, as its words could not be read there. */
val besidePanel: Modifier @Composable get() = Modifier.padding(end = pageEnd - PAGE_END)

/** The kinds of pages that have a panel. Each one remembers whether it is open. */
enum class PanelOf(val label: Int, val symbol: String) {
    HOME(R.string.upcoming, "sidebar.right"), SEARCH(R.string.filter, "line.3.horizontal.decrease"), LIST(R.string.filter, "line.3.horizontal.decrease"),
    TITLE(R.string.details, "sidebar.right")
}

class SidePanel {
    private val open = mutableStateMapOf(*PanelOf.entries.map { it to PrefManager.getCustomVal(it.key, true) }.toTypedArray())

    /** Over the page it is only there when asked for. */
    var floats by mutableStateOf(false)
        private set
    private var asked by mutableStateOf<PanelOf?>(null)

    fun isOpen(of: PanelOf) = if (floats) asked == of else open.getValue(of)

    fun toggle(of: PanelOf) {
        if (floats) asked = of.takeIf { asked != of }
        else {
            open[of] = !open.getValue(of)
            PrefManager.setCustomVal(of.key, open.getValue(of))
        }
    }

    /** False when nothing lay over the page. */
    fun leave(): Boolean = (floats && asked != null).also { asked = null }

    fun fits(room: Boolean) {
        if (floats != room) return
        floats = !room
        asked = null
    }

    private val PanelOf.key get() = "desktop_panel_${name.lowercase()}"
}

/** Null where the page on screen has no panel. */
val AppState.panelHere: PanelOf?
    get() = when {
        opened.lastOrNull() is Opened.Title -> PanelOf.TITLE
        opened.isNotEmpty() -> null
        tab == Tab.SEARCH && searchIn.kind != null -> PanelOf.SEARCH
        account == null -> null
        tab.list != null -> PanelOf.LIST
        tab == Tab.HOME -> PanelOf.HOME
        else -> null
    }

fun AppState.togglePanel(): Boolean = panelHere?.let(panel::toggle) != null

/** A page with a panel at its right side, with [more] beside its name or [head] instead of both. The page makes room for it; in a narrow window the panel lies over the page. */
@Composable
fun WithPanel(state: AppState, of: PanelOf?, panel: @Composable () -> Unit, more: @Composable () -> Unit = {}, head: (@Composable () -> Unit)? = null, page: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Counted with the sidebar, which on Windows is not a part of the page.
    val fits = maxWidth + (DESKTOP_START / LocalZoom.current - pageStart).coerceAtLeast(0.dp) >= ROOM_FOR_PANEL / LocalZoom.current
    SideEffect { state.panel.fits(fits) }
    val shown by animateFloatAsState(if (of != null && state.panel.isOpen(of)) 1f else 0f, fading())
    CompositionLocalProvider(LocalPageEnd provides if (fits) PAGE_END + (PANEL_WIDTH + PANEL_GAP) / LocalZoom.current * shown else PAGE_END, content = page)
    if (of != null) Unzoomed { PanelOver(state, of, panel, more, head, fits, shown) }
}

@Composable
private fun BoxScope.PanelOver(state: AppState, of: PanelOf, panel: @Composable () -> Unit, more: @Composable () -> Unit, head: (@Composable () -> Unit)?, fits: Boolean, shown: Float) {
    val title = text(of.label)
    val colors = MaterialTheme.colorScheme
    if (shown > 0f) {
        if (!fits) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) { state.panel.leave() })
        // A part of the window, parted from the page by a line. What it is about still shines through: blurred on a Mac, as at the other side.
        val ground = if (LocalMac.current) Modifier.glass(LocalPictures.current, PANEL_EDGE, colors.surface.copy(alpha = 0.6f)) else Modifier.background(colors.surfaceContainerLow.copy(alpha = 0.88f))
        val back = if (fits) ground.edge(colors.onSurface.copy(alpha = 0.08f)).padding(top = LocalTopRoom.current + 8.dp)
        else Modifier.shadow(24.dp, PANEL_SHAPE).background(colors.surfaceContainerHigh, PANEL_SHAPE).border(1.dp, colors.onSurface.copy(alpha = 0.1f), PANEL_SHAPE)
        Column(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(((1f - shown) * (PANEL_WIDTH + 24.dp).toPx()).roundToInt(), 0) }
                .then(if (fits) Modifier else Modifier.padding(top = LocalTopRoom.current).padding(PANEL_GAP)).widthIn(max = if (fits) PANEL_WIDTH + PANEL_GAP else PANEL_WIDTH).fillMaxWidth().fillMaxHeight().then(back)
                // A press beside a chip isn't one on the page below.
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                // The end belongs to the button that closes it.
                Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 16.dp, end = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    if (head != null) return@Row head()
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    more()
                }
                panel()
            }
        }
    }
    // Where the system draws the frame, it is one of the window's own buttons.
    if (LocalFrame.current == null) Box(
        Modifier.align(Alignment.TopEnd).padding(top = LocalTopRoom.current).padding(12.dp).size(36.dp).then(if (shown > 0.5f) Modifier.clip(controlShape).background(colors.onSurface.copy(alpha = 0.08f)) else Modifier.glass(LocalPictures.current)).clickable(role = Role.Button) { state.panel.toggle(of) }, Alignment.Center,
    ) { Icon(if (of.symbol == PanelOf.HOME.symbol) Icons.SidePanel else Icons.Filter, title, Modifier.size(18.dp), tint = colors.onSurface) }
}

private fun Modifier.edge(color: Color) = drawBehind { drawRect(color, size = Size(1.dp.toPx(), size.height)) }
