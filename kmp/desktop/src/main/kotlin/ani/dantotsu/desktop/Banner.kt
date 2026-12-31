package ani.dantotsu.desktop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay

val BANNER_HEIGHT = 420.dp
private const val TURN_MS = 7_000L

/** A wide picture that fades into the page and scrolls away slower than it. */
@Composable
fun Banner(media: Media, height: Dp, list: LazyListState, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
        val calm = LocalCalm.current
        // The picture itself fades, so the page's glow goes on under it.
        Box(Modifier.fillMaxSize().hazeSource(LocalPictures.current).fadesDown(0f to 1f, 0.4f to 0.8f, 0.7f to 0.35f, 1f to 0f)) { AsyncImage(
            picture(media.banner ?: media.cover, 1900, 1900), null,
            Modifier.fillMaxSize().graphicsLayer {
                if (!calm && list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.4f
            },
            contentScale = ContentScale.Crop,
        ) }
        content()
    }

/** The first thing on a page: what is trending, one after the other. It waits while the mouse is on it. */
@Composable
fun Trending(titles: List<Media>, list: LazyListState, state: AppState) {
    var shown by rememberSaveable { mutableStateOf(0) }
    val current = shown.coerceAtMost(titles.lastIndex)
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    LaunchedEffect(current) { state.artwork = titles[current].banner }
    val turns = !LocalCalm.current && remember { PrefManager.getVal<Boolean>(PrefName.TrendingScroller) }
    LaunchedEffect(current, hovered) {
        if (turns && !hovered) {
            delay(TURN_MS)
            shown = (current + 1) % titles.size
        }
    }
    Box(Modifier.hoverable(mouse)) {
        Crossfade(current, animationSpec = tween(500)) { index ->
            val media = titles[index]
            Banner(media, BANNER_HEIGHT, list) {
                Column(
                    Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                ) {
                    Text(media.userPreferredName, Modifier.arrives(1), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(media.genres.take(4).joinToString("  •  "), Modifier.arrives(3), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    GlassButton({ state.open(media, "trending ${media.id}") }, Modifier.padding(top = 4.dp).arrives(5), main = true) { Text(text(R.string.details)) }
                }
            }
        }
        Row(Modifier.align(Alignment.BottomStart).padding(start = PAGE_START - 6.dp)) {
            titles.forEachIndexed { index, media ->
                val width by animateDpAsState(if (index == current) 22.dp else 8.dp, moving())
                val colors = MaterialTheme.colorScheme
                Box(
                    Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { shown = index }
                        .semantics { contentDescription = media.userPreferredName }
                        .padding(horizontal = 6.dp, vertical = 8.dp).size(width, 8.dp)
                        .background(if (index == current) colors.primary else colors.onSurface.copy(alpha = 0.3f), CircleShape),
                )
            }
        }
    }
}
