package ani.dantotsu.linux

import androidx.compose.ui.graphics.Color
import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.browse
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.DesktopLock
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.choose
import ani.dantotsu.desktop.editShown
import ani.dantotsu.desktop.follow
import ani.dantotsu.desktop.leave
import ani.dantotsu.desktop.secretStore
import ani.dantotsu.desktop.startApp
import ani.dantotsu.desktop.systemColour
import ani.dantotsu.desktop.text
import ani.dantotsu.desktop.windowSystem
import ani.dantotsu.settings.saving.PrefManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.gnome.adw.AboutDialog
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.adw.Breakpoint
import org.gnome.adw.BreakpointCondition
import org.gnome.adw.ShortcutsDialog
import org.gnome.adw.ShortcutsItem
import org.gnome.adw.ShortcutsSection
import org.gnome.adw.StyleManager
import org.gnome.adw.Toast
import org.gnome.adw.ToastOverlay
import org.gnome.gio.AppInfo
import org.gnome.gio.ApplicationFlags
import org.gnome.gio.Menu
import org.gnome.gio.SimpleAction
import org.gnome.gtk.License
import org.gnome.gtk.Settings
import java.awt.GraphicsEnvironment
import java.lang.foreign.Arena
import java.lang.foreign.SymbolLookup
import kotlin.system.exitProcess

internal const val APP_ID = "ani.editotsu.desktop"
internal const val ALERTS = "alerts"
private const val WINDOW_WIDTH = "desktop_window_width"
private const val WINDOW_HEIGHT = "desktop_window_height"
private const val USUAL_DPI = 96 * 1024

private val handledSchemes = listOf("editotsu://", "dantotsu://", "aniyomi://", "tachiyomi://", "mihon://")

/** Editotsu for Linux: a native libadwaita window around the shared Compose pages. `--plain` draws without the GPU, `--search` begins in the search field. */
fun main(args: Array<String>) {
    // Java's own windows aren't used, and looking for them needs X11.
    System.setProperty("java.awt.headless", "true")
    // Java asks for it once and remembers. The page would take it for a test and leave out the first start.
    GraphicsEnvironment.isHeadless()
    System.clearProperty("java.awt.headless")
    // Before the torrent library: it has a C++ library of its own inside, and Skia crashes if it gets that one instead of the system's.
    runCatching { SymbolLookup.libraryLookup("libstdc++.so.6", Arena.global()) }
    // HANDLES_COMMAND_LINE keeps URL fragments (the part after # in OAuth callbacks), which HANDLES_OPEN drops.
    val app = Application(APP_ID, ApplicationFlags.HANDLES_COMMAND_LINE)
    // A second start only hands its link to the app that runs. It must not open the same data as well.
    runCatching { app.register(null) }.onFailure { it.printStackTrace() }
    if (app.getIsRegistered() && app.getIsRemote()) exitProcess(app.run(arrayOf(APP_ID, *args)))
    startApp()
    secretStore = Keyring
    browse = { AppInfo.launchDefaultForUri(it, null) }
    var session: Session? = null
    val lock = DesktopLock()
    var asking: LockWindow? = null
    var then: (Session) -> Unit = {}

    /** At once, or after the password if there is one. What came last is done then. */
    fun whenOpen(plain: Boolean, act: (Session) -> Unit) {
        session?.let { return act(it) }
        then = act
        fun enter() = then(open(app, plain).also { session = it })
        if (!lock.enabled) return enter()
        (asking ?: LockWindow(app, lock, ::enter).also { asking = it }).present()
    }

    app.onActivate { whenOpen(plain = false) { it.window.present() } }
    app.onCommandLine { cmd ->
        val raw = cmd?.getArguments()?.map { it.toString() }.orEmpty()
        val plain = "--plain" in raw
        val link = raw.firstOrNull { arg -> handledSchemes.any { arg.startsWith(it, ignoreCase = true) } }
        whenOpen(plain) { active ->
            // Login links carry the token in the fragment: never log or print them.
            if (link != null) active.state.follow(link)
            active.window.present()
            if ("--search" in raw) active.window.activateAction("search", null)
        }
        // The second start waits for this. Without it that is until Java clears the command away.
        cmd?.done()
        0
    }
    LinkHandler.register()
    // GLib takes the first word for the program's name and puts it into its warnings. That must never be a link with a login in it.
    // What went wrong in one of its callbacks is thrown only here, and must not keep the process.
    val ended = runCatching { app.run(arrayOf(APP_ID, *args)) }.onFailure { it.printStackTrace() }.getOrDefault(1)
    // Threads of the network and of mpv would keep the process for a while.
    exitProcess(ended)
}

