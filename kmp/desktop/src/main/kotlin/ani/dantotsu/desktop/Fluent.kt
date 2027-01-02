package ani.dantotsu.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon as DrawnIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.awtRole
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import ani.dantotsu.R
import ani.dantotsu.settings.AppMode
import coil3.compose.AsyncImage
import javax.accessibility.AccessibleRole
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import org.jetbrains.skia.FontMgr

/** Whether the window and its controls look like those of Windows 11. */
val LocalFluent = staticCompositionLocalOf { false }

/** Windows rounds what lies on a page a little, and what lies over it a little more. */
private val CONTROL = RoundedCornerShape(4.dp)
private val OVERLAY = RoundedCornerShape(8.dp)

/** The ends of a button, a chip or a field. */
val controlShape: RoundedCornerShape @Composable get() = if (LocalFluent.current) CONTROL else CAPSULE

/** The corners of a card or of a sheet: [usual] where there is no rule for them. */
@Composable
fun cardShape(usual: Dp) = if (LocalFluent.current) OVERLAY else RoundedCornerShape(usual)

/** The sidebar at its full width, as icons, and the width of the window that parts the two. */
private val WIDE = 240.dp
val FLUENT_ICONS = 48.dp
val FLUENT_WIDE_FROM = 1008.dp
val FLUENT_PAGE_START = 32.dp

/** Windows' own letters. Windows 10 has an older kind of them, which is the usual one there. */
@OptIn(ExperimentalTextApi::class)
private val segoe = "Segoe UI Variable Text".let { name ->
    if (FontMgr.default.matchFamily(name).count() == 0) FontFamily.Default
    else FontFamily(SystemFont(name, FontWeight.Normal), SystemFont(name, FontWeight.SemiBold))
}

/** Windows' sizes: 14 for text, 12 for the small print, 20 and 28 for headings, and never bolder than semibold. */
val fluentTypography = quiet(segoe)

/** The same for the font of another system. */
internal fun quiet(font: FontFamily) = typography(font).run {
    fun TextStyle.sized(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = copy(fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp, fontWeight = weight)
    copy(
        headlineLarge = headlineLarge.sized(40, 52, FontWeight.SemiBold),
        headlineMedium = headlineMedium.sized(28, 36, FontWeight.SemiBold),
        headlineSmall = headlineSmall.sized(20, 28, FontWeight.SemiBold),
        titleLarge = titleLarge.sized(20, 28, FontWeight.SemiBold),
        titleMedium = titleMedium.sized(14, 20, FontWeight.SemiBold),
        titleSmall = titleSmall.sized(14, 20),
        bodyLarge = bodyLarge.sized(14, 20),
        bodyMedium = bodyMedium.sized(14, 20),
        bodySmall = bodySmall.sized(12, 16),
        labelLarge = labelLarge.sized(14, 20),
        labelMedium = labelMedium.sized(12, 16),
        labelSmall = labelSmall.sized(12, 16),
    )
}

/** What Windows' own drawings are called in its font of icons. */
private val glyphs by lazy {
    mapOf(
        Icons.Home to 0xE80F, Icons.Anime to 0xE8B2, Icons.Manga to 0xE736, Icons.Calendar to 0xE787, Icons.AnimeList to 0xE8FD, Icons.MangaList to 0xE8F1,
        Icons.Feed to 0xE8F2, Icons.Alerts to 0xEA8F, Icons.Person to 0xE77B, Icons.Settings to 0xE713, Icons.Search to 0xE721, Icons.Back to 0xE72B,
        Icons.Palette to 0xE790, Icons.Extension to 0xEA86, Icons.Info to 0xE946, Icons.Menu to 0xE700,
        Icons.Star to 0xE735, Icons.Browser to 0xE774, Icons.Time to 0xE823, Icons.Edit to 0xE70F, Icons.Add to 0xE710, Icons.Delete to 0xE74D, Icons.Check to 0xE73E,
        Icons.Down to 0xE70D, Icons.Close to 0xE711, Icons.Filter to 0xE71C, Icons.Refresh to 0xE72C, Icons.Play to 0xE768, Icons.PlayArrow to 0xE768, Icons.Pause to 0xE769,
        Icons.Previous to 0xE892, Icons.Next to 0xE893, Icons.Sort to 0xE8CB, Icons.Forward to 0xEB9D, Icons.Subtitles to 0xE7F0, Icons.Loud to 0xE767, Icons.Silent to 0xE74F, Icons.Full to 0xE740, Icons.Small to 0xE73F,
        Icons.Again to 0xE8EE, Icons.Heart to 0xEB52, Icons.HeartOutline to 0xEB51, Icons.Incognito to 0xED1A, Icons.Offline to 0xF384, Icons.Logout to 0xF3B1,
        Icons.Sound to 0xE8D6, Icons.Shuffle to 0xE8B1, Icons.Download to 0xE896,
    )
}

/** For what Windows draws by itself: an empty page for an icon that isn't among them yet. */
internal fun glyph(icon: ImageVector) = glyphs[icon] ?: 0xE7C3

/** What Windows has for Apple's names of icons, which is how the menus are told about theirs. */
internal val symbols = mapOf(
    "arrow.up" to 0xE74A, "arrow.down" to 0xE74B, "minus.circle" to 0xE738, "slider.horizontal.3" to 0xE70F, "plus.circle" to 0xE710, "square.and.pencil" to 0xE70F,
    "arrow.up.forward.square" to 0xE8A7, "play.rectangle" to 0xE768, "safari" to 0xE774, "link" to 0xE71B, "heart" to 0xEB51, "heart.slash" to 0xEA92, "person.crop.circle" to 0xE77B, "sparkles" to 0xE7B3,
    "arrow.down.circle" to 0xE896, "square.and.arrow.down" to 0xE74E, "trash" to 0xE74D, "checkmark.circle" to 0xE73E, "bell.slash" to 0xE7ED, "music.note" to 0xE8D6,
    "book" to 0xE736, "backward.end" to 0xE892, "forward.end" to 0xE893, "character.book.closed" to 0xE82D, "translate" to 0xE8C1, "speaker.wave.2" to 0xE767,
    "scissors" to 0xE8C6, "doc.on.doc" to 0xE8C8, "doc.on.clipboard" to 0xE77F, "selection.pin.in.out" to 0xE8B3,
)

/** Windows 11 has the first, Windows 10 the second, with the same drawings at the same places. */
@OptIn(ExperimentalTextApi::class)
private val drawings = listOf("Segoe Fluent Icons", "Segoe MDL2 Assets").firstOrNull { FontMgr.default.matchFamily(it).count() > 0 }?.let { FontFamily(SystemFont(it)) }

/** An icon as the system draws it. Where it has none, the app's own. */
@Composable
fun Icon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val glyph = glyphs[icon].takeIf { LocalFluent.current && drawings != null }
    if (glyph == null) DrawnIcon(icon, contentDescription, modifier, tint) else Glyph(glyph, contentDescription, modifier, tint)
}

