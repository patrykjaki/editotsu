package ani.dantotsu.linux

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Part(val label: String, val icon: String) {
    ROWS("Covers", "view-grid-symbolic"), LIST("Long list", "view-list-symbolic"), TYPING("Typing", OwnIcons.name("ic_round_edit_note_24")), MOVING("Movement", "media-playback-start-symbolic")
}

/** What the window and the page both know. */
class TestState {
    var part by mutableStateOf(Part.ROWS)
    var opened by mutableStateOf<Int?>(null)
    var dark by mutableStateOf(true)

    /** The colour chosen in GNOME's settings; its usual blue until that is known. */
    var accent by mutableStateOf(Color(0xFF3584E4))
    var size by mutableFloatStateOf(1f)
    var written by mutableStateOf("")
    val row = LazyListState()

    fun back() {
        opened = null
    }

    fun show(part: Part) {
        opened = null
        this.part = part
    }
}

/** Nothing behind the page is painted, so the window's own background shows. */
@Composable
fun TestPage(state: TestState) = MaterialTheme(
    if (state.dark) darkColorScheme(primary = state.accent, surface = Color(0xFF222226), onSurface = Color.White) else lightColorScheme(primary = state.accent),
) {
    Surface(Modifier.fillMaxSize().pinched(state), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
        val opened = state.opened
        if (opened == null) Parts(state)
        else SwipeBack(state::back, below = { Parts(state) }) {
            Surface(Modifier.fillMaxSize(), color = if (state.dark) Color(0xFF222226) else Color(0xFFFAFAFB)) { Opened(opened, state) }
        }
    }
}

@Composable
private fun Parts(state: TestState) = when (state.part) {
    Part.ROWS -> Column(Modifier.fillMaxSize().padding(top = 16.dp), Arrangement.spacedBy(12.dp)) {
        Hint("Two fingers sideways: a row stops at a cover. Pinch: covers get bigger. Click a cover to open it.")
        Covers(state, state.row, 0)
        Covers(state, rememberLazyListState(), 100)
    }
    Part.LIST -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        items(500) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { state.opened = it }.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Box(Modifier.size(38.dp, 54.dp).clip(RoundedCornerShape(6.dp)).background(paint(it)))
                Column {
                    Text("Title number $it", style = MaterialTheme.typography.titleMedium)
                    Text("Episode ${it % 24 + 1}  •  small text to judge how sharp it is", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    Part.TYPING -> Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
        Hint("Type ąęśżź, a letter with a dead key, and an emoji. Copy, paste, select with the mouse and with Shift and the arrows.")
        Entry(state.written, "Write here") { state.written = it }
        listOf(9, 11, 13, 16, 22).forEach { Text("$it: Zażółć gęślą jaźń, 0123456789", fontSize = it.sp) }
    }
    Part.MOVING -> Moving()
}

/** A text field like libadwaita's: 34 high, filled and without a frame, with a ring in the app's colour while it is written in. */
@Composable
private fun Entry(value: String, hint: String, change: (String) -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val focused by mouse.collectIsFocusedAsState()
    val hovered by mouse.collectIsHoveredAsState()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    BasicTextField(
        value, change, Modifier.fillMaxWidth().hoverable(mouse), singleLine = true, interactionSource = mouse, cursorBrush = SolidColor(colors.onSurface),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface, fontSize = 14.5.sp),
    ) { field ->
        Box(
            Modifier.height(34.dp).background(colors.onSurface.copy(alpha = if (hovered && !focused) 0.13f else 0.1f), shape)
                .border(2.dp, if (focused) colors.primary.copy(alpha = 0.5f) else Color.Transparent, shape).padding(horizontal = 9.dp), Alignment.CenterStart,
        ) {
            if (value.isEmpty()) Text(hint, color = colors.onSurface.copy(alpha = 0.55f), fontSize = 14.5.sp)
            field()
        }
    }
}

@Composable
private fun Hint(words: String) = Text(words, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

private fun paint(index: Int) = Brush.linearGradient(listOf(Color.hsv(index * 37f % 360, 0.55f, 0.9f), Color.hsv((index * 37f + 60) % 360, 0.7f, 0.5f)))

/** Anywhere on the page, not only over the covers. Has to be around [SwipeBack], or it takes the strokes meant for that. */
@Composable
private fun Modifier.pinched(state: TestState) =
    transformable(rememberTransformableState { by, _, _ -> state.size = (state.size * by).coerceIn(0.6f, 2f) }, canPan = { false })

@Composable
private fun Covers(state: TestState, row: LazyListState, from: Int) {
    LazyRow(
        Modifier.fillMaxWidth(), row, PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Start),
    ) {
        items(40) {
            Box(Modifier.size(140.dp * state.size, 200.dp * state.size).clip(RoundedCornerShape(14.dp)).background(paint(from + it)).clickable { state.opened = from + it }.padding(12.dp), Alignment.BottomStart) {
                Text("${from + it}", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun Opened(index: Int, state: TestState) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
    Box(Modifier.fillMaxWidth().height(220.dp).background(paint(index)).padding(24.dp), Alignment.BottomStart) { Text("Title number $index", color = Color.White, style = MaterialTheme.typography.headlineMedium) }
    Hint("Back: two fingers to the right, Escape, Alt+Left, the mouse's back button or the arrow above. Over the row the fingers move the row.")
    Covers(state, rememberLazyListState(3), 200)
}

/** Something that never stands still, to see and count every picture that comes too late. */
@Composable
private fun Moving() = Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { now = it } }
    Hint("Leave this open for ten seconds, then copy the report.")
    repeat(5) { line ->
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.graphicsLayer { translationX = ((now / 1_000_000f / (2 + line)) % 700).dp.toPx() }.size(60.dp).clip(RoundedCornerShape(12.dp)).background(paint(line * 5)))
        }
    }
}