private class Session(val window: ApplicationWindow, val state: AppState)

private fun open(app: Application, plain: Boolean): Session {
    val scope = CoroutineScope(SupervisorJob() + GtkMainDispatcher)
    val state = AppState(scope)
    val look = SystemLook()
    val report = Report()

    val style = StyleManager.getDefault()
    look.dark = style.getDark()
    style.onNotify("dark") { look.dark = style.getDark() }
    look.contrast = style.getHighContrast()
    style.onNotify("high-contrast") { look.contrast = style.getHighContrast() }
    fun syncAccent() {
        val rgba = style.getAccentColorRgba()
        systemColour = Color(rgba.readRed(), rgba.readGreen(), rgba.readBlue())
        report.accent = "${style.getAccentColor()}, ${if (style.getSystemSupportsAccentColors()) "from the system" else "the system has none"}"
    }
    syncAccent()
    style.onNotify("accent-color-rgba") { syncAccent() }

    Settings.getDefault()?.let { settings ->
        fun syncCalm() {
            look.calm = !(settings.getProperty("gtk-enable-animations") as? Boolean ?: true)
        }
        fun syncFont() {
            look.font = parseFontFamily(settings.getProperty("gtk-font-name") as? String)
        }
        // Counted in 1024ths of a dot, of which an inch usually has 96.
        fun syncWords() {
            look.words = ((settings.getProperty("gtk-xft-dpi") as? Int ?: -1).takeIf { it > 0 } ?: USUAL_DPI) / USUAL_DPI.toFloat()
        }
        syncCalm()
        syncFont()
        syncWords()
        settings.onNotify("gtk-enable-animations") { syncCalm() }
        settings.onNotify("gtk-font-name") { syncFont() }
        settings.onNotify("gtk-xft-dpi") { syncWords() }
    }

    val window = ApplicationWindow(app).apply {
        setTitle("Editotsu")
        setDefaultSize(PrefManager.getCustomVal(WINDOW_WIDTH, 1180), PrefManager.getCustomVal(WINDOW_HEIGHT, 780))
        setSizeRequest(360, 300)
    }

    val mainMenu = Menu().apply {
        appendSection(null, Menu().apply {
            append(text(R.string.settings), "app.settings")
            append("Keyboard Shortcuts", "app.shortcuts")
            append("${text(R.string.about)} Editotsu", "app.about")
        })
        appendSection(null, Menu().apply {
            append(text(R.string.copy_report), "app.copy-report")
        })
    }

    lateinit var page: PageWidget
    lateinit var frame: LinuxFrame
    frame = LinuxFrame(state, style, window.getDisplay(), mainMenu) { page.widget.grabFocus() }
    val shape = VideoShape(window) { frame.contentBar.getTopBarHeight() }
    windowSystem = GtkWindows(app, window, shape)
    val linuxApp = LinuxApp(state, look, frame) { items -> frame.showMenu(page.widget, page.pointer, items) }
    page = PageWidget(report, plain, linuxApp, back = { state.leave() })
    frame.setPageWidget(page.widget)

    val toasts = ToastOverlay().apply { setChild(frame.split) }
    window.setContent(toasts)

    window.addBreakpoint(Breakpoint(BreakpointCondition.parse("max-width: 700sp")).apply {
        onApply { frame.narrow(true) }
        onUnapply { frame.narrow(false) }
    })

    window.onNotify("is-active") { page.inFront = window.isActive() }
    window.onNotify("fullscreened") {
        val full = window.isFullscreen()
        if (state.fullScreen != full) state.fullScreen = full
    }

    var lastVideo = false
    var lastFull = false
    page.widget.addTickCallback { _, _ ->
        val onVideo = state.alone
        val full = state.fullScreen
        if (onVideo != lastVideo || full != lastFull) frame.only(alone = onVideo, full = full)
        if (onVideo != lastVideo) {
            lastVideo = onVideo
            // Folding the sidebar takes the keys away from the page.
            page.widget.grabFocus()
        }
        if (full != lastFull) {
            lastFull = full
            if (full != window.isFullscreen()) {
                if (full) window.fullscreen() else window.unfullscreen()
            }
        }
        true
    }

    registerActions(app, window, state, frame, report, toasts)

    window.onCloseRequest {
        val (wide, high) = shape.usual
        if (wide > 0 && high > 0) {
            PrefManager.setCustomVal(WINDOW_WIDTH, wide)
            PrefManager.setCustomVal(WINDOW_HEIGHT, high)
        }
        state.closeAll()
        windowSystem.keepAwake(false)
        page.close()
        scope.cancel()
        false
    }

    window.present()
    page.widget.grabFocus()
    return Session(window, state)
}

