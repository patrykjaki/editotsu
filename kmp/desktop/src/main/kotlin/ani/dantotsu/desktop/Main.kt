package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.DefaultContextMenuRepresentation
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ani.dantotsu.R
import ani.dantotsu.desktop.player.key as playerKey
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import java.awt.Desktop
import java.awt.Dimension
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

fun main(vararg started: String) {
    val link = started.firstOrNull().orEmpty()
    val app = OneApp(dataFolder().resolve("running"))
    // Elsewhere the system makes sure by itself that there is only one.
    if (Windows.here && app.tell(link)) return
    // Dark window parts with the dark theme. Read once, before the first window.
    System.setProperty("apple.awt.application.appearance", "system")
    System.setProperty("apple.laf.useScreenMenuBar", "true")
    AndroidLayer.start(dataFolder().apply { onlyForMe() })
    // In the background: the window doesn't wait for them.
    thread(name = "extensions", isDaemon = true) {
        Extensions.start(dataFolder().resolve("extensions"))
        ExtensionStores.refresh()
    }
    // The browser comes back here after signing in. The link carries the login, so it is never written anywhere.
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_URI)) {
        Desktop.getDesktop().setOpenURIHandler { links.trySend(it.uri.toString()) }
    }
    if (Windows.here) {
        runCatching { app.listen { links.trySend(it) } }
        if (link.isNotEmpty()) links.trySend(link)
        System.getProperty("editotsu.folder")?.let { folder -> thread(name = "link names", isDaemon = true) { runCatching { Windows.claimLinks(File(folder).canonicalFile) } } }
    }
    application { Editotsu() }
}

/** Links that the system hands to the app, kept until the window is there. */
private val links = Channel<String>(4, BufferOverflow.DROP_OLDEST)

/** The folder holds the login: other users of the computer can't look inside. */
private fun File.onlyForMe() {
    mkdirs()
    // Windows keeps the folder of each user from the others by itself.
    if (Windows.here) return
    setReadable(false, false); setWritable(false, false); setExecutable(false, false)
    setReadable(true, true); setWritable(true, true); setExecutable(true, true)
}

private val arrows = mapOf(
    Key.DirectionLeft to FocusDirection.Left, Key.DirectionRight to FocusDirection.Right,
    Key.DirectionUp to FocusDirection.Up, Key.DirectionDown to FocusDirection.Down,
)

private const val FULL_SCREEN_SETTLES_MS = 1_200L
private const val WINDOW_WIDTH = "desktop_window_width"
private const val WINDOW_HEIGHT = "desktop_window_height"

/** One key per page, in the order of the sidebar. */
private val numbers = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight)

/** Where each system keeps what an app remembers. */
private fun dataFolder(): File {
    val home = File(System.getProperty("user.home"))
    val system = System.getProperty("os.name")
    return when {
        system.startsWith("Mac") -> home.resolve("Library/Application Support")
        system.startsWith("Windows") -> System.getenv("APPDATA")?.let(::File) ?: home
        else -> System.getenv("XDG_DATA_HOME")?.let(::File) ?: home.resolve(".local/share")
    }.resolve("Editotsu")
}

private val storeIcon by lazy { Image.makeFromEncoded(checkNotNull(Windows::class.java.getResourceAsStream("/ic_launcher-playstore.png")) { "no icon" }.use { it.readBytes() }) }