@Composable
private fun Glyph(glyph: Int, contentDescription: String?, modifier: Modifier, tint: Color) {
    val letters = rememberTextMeasurer(1)
    Spacer(modifier.size(24.dp).clearAndSetSemantics { if (contentDescription != null) { this.contentDescription = contentDescription; role = Role.Image } }.drawBehind {
        // Icons don't grow with the system's text size.
        val px = size.minDimension * GLYPH
        if (px < 1f) return@drawBehind
        val high = px.toSp()
        val drawn = letters.measure(Char(glyph).toString(), TextStyle(tint, high, fontFamily = drawings, lineHeight = high), softWrap = false)
        drawText(drawn, topLeft = Offset((size.width - drawn.size.width) / 2, (size.height - drawn.size.height) / 2))
    })
}

/** Windows' drawings go up to their edges, the app's own have some air around them. */
private const val GLYPH = 16f / 18f

/** For the frame around the page, where Windows wants its icons smaller. */
@Composable
fun SystemIcon(icon: ImageVector, modifier: Modifier, colour: Color, size: Int = 16) = Icon(icon, null, modifier.size(if (LocalFluent.current) (size + 2).dp else 20.dp), colour)

/**
 * Windows is nearly grey, with one colour on it. So the surfaces keep only a third of what the theme tints them with, about as much as
 * Windows takes from the picture on the desktop. Black stays black.
 */
fun ColorScheme.calmer(): ColorScheme {
    if (surface == Color.Black) return this
    val dark = surface.luminance() < 0.5f
    fun Color.to(grey: Long) = lerp(this, Color(grey), 0.66f)
    return copy(
        surface = surface.to(if (dark) 0xFF1E1E1E else 0xFFFBFBFB), background = background.to(if (dark) 0xFF1E1E1E else 0xFFFBFBFB),
        surfaceContainerLowest = surfaceContainerLowest.to(if (dark) 0xFF191919 else 0xFFFFFFFF), surfaceContainerLow = surfaceContainerLow.to(if (dark) 0xFF252525 else 0xFFF7F7F7),
        surfaceContainer = surfaceContainer.to(if (dark) 0xFF2A2A2A else 0xFFF1F1F1), surfaceContainerHigh = surfaceContainerHigh.to(if (dark) 0xFF303030 else 0xFFEBEBEB),
        surfaceContainerHighest = surfaceContainerHighest.to(if (dark) 0xFF393939 else 0xFFE5E5E5),
    )
}