private fun registerActions(
    app: Application,
    window: ApplicationWindow,
    state: AppState,
    frame: LinuxFrame,
    report: Report,
    toasts: ToastOverlay,
) {
    fun appAction(name: String, vararg accels: String, run: () -> Unit) {
        val action = SimpleAction(name, null)
        action.onActivate { run() }
        app.addAction(action)
        if (accels.isNotEmpty()) app.setAccelsForAction("app.$name", accels.toList().toTypedArray())
    }
    fun winAction(name: String, vararg accels: String, run: () -> Unit) {
        val action = SimpleAction(name, null)
        action.onActivate { run() }
        window.addAction(action)
        if (accels.isNotEmpty()) app.setAccelsForAction("win.$name", accels.toList().toTypedArray())
    }

    appAction("settings", "<Control>comma") { state.openSettings() }
    appAction("shortcuts", "<Control>question") { showShortcuts(window) }
    appAction("about") { showAbout(window) }
    // A press on a notification.
    appAction(ALERTS) { state.follow("editotsu://alerts"); window.present() }
    appAction("copy-report") {
        window.getClipboard().setText(report.toString())
        toasts.addToast(Toast("Report copied"))
    }

    winAction("close", "<Control>w", "<Control>q") { window.close() }
    winAction("search", "<Control>f") { frame.focusSearch() }
    winAction("panel", "F9") { state.choose(Frame.PANEL) }
    winAction("refresh", "<Control>r") { state.refresh() }
    winAction("back", "<Alt>Left", "<Control>bracketleft") { state.leave() }
    winAction("zoom-in", "<Control>plus", "<Control>equal") { state.zoomBy(1.1f) }
    winAction("zoom-out", "<Control>minus") { state.zoomBy(1 / 1.1f) }
    winAction("zoom-reset", "<Control>0") { state.usualZoom() }
    winAction("edit", "<Control>e") { state.editShown() }
    winAction("fullscreen", "F11") { state.fullScreen = !state.fullScreen }

    repeat(9) { index ->
        winAction("tab-${index + 1}", "<Control>${index + 1}") { state.tabs.getOrNull(index)?.let(state::select) }
    }
}

private fun showAbout(window: ApplicationWindow) {
    AboutDialog().apply {
        setApplicationName("Editotsu")
        setVersion(BuildConfig.VERSION_NAME)
        setApplicationIcon(APP_ID)
        setLicenseType(License.GPL_3_0)
        setWebsite("https://github.com/patrykjaki/editotsu")
        setIssueUrl("https://github.com/patrykjaki/editotsu/issues")
    }.present(window)
}

private fun showShortcuts(window: ApplicationWindow) {
    fun section(title: String, vararg items: Pair<String, String>) = ShortcutsSection<org.gnome.gobject.GObject>(title).apply {
        items.forEach { (label, accel) -> add(ShortcutsItem(label, accel)) }
    }
    val dialog = ShortcutsDialog()
    dialog.add(section(
        "Navigation",
        text(R.string.search) to "<Control>f",
        text(R.string.back) to "<Alt>Left <Control>bracketleft",
        text(R.string.refresh) to "<Control>r",
        "Side Panel" to "F9",
        text(R.string.settings) to "<Control>comma",
    ))
    dialog.add(section(
        "View",
        "Larger Covers" to "<Control>plus",
        "Smaller Covers" to "<Control>minus",
        "Actual Size" to "<Control>0",
        "Full Screen" to "F11",
    ))
    dialog.add(section(
        "Player",
        "Play / Pause" to "space k",
        "Seek Back / Forward" to "Left Right j l",
        "Skip" to "s",
        "Mute" to "m",
        "Playback Speed" to "bracketleft bracketright",
        "Full Screen" to "f",
    ))
    dialog.present(window)
}

/** Strips Pango's trailing size/weight tokens (e.g. `"Adwaita Sans 11"` -> `"Adwaita Sans"`). */
private fun parseFontFamily(pango: String?): String {
    if (pango.isNullOrBlank()) return ""
    val parts = pango.trim().split(Regex("\\s+")).toMutableList()
    if (parts.lastOrNull()?.toDoubleOrNull() != null) parts.removeLast()
    while (parts.size > 1 && parts.last().lowercase() in setOf("bold", "italic", "oblique", "light", "medium", "semibold", "regular", "condensed")) {
        parts.removeLast()
    }
    return parts.joinToString(" ")
}
