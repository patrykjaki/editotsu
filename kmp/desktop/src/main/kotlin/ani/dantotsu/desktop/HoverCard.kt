package ani.dantotsu.desktop

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.media.totalProgress
import ani.dantotsu.shared.plainText
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** For the small things on a cover that change something, like its menu. Null in a picture of a page. */
val LocalApp = staticCompositionLocalOf<AppState?> { null }

private val CARD @Composable get() = cardShape(16.dp)
private const val RESTS_MS = 650L
private const val LEAVES_MS = 140L
private const val ASKS_MS = 120L

/** Beside what it is about; on the other side where the window ends. */
private class Beside(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val right = anchorBounds.right + gap
        val x = if (right + popupContentSize.width + gap <= windowSize.width) right else anchorBounds.left - gap - popupContentSize.width
        val y = anchorBounds.top.coerceIn(gap, (windowSize.height - popupContentSize.height - gap).coerceAtLeast(gap))
        return IntOffset(x.coerceAtLeast(gap), y)
    }
}

/** Tells more about a cover once the mouse rests on it. It stays while the mouse goes over to it. */
@Composable
fun HoverCard(media: Media, mouse: InteractionSource) {
    val state = LocalApp.current?.takeIf { it.taste.hoverCards } ?: return
    LaunchedEffect(media.id) { state.saw(media) }
    val over by mouse.collectIsHoveredAsState()
    // Asked before the card is there, so that it doesn't grow under the mouse.
    LaunchedEffect(over) {
        if (!over) return@LaunchedEffect
        delay(ASKS_MS)
        state.tell(media)
    }
    val inside = remember { MutableInteractionSource() }
    val within by inside.collectIsHoveredAsState()
    var shown by remember { mutableStateOf(false) }
    // Two fingers are resizing the covers: it would lie in the way and jump about. It comes back when the mouse does.
    var away by remember { mutableStateOf(false) }
    if (state.pinching) SideEffect { away = true; shown = false }
    LaunchedEffect(over, within, away) {
        if (away) {
            if (!over && !state.pinching) away = false
            return@LaunchedEffect
        }
        delay(if (over || within) RESTS_MS else LEAVES_MS)
        shown = over || within
    }
    val leaves = LocalPage.current?.transition?.targetState == EnterExitState.PostExit
    if (!shown || leaves || state.preview != null) return
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    Popup(remember(gap) { Beside(gap) }) {
        val calm = LocalCalm.current
        val here = remember { Animatable(0f) }
        LaunchedEffect(Unit) { here.animateTo(1f, if (calm) fading() else moving()) }
        val colors = MaterialTheme.colorScheme
        CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
            Column(Modifier.graphicsLayer {
                alpha = here.value.coerceIn(0f, 1f)
                val scale = if (calm) 1f else 0.94f + 0.06f * here.value
                scaleX = scale
                scaleY = scale
            }.width(300.dp).clip(CARD).systemGlass(16.dp, Modifier.background(colors.surfaceContainerHigh)).border(1.dp, rim(colors.onSurface.copy(alpha = 0.12f)), CARD).hoverable(inside)) { Facts(media, state) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Facts(media: Media, state: AppState) {
    val colors = MaterialTheme.colorScheme
    val quiet = colors.onSurfaceVariant
    val told = state.told[media.id]
    AsyncImage(picture(media.banner ?: media.cover, 640, 300), null, Modifier.fillMaxWidth().height(116.dp).fadesDown(0f to 1f, 0.5f to 0.9f, 1f to 0f), contentScale = ContentScale.Crop)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
        Text(media.userPreferredName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            facts(media, told?.year).forEach { (icon, words) -> IconText(icon, words, color = quiet, style = MaterialTheme.typography.labelLarge) }
        }
        val genres = media.genres.ifEmpty { told?.genres.orEmpty() }
        if (genres.isNotEmpty()) Text(genres.take(3).joinToString("  •  "), color = colors.primary, style = MaterialTheme.typography.labelLarge)
        (media.description ?: told?.story)?.let(::plainText)?.takeIf { it.isNotBlank() && it != "null" }?.let {
            Text(it, color = quiet, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (state.account == null) return@Column
        val mine = state.mine[media.id] ?: Mine(media)
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
            val status = mine.status?.let { statusName(it, media) + if (mine.progress > 0) "  ${mine.progress} / ${media.totalProgress() ?: "?"}" else "" }
            Capsule(status ?: text(R.string.add_list), true, icon = if (mine.status == null) Icons.Add else Icons.Edit) { state.edit(media) }
            if (canAdvance(mine, media)) Capsule("+1", true, colors.primary.copy(alpha = 0.28f)) { state.advance(media) }
        }
    }
}

/** Only for what is being watched or read, and not past the end. */
fun canAdvance(mine: Mine, media: Media) = (mine.status == "CURRENT" || mine.status == "REPEATING") && mine.progress < (media.totalProgress() ?: Int.MAX_VALUE)