/** The quiet layer that title bar and sidebar are on. The page lies over it and is a little lighter. */
val ColorScheme.base get() = if (surface.luminance() < 0.5f) surface else surfaceContainer

/** The colours on the page's layer. A black theme stays black, a contrast theme keeps to its few colours, and on a light page it is the cards that are the brightest. */
fun ColorScheme.raised() = when {
    surface == Color.Black || systemContrast != null -> this
    surface.luminance() >= 0.5f -> surfaceContainer.copy(alpha = 0.5f).compositeOver(surface).let { copy(surface = it, background = it) }
    else -> onSurface.copy(alpha = 0.035f).compositeOver(surface).let { copy(surface = it, background = it) }
}

/** How much of the window the sidebar takes. */
@Composable
fun fluentSidebarWidth(window: Dp, watching: Boolean, folded: Boolean): Dp =
    animateDpAsState(if (watching) 0.dp else if (window >= FLUENT_WIDE_FROM && !folded) WIDE else FLUENT_ICONS, fading()).value

val LocalTitleBar = staticCompositionLocalOf { TitleBar() }

/** True while the window fills the screen and its middle button makes it smaller again. */
val LocalFills = staticCompositionLocalOf { false }

private val BUTTON_WIDTH = 46.dp

/** The height that Windows gives a title bar. */
val TITLE_BAR = 32.dp

/** What the page leaves free on top for the window's buttons. */
val LocalTopRoom = staticCompositionLocalOf { 0.dp }

/** A banner can be as bright as the window's buttons on it are, so that corner of it gets some of the page's colour. */
@Composable
fun Modifier.shadedForButtons(): Modifier {
    if (LocalTopRoom.current == 0.dp) return this
    val shade = MaterialTheme.colorScheme.surface
    return drawWithContent {
        drawContent()
        val corner = Offset(size.width, 0f)
        val far = 260.dp.toPx()
        // Hardly less at the button that is farthest from the corner, and only then softly away. Flat like the row of them, to leave the picture alone.
        scale(1f, 0.5f, corner) {
            drawCircle(Brush.radialGradient(0f to shade.copy(alpha = 0.8f), 0.5f to shade.copy(alpha = 0.68f), 1f to shade.copy(alpha = 0f), center = corner, radius = far), far, corner)
        }
    }
}

/** Lies over sidebar and page, and is only seen by its buttons. Empty places move the window. */
@Composable
fun FluentTitleBar(video: Boolean) {
    val bar = LocalTitleBar.current
    val colors = MaterialTheme.colorScheme
    if (bar.framed) {
        val dark = video || colors.surface.luminance() < 0.5f
        LaunchedEffect(bar.frame, dark) { bar.frame?.dark(dark) }
        val calm = LocalCalm.current
        LaunchedEffect(bar.frame, calm) { bar.frame?.calm(calm) }
        if (video) Box(Modifier.fillMaxWidth().height(TITLE_BAR).background(Color.Black))
        return
    }
    val front = if (video) Color.White else colors.onSurface
    val quiet = if (LocalWindowInfo.current.isWindowFocused) 1f else 0.55f
    Box(Modifier.fillMaxWidth().height(TITLE_BAR).background(if (video) Color.Black else Color.Transparent).onGloballyPositioned { bar.strip = it.boundsInWindow() }) {
        if (!bar.ours) return@Box
        Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
            listOf(Spot.MINIMIZE, Spot.MAXIMIZE, Spot.CLOSE).forEach { WindowButton(bar, it, front, quiet) }
        }
    }
}

@Composable
private fun Modifier.takesMouse(bar: TitleBar, name: String): Modifier {
    DisposableEffect(bar, name) { onDispose { bar.parts.remove(name) } }
    return onGloballyPositioned { bar.parts[name] = it.boundsInWindow() }
}

