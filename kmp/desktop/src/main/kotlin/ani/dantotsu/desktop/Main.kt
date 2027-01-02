package ani.dantotsu.desktop

import androidx.compose.foundation.layout.fillMaxSize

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
import androidx.compose.ui.awt.awtEventOrNull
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
    System.getProperty("editotsu.rehearse")?.let { Rehearsal.run(File(it)) }
    val link = started.firstOrNull().orEmpty()
    val app = OneApp(dataFolder().resolve("running"))
    // Elsewhere the system makes sure by itself that there is only one.
    if (Windows.here && app.tell(link)) return
    // Dark window parts with the dark theme. Read once, before the first window.
    System.setProperty("apple.awt.application.appearance", "system")
    System.setProperty("apple.laf.useScreenMenuBar", "true")
    startApp()
    secretStore = if (Windows.here) WindowsSecrets(dataFolder()) else MacChrome.keychain()
    // The browser comes back here after signing in. The link carries the login, so it is never written anywhere.
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_URI)) {
        Desktop.getDesktop().setOpenURIHandler { links.trySend(it.uri.toString()) }
    }
    if (Windows.here) {
        runCatching { app.listen { links.trySend(it) } }
        if (link.isNotEmpty()) links.trySend(link)
        System.getProperty("editotsu.folder")?.let { folder -> thread(name = "link names", isDaemon = true) { runCatching { Windows.claimLinks(File(folder).canonicalFile) } } }
    }
    application {
        val lock = remember { DesktopLock() }
        var locked by remember { mutableStateOf(lock.enabled) }
        if (!locked) Editotsu() else Window(onCloseRequest = ::exitApplication, title = "Editotsu",
            state = rememberWindowState(size = DpSize(440.dp, 320.dp))) {
            EditotsuTheme(Look("OCEAN", Look.DARK, black = false), mac = !Windows.here) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                        LockForm(lock, true) { locked = false }
                    }
                }
            }
        }
    }
}

/** Links that the system hands to the app, kept until the window is there. */
private val links = Channel<String>(4, BufferOverflow.DROP_OLDEST)

private const val FULL_SCREEN_SETTLES_MS = 1_200L
private const val WINDOW_WIDTH = "desktop_window_width"
private const val WINDOW_HEIGHT = "desktop_window_height"

/** One key per page, in the order of the sidebar. */
private val numbers = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

private val storeIcon by lazy { Image.makeFromEncoded(checkNotNull(Windows::class.java.getResourceAsStream("/ic_launcher-playstore.png")) { "no icon" }.use { it.readBytes() }) }

