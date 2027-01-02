package ani.dantotsu.desktop

import ani.dantotsu.desktop.player.Torrents
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.DesktopMalStore
import ani.dantotsu.settings.AppMode
import ani.dantotsu.settings.saving.internal.BackupParts
import ani.dantotsu.settings.screens.SettingsScreens
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import ani.dantotsu.R
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.openLinkInBrowser
import java.awt.FileDialog
import java.awt.Point
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.File
import kotlin.concurrent.thread

/**
 * Sidebar, search field, back and panel button where the system draws them around the pages: SwiftUI's on a Mac, libadwaita's on
 * Linux. [Feed] tells it what the app knows, and it calls [AppState] for what is pressed. Everything happens on the page's thread.
 */
interface Frame {
    /** Null while nobody is signed in. */
    fun account(account: Account?)

    /** What is unread on [tab]. */
    fun count(tab: Tab, number: Int)
    fun suggest(suggestions: List<Suggestion>)

    /** [selected] is the page that is marked in the sidebar: the place of a [Tab], [ACCOUNT], or -1 for none. */
    fun update(selected: Int, canGoBack: Boolean)

    /** The page's own panel at the right; null where it has none. */
    fun panel(of: PanelOf?)

    /** Light, dark or the system's choice, one of [Look]'s. */
    fun appearance(mode: Int)
    fun tint(colours: ColorScheme)
    fun focusSearch()

    /** What the sidebar lists, from top to bottom. */
    fun tabs(tabs: List<Tab>)

    /** Live Incognito / Rescue / Offline state for the system sidebar's avatar badge and mode tiles. */
    fun modes(incognito: Boolean, rescue: Boolean = false, offline: Boolean) {}

    /** Localized labels for the account tray inside the system sidebar. */
    fun trayLabels(incognito: String, rescue: String = "", offline: String, profile: String, signOut: String) {}

    /** What one is watching, under its heading, for the menu of the app's icon. Empty for nobody and nothing. */
    fun continuing(row: HomeRow) {}

    /** How far the downloads are, from 0 to 1, and 0 while that isn't known. Null when there are none. */
    fun downloading(part: Float?) {}

    /** Closes the account tray if open (e.g. when the page beside the sidebar is clicked or Escape is pressed). */
    fun closeTray() {}

    companion object {
        const val ACCOUNT = -2
        const val PANEL = -3
        const val SETTINGS = -4

        /** Where the sidebar itself is changed. */
        const val EDIT = -5
        const val TOGGLE_INCOGNITO = -6
        const val TOGGLE_OFFLINE = -7
        const val SIGN_OUT = -8
        const val TOGGLE_RESCUE = -9
    }
}

/** Null where the app draws everything itself. */
val LocalFrame = staticCompositionLocalOf<Frame?> { null }

/** A press in the frame, by the place of a [Tab] or one of [Frame]'s numbers. */
fun AppState.choose(chosen: Int) {
    accountTrayOpen = false
    when {
        chosen == Frame.PANEL -> togglePanel()
        chosen == Frame.SETTINGS -> openSettings()
        chosen == Frame.EDIT -> openSettings(Part.HOME)
        chosen == Frame.TOGGLE_INCOGNITO -> toggleMode(AppMode.INCOGNITO)
        chosen == Frame.TOGGLE_RESCUE -> toggleMode(AppMode.RESCUE)
        chosen == Frame.TOGGLE_OFFLINE -> toggleMode(AppMode.OFFLINE)
        chosen == Frame.SIGN_OUT -> confirmingSignOut = true
        chosen != Frame.ACCOUNT -> select(Tab.entries[chosen])
        account == null -> signIn()
        else -> openOwnProfile()
    }
}

/** Keeps the [frame] up to date with the app. */
@Composable
fun Feed(state: AppState, frame: Frame?) {
    LaunchedEffect(frame) {
        frame?.trayLabels(text(R.string.tile_incognito), text(R.string.tile_rescue), text(R.string.tile_offline), text(R.string.profile), text(R.string.logout))
    }
    LaunchedEffect(frame, state.tabs) { frame?.tabs(state.tabs) }
    LaunchedEffect(frame, state.account) { frame?.account(state.account) }
    LaunchedEffect(frame, state.incognito, state.rescueMode, state.offlineMode) { frame?.modes(state.incognito, state.rescueMode, state.offlineMode) }
    LaunchedEffect(frame, state.shownUnread) { frame?.count(Tab.ALERTS, state.shownUnread) }
    val continuing = state.continuing
    LaunchedEffect(frame, continuing) { continuing?.let { frame?.continuing(it) } }
    LaunchedEffect(frame, state.downloading) { frame?.downloading(state.downloading) }
    LaunchedEffect(frame, state.suggestions) { frame?.suggest(state.suggestions) }
    LaunchedEffect(frame, state.tab, state.opened.isEmpty(), state.onOwnProfile, state.inSettings) {
        val marked = when {
            state.onOwnProfile -> Frame.ACCOUNT
            state.tab == Tab.SEARCH || state.inSettings -> -1
            else -> state.tab.ordinal
        }
        frame?.update(marked, canGoBack = state.opened.isNotEmpty())
    }
    val panel = state.panelHere
    LaunchedEffect(frame, panel) { frame?.panel(panel) }
    LaunchedEffect(frame, state.look.mode) { frame?.appearance(state.look.mode) }
    val colours = MaterialTheme.colorScheme
    LaunchedEffect(frame, colours) { frame?.tint(colours) }
}