/** Only drawn here. Windows tells where the mouse is and does what the button says. */
@Composable
private fun WindowButton(bar: TitleBar, button: Spot, front: Color, quiet: Float) {
    val over = bar.over == button
    val held = bar.held == button
    val closes = button == Spot.CLOSE
    val back = if (closes) Color(0xFFC42B1C).copy(alpha = if (held) 0.9f else if (over) 1f else 0f) else front.copy(alpha = if (held) 0.05f else if (over) 0.09f else 0f)
    val colour = if (closes && (over || held)) Color.White else front.copy(alpha = if (over) 1f else quiet)
    val fills = LocalFills.current
    Box(Modifier.width(BUTTON_WIDTH).fillMaxHeight().onGloballyPositioned { bar.buttons[button] = it.boundsInWindow() }.background(back), Alignment.Center) {
        Canvas(Modifier.size(10.dp)) {
            val line = Stroke(1.dp.toPx().roundToInt().coerceAtLeast(1).toFloat())
            val round = CornerRadius(1.5.dp.toPx())
            when {
                closes -> { drawLine(colour, Offset.Zero, Offset(size.width, size.height), line.width); drawLine(colour, Offset(size.width, 0f), Offset(0f, size.height), line.width) }
                button == Spot.MINIMIZE -> drawLine(colour, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), line.width)
                !fills -> drawRoundRect(colour, cornerRadius = round, style = line)
                else -> {
                    val step = 2.dp.toPx()
                    drawRoundRect(colour, Offset(0f, step), Size(size.width - step, size.height - step), round, line)
                    drawPath(Path().apply { moveTo(step, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height - step) }, colour, style = line)
                }
            }
        }
    }
}

/** What belongs together on a page: on Windows lighter than the page, with a thin edge. */
@Composable
fun Modifier.card(shape: RoundedCornerShape): Modifier {
    val colors = MaterialTheme.colorScheme
    if (!LocalFluent.current) return clip(shape).background(colors.onSurface.copy(alpha = 0.05f))
    val light = colors.surface.luminance() >= 0.5f
    systemContrast?.let { return clip(shape).background(it.page).border(1.dp, it.words, shape) }
    return clip(shape).background(if (light) Color.White.copy(alpha = 0.7f) else colors.onSurface.copy(alpha = 0.05f))
        .border(1.dp, colors.onSurface.copy(alpha = if (light) 0.07f else 0.06f), shape)
}

/** The short line in the accent colour at the left of what is chosen. */
@Composable
fun Modifier.chosenLine(chosen: Boolean): Modifier {
    val colour = MaterialTheme.colorScheme.primary
    val high by animateDpAsState(if (chosen) 16.dp else 0.dp, fading())
    return drawBehind { drawRoundRect(colour, Offset(0f, (size.height - high.toPx()) / 2), Size(3.dp.toPx(), high.toPx()), CornerRadius(1.5.dp.toPx())) }
}

/** The page beside the sidebar, up to the window's edges, with a thin line between the two. */
@Composable
fun Modifier.fluentPage(alone: Boolean): Modifier {
    if (alone) return this
    // In a contrast theme WinUI's sidebar has such a line itself.
    val edge = if (systemContrast != null && LocalTitleBar.current.framed) Color.Transparent else rim(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    return background(MaterialTheme.colorScheme.surface).drawWithContent {
        drawContent()
        drawRect(edge, size = Size(1.dp.toPx(), size.height))
    }
}

/** As in other Windows apps: the pages, and the account and the settings at the bottom. */
@Composable
fun FluentSidebar(state: AppState, width: Dp) {
    val bar = LocalTitleBar.current
    if (bar.framed) return RoomForSidebar(state, bar.frame, width)
    val wide = width > WIDE - 40.dp
    // Windows lets the desktop shine through here. This is a breath of the theme's colour in its place; black stays black.
    val look = MaterialTheme.colorScheme
    val (upper, lower) = if (look.surface == Color.Black || systemContrast != null) Color.Transparent to Color.Transparent else look.primary.copy(alpha = 0.10f) to look.tertiary.copy(alpha = 0.05f)
    Column(Modifier.width(width).fillMaxHeight().background(Brush.verticalGradient(listOf(upper, lower))).padding(horizontal = 4.dp, vertical = 4.dp).selectableGroup(), Arrangement.spacedBy(2.dp)) {
        val colors = MaterialTheme.colorScheme
        val goesBack = state.opened.isNotEmpty()
        val back = @Composable { HeadButton(bar, "back", Icons.Back, text(R.string.back), goesBack) { state.back() } }
        // Where the names have no room anyway, there is nothing to fold.
        val fold = @Composable { HeadButton(bar, "menu", Icons.Menu, text(R.string.menu), true, state::foldSidebar) }
        if (wide) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                back()
                Image(remember { appIcon(64) }, null, Modifier.size(16.dp))
                Text("Editotsu", Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                fold()
            }
            FluentSearch(state, Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp))
        } else {
            back()
            if (LocalWindowInfo.current.containerSize.width >= with(LocalDensity.current) { FLUENT_WIDE_FROM.toPx() }) fold()
            NavRow(text(R.string.search), state.tab == Tab.SEARCH, false, { NavIcon(Icons.Search, state.tab == Tab.SEARCH) }) { state.select(Tab.SEARCH) }
        }
        TabRows(state, 36.dp, 2.dp) { tab ->
            val unread = state.shownUnread.takeIf { tab == Tab.ALERTS && it > 0 }
            val here = state.tab == tab && !state.onOwnProfile && !state.inSettings
            NavRow(text(tab.label), here, wide, { NavIcon(tab.icon, here) }, unread) { state.select(tab) }
        }
        Spacer(Modifier.weight(1f))
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = rim(colors.onSurface.copy(alpha = 0.08f)))
        val account = state.account
        Box {
            NavRow(account?.name ?: text(R.string.account_login), state.onOwnProfile, wide, {
                if (account?.picture == null && !state.incognito) NavIcon(Icons.Person, state.onOwnProfile) else AccountAvatar(account?.picture, state.incognito, 20.dp)
            }) { if (account == null) state.signIn() else state.accountTrayOpen = true }
            if (state.accountTrayOpen && account != null) Popup(remember(wide) { BesideAccount(wide) }, { state.accountTrayOpen = false }, PopupProperties(focusable = true)) {
                AccountTray(
                    state.incognito, state.rescueMode, state.offlineMode, { state.toggleMode(AppMode.INCOGNITO) }, { state.toggleMode(AppMode.RESCUE) }, { state.toggleMode(AppMode.OFFLINE) },
                    { state.choose(Frame.ACCOUNT) }, { state.choose(Frame.SIGN_OUT) }, Modifier.width(WIDE - 16.dp), { state.choose(Frame.SETTINGS) },
                )
            }
        }
        // The tray leads there too, but only who is signed in has one.
        if (account == null) NavRow(text(R.string.settings), state.inSettings, wide, { NavIcon(Icons.Settings, state.inSettings) }) { state.openSettings() }
    }
}