/** The app's icon with round corners, [size] pixels wide. Not the one in the mipmap folders: that is still the old app's. */
fun appIcon(size: Int): ImageBitmap {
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
internal fun ApplicationScope.Editotsu() {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(scope) }
    var display by remember { mutableStateOf(MacChrome.displayPreferences()) }
    var still by remember { mutableStateOf(!Windows.animates()) }
    val calm = still || display and 1 != 0
    remember { Windows.watchContrast { systemContrast = it } }
    remember { MacChrome.hoursTo24()?.let { hoursTo24 = it } }
    remember { systemsColour()?.let { systemColour = Color(it) } }
    remember {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_PREFERENCES)) {
            Desktop.getDesktop().setPreferencesHandler { state.openSettings() }
        }
    }
    val titleBar = remember { TitleBar() }
    /** Where the window was before it went into the corner. */
    var large by remember { mutableStateOf<java.awt.Rectangle?>(null) }
    var focus by remember { mutableStateOf<FocusManager?>(null) }
    var chrome by remember { mutableStateOf<MacChrome?>(null) }
    val place = rememberWindowState(
        size = DpSize(PrefManager.getCustomVal(WINDOW_WIDTH, 1180).dp, PrefManager.getCustomVal(WINDOW_HEIGHT, 780).dp),
    )
    LaunchedEffect(place) {
        // Not each step of a resize, and neither the size of the whole screen nor that of a video.
        snapshotFlow { place.size.takeIf { place.placement == WindowPlacement.Floating && !state.fullScreen && !state.alone } }.collectLatest { size ->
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
            state.closeAll()
            exitApplication()
        },
        state = place,
        title = "Editotsu",
        onPreviewKeyEvent = { event ->
            val shortcut = when {
                event.key == Key.Escape -> fun(): Boolean { return chrome == null && state.stopSuggesting() || state.panel.leave() || state.back() }
                event.key == Key.DirectionLeft && event.isAltPressed && chrome == null -> state::back
                // AltGr comes with Ctrl and Alt on Windows, but it writes letters: ę is AltGr and E.
                Windows.here && event.awtEventOrNull?.isAltGraphDown == true -> null
                // On a Mac the menu bar has the others.
                chrome != null || !(event.isMetaPressed || event.isCtrlPressed) -> null
                else -> when (event.key) {
                    Key.LeftBracket -> state::back
                    in numbers -> fun(): Boolean { state.tabs.getOrNull(numbers.indexOf(event.key))?.let(state::select); return true }
                    Key.Equals, Key.Plus -> fun(): Boolean { state.zoomBy(1.1f); return true }
                    Key.Comma -> fun(): Boolean { state.openSettings(); return true }
                    Key.E -> fun(): Boolean { return state.editShown() }
                    Key.I -> state::togglePanel.takeIf { event.isAltPressed }
                    Key.Minus -> fun(): Boolean { state.zoomBy(1 / 1.1f); return true }
                    Key.F -> fun(): Boolean { if (titleBar.frame?.search() != true && !focusFluentSearch()) state.select(Tab.SEARCH); return true }
                    else -> null
                }
            }
            state.pageKey(event) || event.type == KeyEventType.KeyDown && shortcut?.invoke() == true
        },
        onKeyEvent = { event ->
            state.previewKey(event) || focus?.step(event) == true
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
        // A Mac has its own way.
        val videoShape = remember(window) {
            if (!Windows.here) null else VideoShape(window, titleBar).also { shape ->
                val base = windowSystem
                val dialogs = WindowsDialogs(window)
                windowSystem = object : WindowSystem by base {
                    override fun videoShape(wide: Double) = shape.set(wide)
                    override val fitsVideo get() = shape.fits
                    override suspend fun chooseFiles(vararg endings: String) = dialogs.files(endings)
                    override suspend fun saveFile(name: String) = dialogs.save(name)
                    override suspend fun chooseFolder(initial: File?) = dialogs.folder(initial)
                }
            }
        }
        chrome?.let { Menus(state, place, it) }
        LaunchedEffect(window) { titleBar.take(window, state) }
        // A Mac does it by itself, in the shape of the video.
        val floats = state.watching?.small == true && state.onVideo
        LaunchedEffect(window, chrome, floats) {
            chrome?.float(floats) ?: run {
                if (floats) large = window.bounds else if (large == null) return@run
                window.isAlwaysOnTop = floats
                // In the shape of the video it has its own smallest size.
                videoShape?.settle()
                if (videoShape?.fits != true) window.minimumSize = if (floats) Dimension(320, 180) else Dimension(640, 480)
                if (floats) {
                    val room = window.graphicsConfiguration.bounds
                    val edge = window.toolkit.getScreenInsets(window.graphicsConfiguration)
                    val high = videoShape?.high(440) ?: 248
                    window.setBounds(room.x + room.width - edge.right - 440 - 20, room.y + room.height - edge.bottom - high - 20, 440, high)
                } else { large?.let { window.bounds = it }; large = null }
            }
        }
        if (Windows.here) LaunchedEffect(window, state.fullScreen) {
            runCatching { Windows.fillScreen(window.windowHandle, state.fullScreen) }.onFailure { Logger.log("Full screen: $it") }
        }
        LaunchedEffect(window) {
            for (link in links) {
                state.follow(link)
                window.toFront()
                window.isMinimized = false
                if (Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) Desktop.getDesktop().requestForeground(true)
            }
        }
        // The window has to be on screen before macOS can add to it.
        LaunchedEffect(window) {
            chrome = MacChrome.attach(
                title = window.title,
                tabs = state.tabs,
                sidebarWidth = SIDEBAR_WIDTH.value.toDouble(),
                backX = DESKTOP_START.value.toDouble(),
                onSelect = state::choose,
                onArranged = state::arrange,
                onBack = { state.back() },
                onSearch = { state.suggest(it) },
                onSubmit = { state.searchAnywhere(it) },
                onSuggested = state::take,
                onSwipe = state::swipe,
                onPinch = { state.pinch(1f + it) },
            )?.also { mac ->
                mac.onFirmPress = { state.preview(state.pointedCover) }
                val base = windowSystem
                windowSystem = object : WindowSystem by base {
                    override suspend fun chooseFiles(vararg endings: String) =
                        mac.choose(0, endings.joinToString(",") { it.trimStart('.') })

                    override suspend fun chooseFolder(initial: File?) = mac.choose(2, initial?.absolutePath.orEmpty()).singleOrNull()

                    override suspend fun saveFile(name: String): File? {
                        val chosen = mac.choose(1, name).singleOrNull() ?: return null
                        // Never change a path after the native overwrite confirmation.
                        return chosen.takeIf { it.extension.equals(File(name).extension, ignoreCase = true) }
                    }

                    override fun requestAlerts() = mac.requestAlerts()
                    override fun notify(id: String, title: String, body: String) = mac.notify(id, title, body)
                    override fun mediaSession(now: MediaNow?, controls: MediaControls?) = mac.mediaSession(now, controls)
                }
            }
        }
        focus = LocalFocusManager.current
        // Whoever changes the system's colour comes back from its settings.
        val inFront = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(chrome, inFront) {
            if (chrome != null && inFront) while (true) {
                display = MacChrome.displayPreferences()
                delay(1200)
            }
        }
        LaunchedEffect(inFront) {
            if (Windows.here) still = !Windows.animates()
            withContext(Dispatchers.IO) { systemsColour() }?.let { systemColour = Color(it) }
        }
        EditotsuTheme(state.look, mac = chrome != null, taste = state.taste, display = display) {
            Feed(state, chrome ?: titleBar.frame)
            val surface = if (LocalFluent.current) MaterialTheme.colorScheme.base else MaterialTheme.colorScheme.surface
            val words = MaterialTheme.colorScheme.onSurface
            LaunchedEffect(surface, words) {
                if (Windows.here) Windows.paintTitleBar(window.windowHandle, dark = surface.luminance() < 0.5f, surface.toArgb(), words.toArgb())
            }
            LaunchedEffect(surface) {
                // What shows at the edges for a moment while the window is made larger.
                val behind = java.awt.Color(surface.toArgb())
                listOf(window, window.rootPane, window.layeredPane, window.contentPane).forEach { it.background = behind }
            }
            CompositionLocalProvider(LocalTitleBar provides titleBar, LocalFills provides (place.placement == WindowPlacement.Maximized), LocalCalm provides (calm || state.taste.time == 0f), LocalChrome provides chrome, LocalFrame provides chrome,
                LocalContextMenuRepresentation provides (chrome?.let { SystemMenus(it::menu) } ?: MaterialTheme.colorScheme.run { DefaultContextMenuRepresentation(surfaceContainerHigh, onSurface, onSurface.copy(alpha = 0.08f)) }),
            ) {
                // The button under the thumb of many mice.
                Box(Modifier.onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { if (it.buttons.isBackPressed) state.back() }) {
                    App(state, systemSidebar = chrome != null)
                }
            }
        }
    }
}