/** To the page itself: stories and the preview would stay over it. */
private fun AppState.goTo(tab: Tab) {
    closeStories()
    preview = null
    select(tab)
}

/** With AniList's number of a title at its end. */
internal const val TITLE_LINK = "editotsu://title/"

/** What a link leads to that the system gave to the app. The one of a sign-in carries the login, so it is never written anywhere. */
fun AppState.follow(link: String) {
    if (link.startsWith("editotsu://anilist")) signedIn(link)
    // From a notification.
    else if (link.trimEnd('/') == "editotsu://alerts") goTo(Tab.ALERTS)
    else if (link.startsWith("editotsu://mal", ignoreCase = true) || link.startsWith("dantotsu://mal", ignoreCase = true)) signedInMal(link)
    // From the menu of the app's icon. What is played or read ends first: a page over it would leave it running.
    else if (link.startsWith(TITLE_LINK)) link.removePrefix(TITLE_LINK).trimEnd('/').toIntOrNull()?.takeIf { it > 0 }?.let {
        goTo(tab)
        openTitle(it, "link $it")
    }
    // Started a second time without a link, the window only comes to the front.
    else if (link.isNotEmpty()) repositoryIn(link)?.let {
        offeredRepository = it
        openSettings(Part.EXTENSIONS)
    }
}

/** Away from the topmost thing: a list of suggestions, a panel over the page, the page itself. False when there was none. */
fun AppState.leave(): Boolean {
    if (viewingStories != null) { closeStories(); return true }
    if (confirmingSignOut) { confirmingSignOut = false; return true }
    if (accountTrayOpen) { accountTrayOpen = false; return true }
    if (songPlayer.expanded) { songPlayer.expanded = false; return true }
    return stopSuggesting() || panel.leave() || back()
}

private val arrows = mapOf(
    Key.DirectionLeft to FocusDirection.Left, Key.DirectionRight to FocusDirection.Right,
    Key.DirectionUp to FocusDirection.Up, Key.DirectionDown to FocusDirection.Down,
)

/** What nothing on the page wanted: the arrows go from cover to cover. */
fun FocusManager.step(event: KeyEvent): Boolean {
    val way = arrows[event.key]
    return way != null && !event.isAltPressed && event.type == KeyEventType.KeyDown && moveFocus(way).also { if (it) goesByKeys = true }
}

fun AppState.editShown(): Boolean {
    val title = opened.lastOrNull() as? Opened.Title ?: return false
    if (account == null) return false
    edit(title.media)
    return true
}

/** What can be done with the account: name, Apple's name of the symbol, and what it does. */
fun AppState.accountActions(): List<Triple<String, String, () -> Unit>> {
    val name = account?.name ?: return emptyList()
    return listOf(
        Triple(text(R.string.profile), "person.crop.circle") { openOwnProfile() },
        Triple(text(R.string.view_on_anilist), "safari") { openLinkInBrowser("https://anilist.co/user/$name") },
        Triple(text(R.string.logout), "rectangle.portrait.and.arrow.right") { signOut() },
    )
}

/** What is playing right now, for OS media controls (Linux MPRIS, macOS Now Playing, Windows SMTC). */
data class MediaNow(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artwork: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val rate: Double = 1.0,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
)

/** What OS media keys and panels can ask the player to do. */
class MediaControls(
    val play: () -> Unit,
    val pause: () -> Unit,
    val playPause: () -> Unit,
    val stop: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val seekTo: (Long) -> Unit,
    val seekBy: (Long) -> Unit,
)

/** What pages need from the window system they are in. */
interface WindowSystem {
    fun copy(words: String)

    /** Files whose names end with one of [endings], chosen by the person; empty when they changed their mind. */
    suspend fun chooseFiles(vararg endings: String): List<File>

    /** Where the person wants a file, called [name] unless they say otherwise; null when they changed their mind. */
    suspend fun saveFile(name: String): File?

    /** A folder chosen by the person; null when they changed their mind. */
    suspend fun chooseFolder(initial: File? = null): File? = null

    /** Whether a window can be kept above all others. */
    val floats: Boolean get() = true

    /** For a mouse that is in the way. */
    val noPointer: PointerIcon

    /** Keeps the screen on while something plays. */
    fun keepAwake(on: Boolean)

    /** The window takes the shape of a video, [wide] times as wide as high, and its own again with 0. */
    fun videoShape(wide: Double) = Unit

    /** True while the window has the video's shape, so that there is nothing to scale. */
    val fitsVideo: Boolean get() = false