/** Above the account's row, or beside it where the sidebar is folded. */
private class BesideAccount(private val wide: Boolean) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        if (wide) IntOffset(anchorBounds.left, anchorBounds.top - popupContentSize.height) else IntOffset(anchorBounds.right, anchorBounds.bottom - popupContentSize.height)
}

/** In the sidebar's first row, which also moves the window. */
@Composable
private fun HeadButton(bar: TitleBar, name: String, icon: ImageVector, says: String, enabled: Boolean, press: () -> Unit) = Box(
    Modifier.takesMouse(bar, name).size(40.dp, 36.dp).clip(CONTROL).clickable(enabled, onClickLabel = says, role = Role.Button, onClick = press).alpha(if (enabled) 1f else 0.36f), Alignment.Center,
) { SystemIcon(icon, Modifier, MaterialTheme.colorScheme.onSurface, 14) }

@Composable
private fun NavIcon(icon: ImageVector, chosen: Boolean) = SystemIcon(icon, Modifier, MaterialTheme.colorScheme.run { if (chosen) primary else onSurface })

/** Without room for its name, it says it under the mouse. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavRow(name: String, chosen: Boolean, wide: Boolean, icon: @Composable () -> Unit, count: Int? = null, open: () -> Unit) {
    if (wide) return NavButton(name, chosen, true, icon, count, open)
    TooltipArea({
        Text(name, Modifier.fluentOverlay(CONTROL).padding(horizontal = 8.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
    }) { NavButton(name, chosen, false, icon, count, open) }
}

@Composable
private fun NavButton(name: String, chosen: Boolean, wide: Boolean, icon: @Composable () -> Unit, count: Int?, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(colors.onSurface.copy(alpha = if (chosen) 0.08f else 0f), fading())
    Row(
        Modifier.fillMaxWidth().height(36.dp).clip(CONTROL).background(back).chosenLine(chosen).selectable(chosen, role = Role.Tab, onClick = open).then(if (wide) Modifier else Modifier.semantics { contentDescription = name }).padding(horizontal = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        icon()
        if (!wide) return@Row
        Text(name, Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        count?.let {
            Text("$it", Modifier.background(colors.primary, CircleShape).padding(horizontal = 6.dp), color = colors.onPrimary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private val searchField = FocusRequester()

/** False over a video, where there is no field. */
fun focusFluentSearch(): Boolean = runCatching { searchField.requestFocus() }.getOrDefault(false)