/** The app's icon with round corners, [size] pixels wide. Not the one in the mipmap folders: that is still the old app's. */
internal fun appIcon(size: Int): ImageBitmap {
    val surface = Surface.makeRasterN32Premul(size, size)
    surface.canvas.clipRRect(RRect.makeXYWH(0f, 0f, size.toFloat(), size.toFloat(), size * 0.22f), true)
    surface.canvas.drawImageRect(storeIcon, Rect.makeWH(storeIcon.width.toFloat(), storeIcon.height.toFloat()), Rect.makeWH(size.toFloat(), size.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
    return surface.makeImageSnapshot().toComposeImageBitmap()
}

/** Each system takes the nearest for title bar, taskbar and window switcher. */
private fun appIcons() = listOf(16, 20, 24, 32, 40, 48, 64, 256).map { appIcon(it).toAwtImage() }

private fun systemsColour() = if (Windows.here) Windows.accent() else MacChrome.systemColour()

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ApplicationScope.Editotsu() {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(scope) }
    val calm = remember { MacChrome.wantsLessMotion() }
    remember { systemsColour()?.let { systemColour = Color(it) } }
    remember {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_PREFERENCES)) {
            Desktop.getDesktop().setPreferencesHandler { state.openSettings() }
        }
    }
    val titleBar = remember { TitleBar() }
    var focus by remember { mutableStateOf<FocusManager?>(null) }
    var chrome by remember { mutableStateOf<MacChrome?>(null) }
    val place = rememberWindowState(
        size = DpSize(PrefManager.getCustomVal(WINDOW_WIDTH, 1180).dp, PrefManager.getCustomVal(WINDOW_HEIGHT, 780).dp),
    )
    LaunchedEffect(place) {
        // Not each step of a resize, and not the size of the whole screen.
        snapshotFlow { place.size.takeIf { place.placement == WindowPlacement.Floating && !state.fullScreen } }.collectLatest { size ->
            delay(500)
            if (size == null || !size.isSpecified) return@collectLatest
            PrefManager.setCustomVal(WINDOW_WIDTH, size.width.value.toInt())
            PrefManager.setCustomVal(WINDOW_HEIGHT, size.height.value.toInt())
        }
    }
    // Windows has its own way, below.
    if (!Windows.here) LaunchedEffect(place) {
        snapshotFlow { state.fullScreen }.collect { full ->
            if (full != (place.placement == WindowPlacement.Fullscreen)) place.placement = if (full) WindowPlacement.Fullscreen else WindowPlacement.Floating
        }
    }
    // Only once the window has settled: on its way to the whole screen it still says that it isn't there.
    if (!Windows.here) LaunchedEffect(place) {
        snapshotFlow { place.placement == WindowPlacement.Fullscreen }.collectLatest { full ->
            delay(FULL_SCREEN_SETTLES_MS)
            state.fullScreen = full
        }
    }
    Window(
        onCloseRequest = {
            // It remembers how far one was.
            state.watching?.close()
            exitApplication()
        },
        state = place,
        title = "Editotsu",
        onPreviewKeyEvent = { event ->
            val shortcut = when {
                event.key == Key.Escape -> fun(): Boolean { return chrome == null && state.stopSuggesting() || state.panel.leave() || state.back() }
                event.key == Key.DirectionLeft && event.isAltPressed && chrome == null -> state::back
                // On a Mac the menu bar has the others.
                chrome != null || !(event.isMetaPressed || event.isCtrlPressed) -> null
                else -> when (event.key) {
                    Key.LeftBracket -> state::back
                    in numbers -> fun(): Boolean { state.select(Tab.entries[numbers.indexOf(event.key)]); return true }
                    Key.Equals, Key.Plus -> fun(): Boolean { state.resizeCovers(1.1f); return true }
                    Key.Comma -> fun(): Boolean { state.openSettings(); return true }
                    Key.E -> fun(): Boolean { return state.editShown() }
                    Key.I -> state::togglePanel.takeIf { event.isAltPressed }
                    Key.Minus -> fun(): Boolean { state.resizeCovers(1 / 1.1f); return true }
                    Key.F -> fun(): Boolean { if (!focusFluentSearch()) state.select(Tab.SEARCH); return true }
                    else -> null
                }
            }
            state.watching?.playerKey(event, state) == true || event.type == KeyEventType.KeyDown && shortcut?.invoke() == true
        },
        // What nothing on the page wanted: the arrows go from cover to cover.
        onKeyEvent = { event ->
            val way = arrows[event.key]
            way != null && event.type == KeyEventType.KeyDown && focus?.moveFocus(way) == true
        },
    ) {
        remember(window) {
            window.minimumSize = Dimension(640, 480)
            // A Mac takes it from the app itself. Elsewhere it would be Java's.
            if (chrome == null) window.iconImages = appIcons()
            // The page reaches up under the window buttons, as in Apple's own apps. Other systems ignore these.
            listOf("fullWindowContent", "transparentTitleBar").forEach { window.rootPane.putClientProperty("apple.awt.$it", true) }
            window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
        }
        chrome?.let { Menus(state, place, it) }
        LaunchedEffect(window) { titleBar.take(window.windowHandle) }
        if (Windows.here) LaunchedEffect(window, state.fullScreen) {
            runCatching { Windows.fillScreen(window.windowHandle, state.fullScreen) }.onFailure { Logger.log("Full screen: $it") }
        }
        LaunchedEffect(window) {
            for (link in links) {
                if (link.startsWith("editotsu://anilist")) state.signedIn(link)
                // Started a second time without a link, the window only comes to the front.
                else if (link.isNotEmpty()) repositoryIn(link)?.let {
                    state.offeredRepository = it
                    state.openSettings(Part.EXTENSIONS)
                }
                window.toFront()
                window.isMinimized = false
                if (Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) Desktop.getDesktop().requestForeground(true)
            }
        }
        // The window has to be on screen before macOS can add to it.
        LaunchedEffect(window) {
            chrome = MacChrome.attach(
                title = window.title,
                items = Tab.entries.filter { it != Tab.SEARCH }.map { text(it.label) to it.symbol },
                sidebarWidth = SIDEBAR_WIDTH.value.toDouble(),
                backX = DESKTOP_START.value.toDouble(),
                onSelect = { chosen ->
                    when {
                        chosen == MacChrome.PANEL -> state.togglePanel()
                        chosen == MacChrome.SETTINGS -> state.openSettings()
                        chosen != MacChrome.ACCOUNT -> state.select(Tab.entries[chosen])
                        state.account == null -> state.signIn()
                        else -> state.openOwnProfile()
                    }
                },
                onBack = { state.back() },
                onSearch = { state.suggest(it) },
                onSubmit = { state.searchAnywhere(it) },
                onSuggested = state::take,
                onSwipe = state::swipe,
                onPinch = { state.resizeCovers(1f + it) },
            )
        }
        LaunchedEffect(chrome, state.account) { chrome?.account(state.account?.name.orEmpty(), state.account?.picture.orEmpty()) }
        LaunchedEffect(chrome, state.unread) { chrome?.count(Tab.ALERTS.ordinal, state.unread) }
        LaunchedEffect(chrome, state.suggestions) {
            chrome?.suggest(state.suggestions.map { listOf(it.label, it.symbol, it.words, it.detail) })
        }
        LaunchedEffect(chrome, state.tab, state.opened.isEmpty(), state.onOwnProfile, state.inSettings) {
            val marked = when {
                state.onOwnProfile -> MacChrome.ACCOUNT
                state.tab == Tab.SEARCH || state.inSettings -> -1
                else -> state.tab.ordinal
            }
            chrome?.update(marked, canGoBack = state.opened.isNotEmpty())
        }
        val panel = state.panelHere
        LaunchedEffect(chrome, panel) { chrome?.panel(panel?.symbol.orEmpty(), panel?.let { text(it.label) }.orEmpty()) }
        focus = LocalFocusManager.current
        // Whoever changes the Mac's colour comes back from its settings.
        val inFront = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(inFront) { withContext(Dispatchers.IO) { systemsColour() }?.let { systemColour = Color(it) } }
        LaunchedEffect(chrome, state.look.mode) { chrome?.appearance(state.look.mode) }
        EditotsuTheme(state.look, mac = chrome != null) {
            val primary = MaterialTheme.colorScheme.primary
            val surface = if (LocalFluent.current) MaterialTheme.colorScheme.base else MaterialTheme.colorScheme.surface
            val words = MaterialTheme.colorScheme.onSurface
            LaunchedEffect(surface, words) {
                if (Windows.here) Windows.paintTitleBar(window.windowHandle, dark = surface.luminance() < 0.5f, surface.toArgb(), words.toArgb())
            }
            LaunchedEffect(chrome, primary, surface) {
                chrome?.tint(primary.toArgb(), surface.toArgb())
                // What shows at the edges for a moment while the window is made larger.
                val behind = java.awt.Color(surface.toArgb())
                listOf(window, window.rootPane, window.layeredPane, window.contentPane).forEach { it.background = behind }
            }
            CompositionLocalProvider(LocalTitleBar provides titleBar, LocalFills provides (place.placement == WindowPlacement.Maximized), LocalCalm provides calm, LocalChrome provides chrome, LocalCoverWidth provides 148.dp * state.coverSize,
                LocalContextMenuRepresentation provides (chrome?.let(::MacMenus) ?: MaterialTheme.colorScheme.run { DefaultContextMenuRepresentation(surfaceContainerHigh, onSurface, onSurface.copy(alpha = 0.08f)) }),
            ) {
                // The button under the thumb of many mice.
                Box(Modifier.onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { if (it.buttons.isBackPressed) state.back() }) {
                    App(state, systemSidebar = chrome != null)
                }
            }
        }
    }
}

