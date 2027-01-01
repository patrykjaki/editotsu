package ani.dantotsu.desktop

import ani.dantotsu.media.CoverSize
import ani.dantotsu.media.CoverShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.cardScoreText
import ani.dantotsu.media.CoverCountMode
import ani.dantotsu.media.CoverPill
import ani.dantotsu.media.Media
import ani.dantotsu.media.coverCountLabel
import ani.dantotsu.media.coverPill
import ani.dantotsu.media.coverUnseenCount
import ani.dantotsu.media.releasedCount
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/** The width of covers, as chosen in the settings. */
val COVER_WIDTH @Composable get() = when (LocalTaste.current.size) {
    CoverSize.SMALL -> 120.dp
    CoverSize.NORMAL -> 148.dp
    CoverSize.LARGE -> 190.dp
}
private val COVER_CORNER @Composable get() = when (LocalTaste.current.shape) {
    CoverShape.ROUND -> 24.dp
    CoverShape.SOFT -> if (LocalFluent.current) 6.dp else 20.dp
    CoverShape.SQUARE -> 4.dp
}
const val COVER_RATIO = 0.7f
val COVER_SHAPE @Composable get() = RoundedCornerShape(COVER_CORNER)

/** Opens a title; the text names the cover that was pressed. */
typealias Open = (Media, String) -> Unit

/** [place] tells this row's covers from the same ones elsewhere. */
@Composable
fun CoverRow(heading: String, media: List<Media>, place: String, open: Open, note: (Media) -> Note? = { null }) {
    if (media.isEmpty()) return
    Heading(heading)
    val width = COVER_WIDTH
    ArrowRow(width / COVER_RATIO) {
        itemsIndexed(media.distinctBy { it.id }, key = { _, it -> it.id }) { index, it ->
            CoverCard(it, place, open, Modifier.width(width).arrives(index), note(it))
        }
    }
}