    /** Asks the person whether the app may show notifications, where the system wants that. */
    fun requestAlerts(): Boolean = !System.getProperty("os.name").startsWith("Mac")
    /** Shows a system notification. */
    fun notify(id: String, title: String, body: String) = Unit

    /** Tells the OS what is playing, or null when playback stops. */
    fun mediaSession(now: MediaNow?, controls: MediaControls? = null) = Unit

    /** Tells the OS that the playback position jumped (seeked). */
    fun mediaSeeked(positionMs: Long) = Unit
}

/** Java's own windows, for everything but Linux. */
private object JavasWindows : WindowSystem {
    override fun copy(words: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(words), null)

    override suspend fun chooseFiles(vararg endings: String): List<File> = FileDialog(null as java.awt.Frame?, "", FileDialog.LOAD).apply {
        isMultipleMode = true
        setFilenameFilter { _, name -> endings.any { name.endsWith(it, ignoreCase = true) } }
        isVisible = true
    }.files.toList()

    override suspend fun saveFile(name: String): File? = FileDialog(null as java.awt.Frame?, "", FileDialog.SAVE).apply {
        file = name
        isVisible = true
    }.files.firstOrNull()

    override suspend fun chooseFolder(initial: File?): File? {
        if (System.getProperty("os.name").startsWith("Mac")) {
            val before = System.getProperty("apple.awt.fileDialogForDirectories")
            System.setProperty("apple.awt.fileDialogForDirectories", "true")
            return try {
                FileDialog(null as java.awt.Frame?, "", FileDialog.LOAD).apply {
                    initial?.takeIf { it.isDirectory }?.let { directory = it.absolutePath }
                    isVisible = true
                }.files.firstOrNull()?.takeIf { it.isDirectory }
            } finally {
                if (before == null) System.clearProperty("apple.awt.fileDialogForDirectories")
                else System.setProperty("apple.awt.fileDialogForDirectories", before)
            }
        }
        return javax.swing.JFileChooser(initial?.takeIf { it.isDirectory }).apply {
            fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }.let { chooser ->
            if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) chooser.selectedFile?.takeIf { it.isDirectory } else null
        }
    }

    override val noPointer by lazy { PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "none")) }
    override fun keepAwake(on: Boolean) = Windows.keepAwake(on)
}

var windowSystem: WindowSystem = JavasWindows

/** Platform-native secret store (macOS Keychain) for login tokens; null falls back to PrefManager. */
interface SecretStore {
    fun get(key: String): String?
    fun set(key: String, value: String): Boolean
    fun delete(key: String)
}

var secretStore: SecretStore? = null

/** Before the first page: the app's folder, its settings, and in the background the extensions. */
fun startApp(folder: File = dataFolder()) {
    // The page is drawn together with each step of the window while it is resized. Without this it comes a few steps later: what
    // is cut off at the side then is still there, and a bigger window has an empty edge. Read once, before the first window.
    listOf("macos.metal", "windows.direct3D").forEach { System.setProperty("skiko.rendering.${it}SynchronousLiveResize", "true") }
    folder.onlyForMe()
    AndroidLayer.start(folder)
    DesktopMalStore.install(
        hasStore = { secretStore != null },
        get = { secretStore?.get(it) },
        set = { key, value -> secretStore?.set(key, value) == true },
        delete = { secretStore?.delete(it) },
    )
    SettingsScreens.all = listOf(LooksScreen, DataHere, SourcesHere, TrackingHere) + SettingsScreens.all
    // Windows lie beside each other here: a click into another one doesn't mean that nobody watches anymore.
    if (!PrefManager.contains(PrefName.FocusPause)) PrefManager.setVal(PrefName.FocusPause, false)
    BackupParts.logins = { Anilist.token?.takeIf { it.isNotEmpty() }?.let { mapOf(PrefName.AnilistToken.name to it) }.orEmpty() }
    Backups.start(folder)
    // In the background: the window doesn't wait for them.
    thread(name = "extensions", isDaemon = true) {
        Extensions.start(folder.resolve("extensions"))
        ExtensionStores.refresh()
    }
    thread(name = "torrents", isDaemon = true) { Torrents.start() }
}

/** Where each system keeps what an app remembers. */
internal fun dataFolder(): File {
    val home = File(System.getProperty("user.home"))
    val system = System.getProperty("os.name")
    return when {
        system.startsWith("Mac") -> home.resolve("Library/Application Support")
        system.startsWith("Windows") -> System.getenv("APPDATA")?.let(::File) ?: home
        else -> System.getenv("XDG_DATA_HOME")?.let(::File) ?: home.resolve(".local/share")
    }.resolve("Editotsu")
}

/** The folder holds the login: other users of the computer can't look inside. */
private fun File.onlyForMe() {
    mkdirs()
    // Windows keeps the folder of each user from the others by itself.
    if (Windows.here) return
    setReadable(false, false); setWritable(false, false); setExecutable(false, false)
    setReadable(true, true); setWritable(true, true); setExecutable(true, true)
}