/** The menu bar: everything the app can do, with its keys. */
@Composable
private fun FrameWindowScope.Menus(state: AppState, place: WindowState, chrome: MacChrome) = MenuBar {
    fun command(key: Key, control: Boolean = false) = KeyShortcut(key, meta = true, ctrl = control)
    Menu("View") {
        state.tabs.forEachIndexed { index, tab -> Item(text(tab.label), shortcut = numbers.getOrNull(index)?.let { command(it) }) { chrome.closeTray(); state.select(tab) } }
        Separator()
        Item(text(R.string.refresh), shortcut = command(Key.R)) { chrome.closeTray(); state.refresh() }
        Separator()
        val panel = state.panelHere
        Item(if (panel != null && state.panel.isOpen(panel)) "Hide ${text(panel.label)}" else "Show ${panel?.let { text(it.label) } ?: "Side Panel"}", enabled = panel != null, shortcut = KeyShortcut(Key.I, meta = true, alt = true)) { chrome.closeTray(); state.togglePanel() }
        Separator()
        Item("Zoom In", shortcut = command(Key.Equals)) { state.zoomBy(1.1f) }
        Item("Zoom Out", shortcut = command(Key.Minus)) { state.zoomBy(1 / 1.1f) }
        Item("Actual Size", shortcut = command(Key.Zero)) { state.usualZoom() }
        Separator()
        val full = place.placement == WindowPlacement.Fullscreen
        Item(if (full) "Exit Full Screen" else "Enter Full Screen", shortcut = command(Key.F, control = true)) {
            place.placement = if (full) WindowPlacement.Floating else WindowPlacement.Fullscreen
        }
    }
    Menu("Go") {
        Item(text(R.string.back), enabled = state.opened.isNotEmpty(), shortcut = command(Key.LeftBracket)) { chrome.closeTray(); state.back() }
        Item(text(R.string.search), shortcut = command(Key.F)) { chrome.closeTray(); chrome.focusSearch() }
        Item(text(R.string.browse_anime)) { chrome.closeTray(); state.browse(Kind.ANIME) }
        Item(text(R.string.browse_manga)) { chrome.closeTray(); state.browse(Kind.MANGA) }
    }
    Menu("Title") {
        val shown = state.opened.lastOrNull() as? Opened.Title
        Item(text(R.string.cover_hold_edit), enabled = shown != null && state.account != null, shortcut = command(Key.E)) { chrome.closeTray(); state.editShown() }
    }
    Menu("Account") {
        if (state.account != null) state.accountActions().forEach { (name, _, act) -> Item(name) { chrome.closeTray(); act() } }
        else Item(text(R.string.login_with_anilist)) { chrome.closeTray(); state.signIn() }
    }
    Menu("Window") {
        Item("Minimize", shortcut = command(Key.M)) { place.isMinimized = true }
        Item("Zoom") { place.placement = if (place.placement == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized }
    }
}