/** A mouse wheel only goes up and down, so the row gets arrows, in the middle of its [pictures], while the mouse is over it. */
@Composable
fun ArrowRow(pictures: Dp, row: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val calm = LocalCalm.current
    val behind = rememberHazeState()
    val scope = rememberCoroutineScope()
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val chrome = LocalChrome.current
    Settles(row, hovered) { row.settle(it, calm) }
    val hold = rememberHold(row, hovered)
    val pinching = LocalApp.current?.pinching == true
    LaunchedEffect(pinching) { if (!pinching && hold.moved) { hold.moved = false; row.settle(0f, calm) } }
    val holds = hovered && row.canScrollBackward
    DisposableEffect(holds) {
        if (holds) chrome?.holdSwipe(true)
        onDispose { if (holds) chrome?.holdSwipe(false) }
    }
    Box(Modifier.hoverable(mouse)) {
        LazyRow(
            besidePanel.hazeSource(behind).tells(hold) { it.x },
            row,
            contentPadding = PaddingValues(start = pageStart, end = PAGE_END, top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
        fun page(direction: Int) = scope.launch { row.turn(direction, calm) }
        val middle = pictures / 2 - 16.dp
        Arrow(Icons.Back, text(R.string.previous), hovered && row.canScrollBackward, behind, Modifier.align(Alignment.TopStart).padding(start = pageStart + 8.dp, top = middle)) { page(-1) }
        Arrow(Icons.Back, text(R.string.next), hovered && row.canScrollForward, behind, Modifier.align(Alignment.TopEnd).padding(end = pageEnd, top = middle), turned = true) { page(1) }
    }
}

@Composable
fun Heading(text: String) =
    Text(text, Modifier.padding(start = pageStart, top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge)

@Composable
fun Arrow(icon: ImageVector, label: String, shown: Boolean, behind: HazeState, modifier: Modifier, turned: Boolean = false, onClick: () -> Unit) =
    AnimatedVisibility(shown, modifier, fadeIn(fading()) + scaleIn(wobbling(), 0.4f), fadeOut(fading()) + scaleOut(fading(), 0.6f)) {
        val mouse = remember { MutableInteractionSource() }
        Box(Modifier.lifts(mouse, gives = SWELLS).size(44.dp).glass(behind).clickable(mouse, indication = null, role = Role.Button, onClick = onClick), Alignment.Center) {
            Icon(icon, label, Modifier.size(18.dp).rotate(if (turned) 180f else 0f), tint = MaterialTheme.colorScheme.onSurface)
        }
    }

/** A few words above a title, or [below] it. An icon says what they are about where the words don't. */
data class Note(val icon: ImageVector?, val words: String, val below: Boolean = false)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun CoverCard(media: Media, place: String, open: Open, modifier: Modifier = Modifier, note: Note? = null) {
    val mouse = remember { MutableInteractionSource() }
    val focus by mouse.collectIsFocusedAsState()
    val focused = focus && goesByKeys
    val light by animateFloatAsState(if (focused) 0.16f else 0f, fading())
    val lean = rememberLean()
    val calm = LocalCalm.current
    val name = "$place ${media.id}"
    val journey = rememberJourney(name)
    val press = pressed(mouse)
    TitleMenu(media, { open(media, name) }) {
        HoverCard(media, mouse)
        Column(modifier.lifts(mouse, press).clickable(mouse, indication = null, role = Role.Button) { open(media, name) }) {
            val corner = COVER_CORNER
            // It leans towards the mouse, as on an Apple TV. Pressed, its corners get rounder.
            // The releasing dot sits outside the clipped picture, flush with the corner, and still leans and travels with it.
            Box(Modifier.leansTo(lean).graphicsLayer {
                if (!calm) {
                    rotationY = lean.at.value.x * 5f
                    rotationX = -lean.at.value.y * 4f
                    cameraDistance = 14f
                }
            }.travels(name, journey)) {
                Box(Modifier.graphicsLayer {
                    shadowElevation = 20.dp.toPx() * lean.amount.value
                    clip = true
                    shape = RoundedCornerShape(corner.toPx() * (1f + press().coerceAtLeast(0f)))
                }.then(if (focused) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, COVER_SHAPE) else Modifier)) {
                    Box(Modifier.clip(COVER_SHAPE)) {
                        Cover(media, name, Modifier.fillMaxWidth(), journey = null)
                        Count(media, Modifier.align(Alignment.TopStart))
                        Score(media, Modifier.align(Alignment.BottomEnd))
                    }
                    Box(Modifier.matchParentSize().drawBehind {
                        drawRect(Color.White, alpha = light)
                        // the shine lies where the mouse is
                        val at = Offset(size.width * (lean.at.value.x + 1) / 2, size.height * (lean.at.value.y + 1) / 2)
                        val shine = (0.22f * lean.amount.value + 0.2f * press()).coerceIn(0f, 1f)
                        drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = shine), Color.Transparent), at, size.width * 0.9f))
                    })
                }
                if (media.status == text(R.string.status_releasing)) Releasing(Modifier.align(Alignment.BottomStart))
            }
            val taste = LocalTaste.current
            // In words under the title, also where a page has nothing of its own to say there.
            val said = note ?: progress(media, taste.count ?: countMode())
            if (taste.titles || said != null) Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                said?.takeIf { !it.below }?.let {
                    IconText(it.icon, it.words, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
                if (taste.titles) Text(media.userPreferredName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal), minLines = if (said?.below == true) 1 else 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                said?.takeIf { it.below }?.let { Text(it.words, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Cover(media: Media, name: String, modifier: Modifier = Modifier, journey: SharedTransitionScope.SharedContentState? = rememberJourney(name)) = AsyncImage(
    // One size everywhere, so a cover that travels to another page is already there when it arrives.
    picture(media.cover, 460, 657),
    contentDescription = null, // the title is written next to it
    modifier = modifier.travels(name, journey).aspectRatio(COVER_RATIO).clip(COVER_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    contentScale = ContentScale.Crop,
)

/** Fades in the first time; what is still in memory is there at once. */
@Composable
fun picture(address: String?, width: Int, height: Int): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(address) { ImageRequest.Builder(context).data(address).size(width, height).crossfade(true).build() }
}

/** A tab in a corner of a cover, as on the phone. */
@Composable
private fun Corner(color: Color, on: Color, shape: RoundedCornerShape, modifier: Modifier, edges: PaddingValues, content: @Composable () -> Unit) =
    Row(modifier.height(22.dp).background(color, shape).padding(edges), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides on, LocalTextStyle provides MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold), content = content)
    }

@Composable
private fun Score(media: Media, modifier: Modifier) = CoverScore(media.userScore, media.meanScore, modifier)

@Composable
internal fun CoverScore(userScore: Int, meanScore: Int?, modifier: Modifier) {
    if (!LocalTaste.current.score) return
    val mine = userScore > 0
    val score = if (mine) userScore else meanScore ?: return
    if (score == 0) return
    val colors = MaterialTheme.colorScheme
    val content = if (mine) colors.onTertiary else colors.onPrimary
    Corner(if (mine) colors.tertiary else colors.primary, content, RoundedCornerShape(topStart = 20.dp), modifier, PaddingValues(start = 10.dp, end = if (LocalTaste.current.shape == CoverShape.ROUND) 12.dp else 6.dp)) {
        Text(cardScoreText(userScore, meanScore))
        Icon(if (mine) Icons.Person else Icons.Star, contentDescription = null, Modifier.size(12.dp), tint = content)
    }
}

/** How far one is, or how many are out of what isn't on one's list: "2 | 9 | 11", "7 ep". Turned off or changed by the phone's own setting. */
@Composable
fun Count(media: Media, modifier: Modifier) {
    val words = when (LocalTaste.current.count ?: countMode()) {
        CoverCountMode.COVER -> countWords(media)
        CoverCountMode.NEW -> coverUnseenCount(media.userProgress, media.userStatus, media.releasedCount())?.let(::coverCountLabel)
        else -> null
    } ?: return
    val colors = MaterialTheme.colorScheme
    Corner(colors.primary, colors.onPrimary, RoundedCornerShape(bottomEnd = 20.dp), modifier, PaddingValues(start = if (LocalTaste.current.shape == CoverShape.ROUND) 12.dp else 8.dp, end = 12.dp)) { Text(words, maxLines = 1) }
}

/** The same on the cover and under the title. */
internal fun countWords(media: Media): String? =
    when (val pill = coverPill(media.userProgress, media.userStatus, media.anime?.nextAiringEpisode, media.anime?.totalEpisodes ?: media.manga?.totalChapters, media.anime != null)) {
        is CoverPill.Progress -> pill.watched + pill.rest
        is CoverPill.Out -> text(if (media.anime != null) R.string.cover_out_episodes else R.string.cover_out_chapters, pill.count)
        null -> null
    }

/** As chosen in the settings; the covers read it again when that changes. */
fun countMode() = CoverCountMode.of(PrefManager.getVal(PrefName.CoverEpisodeCount))

@Composable
fun CoverGrid(state: LazyGridState = rememberLazyGridState(), content: LazyGridScope.() -> Unit) = LazyVerticalGrid(
    SteadyCells(COVER_WIDTH, pageEnd - PAGE_END),
    Modifier.fillMaxSize(),
    state,
    contentPadding = PaddingValues(start = pageStart, end = pageEnd, top = 8.dp, bottom = 24.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
fun MediaGrid(listing: Listing<Media>, place: String, open: Open) = Loaded(listing.load, listing::next) { media ->
    if (media.isEmpty()) return@Loaded Middle { Text(text(R.string.search_empty_title), style = MaterialTheme.typography.titleMedium) }
    val grid = rememberLazyGridState()
    CoverGrid(grid) { itemsIndexed(media, key = { _, it -> it.id }) { index, it -> CoverCard(it, place, open, Modifier.arrives(if (index < 20) index else 0)) } }
    AsksForMore(listing, grid)
}

/** Asks for the next page before the end is reached. */
@Composable
fun AsksForMore(listing: Listing<*>, grid: LazyGridState) = LaunchedEffect(listing) {
    snapshotFlow { grid.layoutInfo.run { totalItemsCount - (visibleItemsInfo.lastOrNull()?.index ?: 0) } }
        .collect { left -> if (left < 20) listing.next() }
}

/** The shape of a page while its rows are on their way. */
@Composable
fun WaitingRows() {
    val strength = if (LocalCalm.current) 0.7f else {
        rememberInfiniteTransition().animateFloat(0.4f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse)).value
    }
    // Each is as light as it gets by itself: on a layer of their own such thin colours would be rounded into stripes.
    val ink = MaterialTheme.colorScheme.onSurface
    val color = ink.copy(alpha = 0.08f * strength)
    Column {
        Box(Modifier.fillMaxWidth().height(BANNER_HEIGHT).drawBehind { washDown(ink, 0.08f * strength) })
        Box(Modifier.padding(start = pageStart, top = 28.dp, bottom = 12.dp).size(180.dp, 22.dp).background(color, RoundedCornerShape(8.dp)))
        // Past the edge like the real row; squeezed in, those that don't fit would lie on each other.
        Row(Modifier.padding(start = pageStart).wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(12) { Box(Modifier.width(COVER_WIDTH).aspectRatio(COVER_RATIO).background(color, COVER_SHAPE)) }
        }
    }
}

/** SEQUEL: "Sequel"; NOT_YET_RELEASED: "Not yet released"; TV, OVA and ONA stay. */
fun words(name: String): String =
    if (name.length <= 3) name else name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase).replace("Tv ", "TV ")

/** The green dot of the Android app: new episodes or chapters still come out. */
@Composable
internal fun Releasing(modifier: Modifier) = Box(modifier.size(16.dp).shadow(4.dp, CircleShape).background(Color(0xFF6BF170), CircleShape).border(2.dp, Color(0xFF208358), CircleShape))

@Composable
fun IconText(icon: ImageVector?, words: String, modifier: Modifier = Modifier, color: Color, style: TextStyle = LocalTextStyle.current) =
    Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        icon?.let { Icon(it, contentDescription = null, Modifier.size(16.dp), tint = color) }
        Text(words, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