private fun AppState.editShown(): Boolean {
    val title = opened.lastOrNull() as? Opened.Title ?: return false
    if (account == null) return false
    edit(title.media)
    return true
}

/** The menu bar: everything the app can do, with its keys. */
@Composable
private fun FrameWindowScope.Menus(state: AppState, place: WindowState, chrome: MacChrome) = MenuBar {
    fun command(key: Key, control: Boolean = false) = KeyShortcut(key, meta = true, ctrl = control)
    Menu("View") {
        Tab.entries.filter { it != Tab.SEARCH }.forEachIndexed { index, tab -> Item(text(tab.label), shortcut = command(numbers[index])) { state.select(tab) } }
        Separator()
        Item(text(R.string.refresh), shortcut = command(Key.R)) { state.refresh() }
        Separator()
        val panel = state.panelHere
        Item(if (panel != null && state.panel.isOpen(panel)) "Hide ${text(panel.label)}" else "Show ${panel?.let { text(it.label) } ?: "Side Panel"}", enabled = panel != null, shortcut = KeyShortcut(Key.I, meta = true, alt = true)) { state.togglePanel() }
        Separator()
        Item("Larger Covers", shortcut = command(Key.Equals)) { state.resizeCovers(1.1f) }
        Item("Smaller Covers", shortcut = command(Key.Minus)) { state.resizeCovers(1 / 1.1f) }
        Item("Actual Size", shortcut = command(Key.Zero)) { state.usualCoverSize() }
        Separator()
        val full = place.placement == WindowPlacement.Fullscreen
        Item(if (full) "Exit Full Screen" else "Enter Full Screen", shortcut = command(Key.F, control = true)) {
            place.placement = if (full) WindowPlacement.Floating else WindowPlacement.Fullscreen
        }
    }
    Menu("Go") {
        Item(text(R.string.back), enabled = state.opened.isNotEmpty(), shortcut = command(Key.LeftBracket)) { state.back() }
        Item(text(R.string.search), shortcut = command(Key.F)) { chrome.focusSearch() }
        Item(text(R.string.browse_anime)) { state.browse(Kind.ANIME) }
        Item(text(R.string.browse_manga)) { state.browse(Kind.MANGA) }
    }
    Menu("Title") {
        val shown = state.opened.lastOrNull() as? Opened.Title
        Item(text(R.string.cover_hold_edit), enabled = shown != null && state.account != null, shortcut = command(Key.E)) { state.editShown() }
    }
    Menu("Account") {
        state.account?.let { accountActions(it, state).forEach { (name, _, act) -> Item(name) { act() } } }
            ?: Item(text(R.string.login_with_anilist)) { state.signIn() }
    }
    Menu("Window") {
        Item("Minimize", shortcut = command(Key.M)) { place.isMinimized = true }
        Item("Zoom") { place.placement = if (place.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized }
    }
}

/** Name, symbol and what it does. */
private fun accountActions(account: Account, state: AppState): List<Triple<String, String, () -> Unit>> = listOf(
    Triple(text(R.string.profile), "person.crop.circle") { state.openOwnProfile() },
    Triple(text(R.string.view_on_anilist), "safari") { openLinkInBrowser("https://anilist.co/user/${account.name}") },
    Triple(text(R.string.logout), "rectangle.portrait.and.arrow.right") { state.signOut() },
)
