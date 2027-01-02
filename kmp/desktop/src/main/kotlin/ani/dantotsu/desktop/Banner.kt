package ani.dantotsu.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import ani.dantotsu.shared.Drift
import coil3.compose.rememberAsyncImagePainter
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val BANNER_HEIGHT = 420.dp
private const val TURN_MS = 7_000L
private const val LOOKED_AT_MS = 220L
private const val DRIFT_STEP_MS = 33L

/** A wide picture that fades into the page and scrolls away slower than it. */
@Composable
fun Banner(address: String?, height: Dp, list: LazyListState, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
        val calm = LocalCalm.current
        val below = pictureBelow(address)
        if (below != null) Spacer(Modifier.matchParentSize().onGloballyPositioned {
            below.place(it, if (!calm && list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset * 0.4f else 0f)
        })
        // The picture itself fades, so the page's glow goes on under it.
        Box(Modifier.fillMaxSize().fadesDown(0f to 1f, 0.4f to 0.8f, 0.7f to 0.35f, 1f to 0f).shadedForButtons()) { Drifting(
            address,
            Modifier.fillMaxSize().graphicsLayer {
                if (!calm && list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.4f
            },
            below,
        ) }
        content()
    }

/** A picture that fills its place and slowly moves about in it, unless the settings or the system want less motion. */
@Composable
private fun Drifting(address: String?, modifier: Modifier, below: PictureBelow? = null) {
    val painter = rememberAsyncImagePainter(picture(address, 1900, 1900))
    val drift = remember { Drift(Drift.turnMs(PrefManager.getVal(PrefName.AnimationSpeed))) }
    var part by remember { mutableStateOf(drift.on(0)) }
    // Nobody looks at a window behind others; it would only use up the battery.
    val moves = LocalMovingBanners.current && !LocalCalm.current && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(moves) {
        var last = System.nanoTime()
        while (moves) {
            // So slow that half of the screen's pictures are enough.
            delay(DRIFT_STEP_MS)
            val now = System.nanoTime()
            part = drift.on(((now - last) / 1_000_000).coerceAtMost(100))
            last = now
        }
    }
    Spacer(modifier.clipToBounds().drawBehind {
        val own = painter.intrinsicSize
        if (own.isUnspecified || own.isEmpty()) return@drawBehind
        val scale = maxOf(size.width / own.width, size.height / own.height) / part.size
        val drawn = Size(own.width * scale, own.height * scale)
        val from = Offset((size.width - drawn.width) * part.x, (size.height - drawn.height) * part.y)
        below?.draw(from, drawn)
        translate(from.x, from.y) { with(painter) { draw(drawn) } }
    })
}

@Composable
fun Trending(titles: List<Media>, list: LazyListState, state: AppState) = Hero(titles, "trending", list, state) { media ->
    Text(media.genres.take(4).joinToString("  •  "), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * The first thing on a page: [titles] one after the other and round again. It turns itself, but waits while the mouse is on
 * it; a swipe, a drag, the arrows and the dots turn it too, and so does pointing at one of them elsewhere ([wanted]).
 */
@Composable
fun Hero(titles: List<Media>, place: String, list: LazyListState, state: AppState, wanted: Media? = null, height: Dp = BANNER_HEIGHT, goOn: Boolean = false, words: @Composable (Media) -> Unit) {
    // Far from both ends, so that it goes round either way.
    val pager = rememberPagerState(titles.size * 1000) { titles.size * 2000 }
    val current = pager.targetPage % titles.size
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    LaunchedEffect(current) { state.artwork = titles[current].banner }
    suspend fun turnTo(page: Int) = if (calm) pager.scrollToPage(page) else pager.animateScrollToPage(page, animationSpec = spring(0.86f, 170f))
    val density = LocalDensity.current.density
    Settles(pager, hovered) { pager.settle(it, density, calm) }
    val turns = !calm && remember { PrefManager.getVal<Boolean>(PrefName.TrendingScroller) }
    LaunchedEffect(wanted?.id) {
        val index = titles.indexOfFirst { it.id == wanted?.id }.takeIf { it >= 0 } ?: return@LaunchedEffect
        // Not for every one the mouse only passes on its way.
        delay(LOOKED_AT_MS)
        // Whichever way round is shorter.
        val on = (index - pager.targetPage % titles.size).mod(titles.size)
        if (on != 0) turnTo(pager.targetPage + if (on > titles.size / 2) on - titles.size else on)
    }
    LaunchedEffect(pager.settledPage, hovered, wanted == null) {
        if (turns && !hovered && wanted == null && titles.size > 1) {
            delay(TURN_MS)
            turnTo(pager.settledPage + 1)
        }
    }
    val drag = rememberDraggableState { pager.dispatchRawDelta(-it) }
    var from by remember { mutableIntStateOf(0) }
    Box(
        Modifier.hoverable(mouse).draggable(drag, Orientation.Horizontal, onDragStarted = { from = pager.currentPage }, onDragStopped = { speed ->
            val gone = pager.currentPage + pager.currentPageOffsetFraction - from
            turnTo(
                when {
                    abs(speed) > 400 -> from - speed.sign.toInt()
                    abs(gone) > 0.3f -> from + gone.sign.toInt()
                    else -> from
                },
            )
        }),
    ) {
        HorizontalPager(pager) { page ->
            val media = titles[page % titles.size]
            fun open() = state.open(media, "$place ${media.id}")
            Banner(media.banner ?: media.cover, height, list) {
                // Under the words and the button; what lies over the whole picture is the app's, so it shows no press of its own.
                Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = text(R.string.details), role = Role.Button) { open() })
                Column(
                    // The words move a little ahead of their picture.
                    Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd, bottom = 32.dp).graphicsLayer {
                        val away = pager.getOffsetDistanceInPages(page)
                        if (!calm) translationX = -away * size.width * 0.25f
                        alpha = (1f - abs(away) * 1.5f).coerceIn(0f, 1f)
                    },
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                ) {
                    Text(media.userPreferredName, Modifier.arrives(1), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.arrives(3)) { words(media) }
                    Row(Modifier.padding(top = 4.dp).arrives(5), Arrangement.spacedBy(10.dp)) {
                        if (goOn) GlassButton({ state.play(media, "$place ${media.id}") }, main = true) {
                            Icon(Icons.PlayArrow, contentDescription = null, Modifier.size(20.dp))
                            Text(text(R.string.continue_episode, (media.userProgress ?: 0) + 1, "", "").trim())
                        }
                        GlassButton({ open() }, main = !goOn) {
                            SystemIcon(Icons.Info, Modifier, LocalContentColor.current)
                            Text(text(R.string.details))
                        }
                    }
                }
            }
        }
        if (titles.size > 1) Row(Modifier.align(Alignment.BottomStart).padding(start = pageStart - 6.dp)) {
            titles.forEachIndexed { index, media ->
                // On Windows the chosen one is only a little larger.
                val fluent = LocalFluent.current
                val small = if (fluent) 4.dp else 8.dp
                val width by animateDpAsState(if (index == current) if (fluent) 6.dp else 22.dp else small, moving())
                val colors = MaterialTheme.colorScheme
                Box(
                    Modifier.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { scope.launch { turnTo(pager.targetPage - current + index) } }
                        .semantics { contentDescription = media.userPreferredName }
                        .padding(horizontal = 6.dp, vertical = 8.dp).size(if (fluent) 8.dp else width, 8.dp).wrapContentSize().size(width, if (fluent) width else 8.dp)
                        .background(if (index == current && !fluent) colors.primary else colors.onSurface.copy(alpha = if (index == current) 0.9f else if (fluent) 0.5f else 0.3f), CircleShape),
                )
            }
        }
        if (titles.size > 1) Row(Modifier.align(Alignment.BottomEnd).padding(end = pageEnd, bottom = 32.dp), Arrangement.spacedBy(8.dp)) {
            Arrow(Icons.Back, text(R.string.previous), hovered, Modifier) { scope.launch { turnTo(pager.targetPage - 1) } }
            Arrow(Icons.Back, text(R.string.next), hovered, Modifier, turned = true) { scope.launch { turnTo(pager.targetPage + 1) } }
        }
    }
}