/** The same suggestions as in the Mac's search field. */
@Composable
fun FluentSearch(state: AppState, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val leave = LocalFocusManager.current
    var words by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var marked by remember { mutableIntStateOf(-1) }
    LaunchedEffect(state.tab, state.query) { words = if (state.tab == Tab.SEARCH) state.query else "" }
    LaunchedEffect(state.suggestions) { marked = -1 }
    LaunchedEffect(focused) {
        // A press on a suggestion takes the focus first.
        if (!focused) { delay(200); state.stopSuggesting() }
        // Asked with an empty field on the results, it would leave them.
        else if (words.isNotBlank() || state.tab != Tab.SEARCH) state.suggest(words)
    }
    fun take(index: Int) { leave.clearFocus(); state.take(index) }
    Box(modifier) {
        BasicTextField(
            words, { words = it; state.suggest(it) },
            Modifier.fillMaxWidth().focusRequester(searchField).onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val last = state.suggestions.lastIndex
                when (event.key) {
                    Key.DirectionDown -> marked = if (marked < last) marked + 1 else 0
                    Key.DirectionUp -> marked = if (marked > 0) marked - 1 else last
                    Key.Enter, Key.NumPadEnter -> if (marked >= 0) take(marked) else { leave.clearFocus(); state.searchAnywhere(words) }
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
            singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface), cursorBrush = SolidColor(colors.primary),
        ) { field ->
            Row(
                Modifier.height(32.dp).clip(CONTROL).background(colors.onSurface.copy(alpha = if (focused) 0.03f else 0.07f)).border(1.dp, rim(colors.onSurface.copy(alpha = 0.08f)), CONTROL)
                    .drawBehind {
                        val line = if (focused) 2.dp.toPx() else 1.dp.toPx()
                        drawRect(if (focused) colors.primary else colors.onSurface.copy(alpha = 0.4f), Offset(0f, size.height - line), Size(size.width, line))
                    }.padding(start = 10.dp, end = 8.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (words.isEmpty()) Text(text(R.string.search), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    field()
                }
                // It leaves the focus where it is: without it the cross would be gone before the button is let go.
                if (focused && words.isNotEmpty()) Box(
                    Modifier.size(24.dp).clip(CONTROL).focusProperties { canFocus = false }.clickable(onClickLabel = text(R.string.clear), role = Role.Button) { words = ""; state.suggest("") }.pointerHoverIcon(PointerIcon.Default), Alignment.Center,
                ) { SystemIcon(Icons.Close, Modifier, colors.onSurfaceVariant, 12) }
                SystemIcon(Icons.Search, Modifier, colors.onSurfaceVariant, 14)
            }
        }
        if (focused && state.suggestions.isNotEmpty()) Popup(offset = with(LocalDensity.current) { IntOffset(0, 34.dp.roundToPx()) }) {
            Column(Modifier.width(360.dp).fluentOverlay().padding(vertical = 4.dp)) {
                state.suggestions.forEachIndexed { index, it -> Suggested(it, words, index == marked) { take(index) } }
            }
        }
    }
}

/** As in Microsoft's store: a title with its cover and what it is, words with the sign of a search, and what was [typed] stands out. */
@Composable
private fun Suggested(suggestion: Suggestion, typed: String, marked: Boolean, take: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = suggestion.title
    Row(
        Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(if (title == null) 44.dp else 56.dp).clip(CONTROL).background(if (marked) colors.onSurface.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = take).padding(horizontal = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp, if (title == null) 32.dp else 48.dp).clip(CONTROL).background(colors.onSurface.copy(alpha = 0.06f)), Alignment.Center) {
            if (title != null) AsyncImage(picture(title.cover, 460, 657), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else SystemIcon(if (suggestion.searchedBefore) Icons.Time else Icons.Search, Modifier, colors.onSurface, 14)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(standingOut(suggestion.label, typed), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            suggestion.about()?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
        }
    }
}

/** What a suggested title is; null for words to search for. */
internal fun Suggestion.about(): String? {
    val kind = text(if ((title ?: return null).manga != null) R.string.manga else R.string.anime)
    // A manga's format is called the same.
    return listOf(kind, detail.removePrefix(kind).trim()).filter { it.isNotEmpty() }.joinToString("  ")
}

/** [words] with every beginning of a word that is [typed] in bold. */
internal fun standingOut(words: String, typed: String) = buildAnnotatedString {
    append(words)
    val wanted = typed.trim()
    if (wanted.isEmpty()) return@buildAnnotatedString
    var at = words.indexOf(wanted, ignoreCase = true)
    while (at >= 0) {
        if (at == 0 || !words[at - 1].isLetterOrDigit()) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), at, at + wanted.length)
        at = words.indexOf(wanted, at + wanted.length, ignoreCase = true)
    }
}

/** What opens over the page for a moment. */
@Composable
private fun Modifier.fluentOverlay(shape: RoundedCornerShape = OVERLAY) = shadow(16.dp, shape).background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
    .border(1.dp, rim(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)), shape)

