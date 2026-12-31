package ani.dantotsu.desktop

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import ani.dantotsu.extensions.AndroidLayer
import java.io.File
import java.awt.Dimension

fun main() {
    // Dark window parts with the dark theme. Read once, before the first window.
    System.setProperty("apple.awt.application.appearance", "system")
    AndroidLayer.start(dataFolder())
    application { Editotsu() }
}

/** One key per page, in the order of the sidebar. */
private val numbers = listOf(Key.One, Key.Two, Key.Three)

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

@Composable
private fun ApplicationScope.Editotsu() {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(scope) }
    val calm = remember { MacChrome.wantsLessMotion() }
    var chrome by remember { mutableStateOf<MacChrome?>(null) }
    Window(
        onCloseRequest = ::exitApplication,
        state = rememberWindowState(size = DpSize(1180.dp, 780.dp)),
        title = "Editotsu",
        onPreviewKeyEvent = { event ->
            val shortcut = when {
                event.key == Key.Escape -> state::back
                !event.isMetaPressed -> null
                else -> when (event.key) {
                    Key.LeftBracket -> state::back
                    in numbers -> fun(): Boolean { state.select(Tab.entries[numbers.indexOf(event.key)]); return true }
                    Key.F -> fun(): Boolean { chrome?.focusSearch() ?: state.select(Tab.SEARCH); return true }
                    else -> null
                }
            }
            event.type == KeyEventType.KeyDown && shortcut?.invoke() == true
        },
    ) {
        remember(window) {
            window.minimumSize = Dimension(640, 480)
            // The page reaches up under the window buttons, as in Apple's own apps. Other systems ignore these.
            listOf("fullWindowContent", "transparentTitleBar").forEach { window.rootPane.putClientProperty("apple.awt.$it", true) }
            window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
        }
        // The window has to be on screen before macOS can add to it.
        LaunchedEffect(window) {
            chrome = MacChrome.attach(
                title = window.title,
                items = Tab.entries.filter { it != Tab.SEARCH }.map { text(it.label) to it.symbol },
                sidebarWidth = SIDEBAR_WIDTH.value.toDouble(),
                backX = PAGE_START.value.toDouble(),
                onSelect = { state.select(Tab.entries[it]) },
                onBack = { state.back() },
                onSearch = { state.searchAnywhere(it) },
            )
        }
        LaunchedEffect(chrome, state.tab, state.opened.isEmpty()) {
            chrome?.update(if (state.tab == Tab.SEARCH) -1 else state.tab.ordinal, canGoBack = state.opened.isNotEmpty())
        }
        EditotsuTheme(mac = chrome != null) {
            val primary = MaterialTheme.colorScheme.primary
            val surface = MaterialTheme.colorScheme.surface
            LaunchedEffect(chrome, primary, surface) {
                chrome?.tint(primary.toArgb(), surface.toArgb())
                // What shows at the edges for a moment while the window is made larger.
                val behind = java.awt.Color(surface.toArgb())
                listOf(window, window.rootPane, window.layeredPane, window.contentPane).forEach { it.background = behind }
            }
            CompositionLocalProvider(LocalCalm provides calm) { App(state, systemSidebar = chrome != null) }
        }
    }
}
