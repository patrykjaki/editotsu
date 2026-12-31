package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.shared.MediaCard
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

val COVER_WIDTH = 148.dp
private const val COVER_RATIO = 0.7f

@Composable
fun CoverRow(heading: String, cards: List<MediaCard>, open: (MediaCard) -> Unit) {
    if (cards.isEmpty()) return
    Text(
        heading,
        Modifier.padding(start = PAGE_START, top = 24.dp, bottom = 12.dp),
        style = MaterialTheme.typography.titleLarge,
    )
    val row = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    Box(Modifier.hoverable(mouse)) {
        LazyRow(
            state = row,
            contentPadding = PaddingValues(start = PAGE_START, end = PAGE_END),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) { items(cards, key = { it.id }) { CoverCard(it, open, Modifier.width(COVER_WIDTH)) } }
        // A mouse wheel only goes up and down, so the row gets arrows while the mouse is over it.
        fun page(direction: Int) = scope.launch {
            row.animateScrollBy(direction * (row.layoutInfo.viewportSize.width - row.layoutInfo.beforeContentPadding) * 0.85f)
        }
        if (hovered && row.canScrollBackward) {
            Arrow(Icons.Back, "Earlier", Modifier.align(Alignment.TopStart).padding(start = PAGE_START + 8.dp)) { page(-1) }
        }
        if (hovered && row.canScrollForward) {
            Arrow(Icons.Forward, "More", Modifier.align(Alignment.TopEnd).padding(end = PAGE_END)) { page(1) }
        }
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) = FilledTonalIconButton(
    onClick,
    modifier.padding(top = COVER_WIDTH / COVER_RATIO / 2 - 20.dp).size(40.dp),
) { Icon(icon, label, Modifier.size(18.dp)) }

@Composable
fun CoverCard(card: MediaCard, open: (MediaCard) -> Unit, modifier: Modifier = Modifier) {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val focused by mouse.collectIsFocusedAsState()
    val lit = hovered || focused
    Column(modifier.clickable(mouse, indication = null, role = Role.Button) { open(card) }) {
        Box {
            Cover(card, Modifier.fillMaxWidth())
            if (lit) Box(Modifier.matchParentSize().background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)))
            card.meanScore?.let { Score(it, Modifier.align(Alignment.BottomEnd)) }
        }
        Text(
            card.name,
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Cover(card: MediaCard, modifier: Modifier = Modifier) = AsyncImage(
    card.coverImage.extraLarge ?: card.coverImage.large,
    contentDescription = null, // the title is written next to it
    modifier = modifier.aspectRatio(COVER_RATIO).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    contentScale = ContentScale.Crop,
)

/** AniList's mean score, in the primary colour like in the Android app. */
@Composable
private fun Score(mean: Int, modifier: Modifier) = Text(
    "${mean / 10}.${mean % 10}",
    modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
        .padding(horizontal = 10.dp, vertical = 4.dp),
    color = MaterialTheme.colorScheme.onPrimary,
    style = MaterialTheme.typography.labelMedium,
)

/** A wide picture that fades into the page below it. */
@Composable
fun Banner(card: MediaCard, height: Dp, content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().height(height)) {
    AsyncImage(card.bannerImage ?: card.coverImage.extraLarge, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    val page = MaterialTheme.colorScheme.surface
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to page.copy(alpha = 0.2f), 0.45f to page.copy(alpha = 0.45f), 1f to page)))
    content()
}

/** The first thing on a page: one picture, and what it is. */
@Composable
fun Hero(card: MediaCard, open: (MediaCard) -> Unit) = Banner(card, 420.dp) {
    Column(
        Modifier.fillMaxSize().padding(start = PAGE_START, end = PAGE_END, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
    ) {
        Text(card.name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(card.genres.take(4).joinToString("  •  "), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ open(card) }, Modifier.padding(top = 4.dp)) { Text("Details") }
    }
}