@Composable
fun FluentButton(onClick: () -> Unit, modifier: Modifier, main: Boolean, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val held by mouse.collectIsPressedAsState()
    val over by mouse.collectIsHoveredAsState()
    val front = if (main) colors.onPrimary else colors.onSurface
    val back by animateColorAsState(
        if (main) colors.primary.copy(alpha = if (held) 0.8f else if (over) 0.9f else 1f)
        else colors.onSurface.copy(alpha = if (held) 0.05f else if (over) 0.13f else 0.09f).compositeOver(colors.surfaceContainerHigh), fading(),
    )
    CompositionLocalProvider(LocalContentColor provides front.copy(alpha = if (held) 0.75f else 1f)) {
        Row(
            modifier.height(32.dp).clip(CONTROL).background(back).border(1.dp, rim(front.copy(alpha = 0.08f)), CONTROL)
                .clickable(mouse, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content,
        )
    }
}

/** A few views of a page next to each other, with a short line under the one that is shown. */
@Composable
fun FluentChoice(options: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier) = Row(modifier.selectableGroup(), Arrangement.spacedBy(4.dp)) {
    val colors = MaterialTheme.colorScheme
    options.forEachIndexed { index, option ->
        val mark by animateFloatAsState(if (index == chosen) 1f else 0f, fading())
        Box(
            Modifier.height(36.dp).clip(CONTROL).selectable(index == chosen, role = Role.Tab) { choose(index) }.drawBehind {
                val line = Size(16.dp.toPx() * mark, 3.dp.toPx())
                if (mark > 0f) drawRoundRect(colors.primary, Offset((size.width - line.width) / 2, size.height - line.height), line, CornerRadius(line.height / 2))
            }.padding(horizontal = 12.dp),
            Alignment.Center,
        ) { Text(option, color = if (index == chosen) colors.onSurface else colors.onSurfaceVariant, maxLines = 1, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
fun FluentToggle(on: Boolean, set: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val held by mouse.collectIsPressedAsState()
    val over by mouse.collectIsHoveredAsState()
    val place by animateFloatAsState(if (on) 1f else 0f, fading())
    val back by animateColorAsState(if (on) colors.primary else colors.onSurface.copy(alpha = if (over) 0.08f else 0.03f), fading())
    val edge by animateColorAsState(if (on) colors.primary else rim(colors.onSurface.copy(alpha = 0.55f)), fading())
    val dot by animateColorAsState(if (on) colors.onPrimary else rim(colors.onSurface.copy(alpha = 0.75f)), fading())
    val tall by animateDpAsState(if (held || over) 14.dp else 12.dp, fading())
    val wide by animateDpAsState(if (held) 17.dp else tall, fading())
    Box(
        Modifier.size(40.dp, 20.dp).clip(CircleShape).background(back).border(1.dp, edge, CircleShape)
            .toggleable(on, mouse, indication = null, role = Role.Switch, onValueChange = set).padding(horizontal = 3.dp),
        Alignment.CenterStart,
    ) { Box(Modifier.offset { IntOffset(((34.dp - wide).toPx() * place).roundToInt(), 0) }.size(wide, tall).background(dot, CircleShape)) }
}

@Composable
fun FluentMenu(open: Boolean, close: () -> Unit, options: List<String>, chosen: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(open, close, shape = OVERLAY, containerColor = colors.surfaceContainerHigh, border = androidx.compose.foundation.BorderStroke(1.dp, rim(colors.onSurface.copy(alpha = 0.1f)))) {
        options.forEachIndexed { index, name ->
            val mouse = remember { MutableInteractionSource() }
            val over by mouse.collectIsHoveredAsState()
            val reached by mouse.collectIsFocusedAsState()
            MenuRow(name, over || reached, mouse, chosen = index == chosen) { close(); choose(index) }
        }
    }
}

/** [marked] is the row that the mouse or the keys are on. [icon] is 0 where there is only room for one, and null without that. */
@Composable
private fun MenuRow(name: String, marked: Boolean, mouse: MutableInteractionSource, modifier: Modifier = Modifier, icon: Int? = null, chosen: Boolean = false, enabled: Boolean = true, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val held by mouse.collectIsPressedAsState()
    val back = systemContrast?.chosen?.takeIf { marked } ?: colors.onSurface.copy(alpha = if (held) 0.05f else if (marked && chosen) 0.12f else if (marked || chosen) 0.08f else 0f)
    Row(
        modifier.padding(horizontal = 4.dp, vertical = 1.dp).fillMaxWidth().height(34.dp).clip(CONTROL).background(back).chosenLine(chosen)
            .clickable(mouse, indication = null, enabled, role = Role.Button, onClick = press).padding(start = 12.dp, end = 20.dp).alpha(if (enabled) 1f else 0.36f),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        OnFilled(marked) {
            val front = MaterialTheme.colorScheme.onSurface
            if (icon != null) Box(Modifier.size(18.dp)) { if (icon != 0) Glyph(icon, null, Modifier, front) }
            Text(name, color = front, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Closes the right-click menu that is open, null without one. Such a menu gets the keys before the page does. */
internal var closeMenu: (() -> Unit)? = null
    private set

/** Over the whole window, so that it hears of a press or the wheel beside the menu. */
private object WholeWindow : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

/** A right-click menu with its corner [at] the mouse, in pixels of the window. It opens to the other side where the window ends. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FluentMenuAt(at: Offset, entries: List<ContextMenuItem>, close: () -> Unit) {
    DisposableEffect(Unit) { closeMenu = close; onDispose { closeMenu = null } }
    val window = LocalWindowInfo.current
    // A press on a window behind others opens it before that one is in front.
    LaunchedEffect(window) { snapshotFlow { window.isWindowFocused }.dropWhile { !it }.first { !it }; close() }
    val menu = remember { FocusRequester() }
    val rows = remember(entries) { entries.map { FocusRequester() } }
    var marked by remember { mutableIntStateOf(-1) }
    fun key(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val possible = entries.indices.filter { entries[it].enabled }
        val next = when (event.key) {
            Key.Escape -> { close(); return true }
            Key.DirectionDown -> possible.firstOrNull { it > marked } ?: possible.firstOrNull()
            Key.DirectionUp -> possible.lastOrNull { it < marked } ?: possible.lastOrNull()
            Key.MoveHome -> possible.firstOrNull()
            Key.MoveEnd -> possible.lastOrNull()
            else -> return false
        }
        next?.let { rows[it].requestFocus() }
        return true
    }
    val calm = LocalCalm.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { menu.requestFocus(); shown.animateTo(1f, fading()) }
    val icons = entries.map { entry -> (entry as? MenuEntry)?.let { symbols[it.symbol] }?.takeIf { drawings != null } ?: 0 }
    // Keys the menu has no use for don't reach the page either. Alt+F4 and the like go on to the system.
    Popup(WholeWindow, close, PopupProperties(focusable = true), onPreviewKeyEvent = ::key, onKeyEvent = { !it.isAltPressed }) {
        // All of it fades, as a fading part would lose its shadow.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
            Spacer(Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press) { close() }.onPointerEvent(PointerEventType.Scroll) { close() })
            Column(
                Modifier.layout { measurable, room ->
                    val drawn = measurable.measure(room.copy(minWidth = 0, minHeight = 0))
                    val (x, y) = at.x.roundToInt() to at.y.roundToInt()
                    val fitsRight = x + drawn.width <= room.maxWidth
                    val right = if (layoutDirection == LayoutDirection.Ltr) fitsRight || x < drawn.width else fitsRight && x < drawn.width
                    val below = y + drawn.height <= room.maxHeight
                    layout(room.maxWidth, room.maxHeight) {
                        val way = if (calm) 0f else 8.dp.toPx() * (1f - shown.value)
                        drawn.place(
                            (if (right) x else x - drawn.width).coerceIn(0, room.maxWidth - drawn.width),
                            (if (below) y else y - drawn.height).coerceIn(0, room.maxHeight - drawn.height) + (if (below) -way else way).roundToInt(),
                        )
                    }
                }.fluentOverlay().pointerInput(Unit) {}.focusRequester(menu).semantics { awtRole = AccessibleRole.POPUP_MENU }.focusable()
                    .verticalScroll(rememberScrollState()).padding(vertical = 4.dp).width(IntrinsicSize.Max),
            ) {
                entries.forEachIndexed { index, entry ->
                    val mouse = remember { MutableInteractionSource() }
                    val over by mouse.collectIsHoveredAsState()
                    // Only one is marked: the mouse takes it from the keys, and they from the mouse.
                    LaunchedEffect(over) { if (over) rows[index].requestFocus() else if (marked == index) menu.requestFocus() }
                    MenuRow(
                        entry.label, marked == index, mouse,
                        Modifier.focusRequester(rows[index]).onFocusChanged { if (it.isFocused) marked = index else if (marked == index) marked = -1 }
                            .focusProperties { canFocus = true }.semantics { awtRole = AccessibleRole.MENU_ITEM },
                        icons[index].takeIf { icons.any { it != 0 } }, enabled = entry.enabled,
                    ) { close(); entry.onClick() }
                }
            }
        }
    }
}
