@file:OptIn(InternalComposeUiApi::class, ExperimentalTextApi::class)

package ani.dantotsu.linux

import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.LocalSystemTheme
import androidx.compose.ui.SystemTheme
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.App
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.EditotsuTheme
import ani.dantotsu.desktop.Feed
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.LocalCalm
import ani.dantotsu.desktop.LocalFrame
import ani.dantotsu.desktop.LocalHeaderAbove
import ani.dantotsu.desktop.Look
import ani.dantotsu.desktop.SystemMenus
import ani.dantotsu.desktop.leave
import ani.dantotsu.desktop.pageKey
import ani.dantotsu.desktop.previewKey
import ani.dantotsu.desktop.step
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.CurrentReaderSettings
import org.jetbrains.skia.FontMgr

/** What GNOME's settings say about how apps look. */
class SystemLook {
    var dark by mutableStateOf(false)
    var calm by mutableStateOf(false)
    var font by mutableStateOf("")

    /** How much larger words are than usual. */
    var words by mutableFloatStateOf(1f)
    var contrast by mutableStateOf(false)
    var plasma: Plasma? = null
}

/** One entry of a right-click menu: its name, Apple's name of an icon that isn't used here, and what it does. */
typealias MenuItems = List<Triple<String, String, () -> Unit>>

/** The whole app as one page, for the window to put its sidebar and header bar around. */
class LinuxApp(private val state: AppState, private val look: SystemLook, private val frame: Frame?, private val menu: (MenuItems) -> Unit) {
    private var focus: FocusManager? = null

    /** Before anything on the page hears of a key. */
    fun before(event: KeyEvent) = state.pageKey(event)

    /** The video, pages that are turned or snap into place, and those that are zoomed. Only a plain strip just scrolls. */
    val fingersTurn get() = state.onVideo || state.novel?.isPaged == true ||
        state.reading?.let { it.settings.layout != CurrentReaderSettings.Layouts.CONTINUOUS || !it.isVertical || it.zoom.isOn } == true

    val onVideo get() = state.onVideo

    /** To the right goes on in a video. A novel's page goes along with the finger, so there it goes back. */
    val fingerTurns get() = if (state.onVideo) 1f else if (state.novel?.isPaged == true) -1f else 0f

    /** What nothing on the page wanted. */
    fun after(event: KeyEvent): Boolean {
        val down = event.type == KeyEventType.KeyDown
        if (down && (event.key == Key.Escape || event.key == Key.DirectionLeft && event.isAltPressed)) return state.leave()
        return state.previewKey(event) || focus?.step(event) == true
    }

    @Composable
    fun Content() = CompositionLocalProvider(LocalSystemTheme provides if (look.dark) SystemTheme.Dark else SystemTheme.Light) {
        val font = remember(look.font) { family(look.font) }
        EditotsuTheme(state.look, mac = false, fluent = false, gtkFont = font, taste = state.taste) {
            val plasma = look.plasma?.colours?.takeIf { state.look.theme == Look.SYSTEM && !state.look.black && it.dark == (MaterialTheme.colorScheme.surface.luminance() < 0.5f) }
            MaterialTheme(MaterialTheme.colorScheme.let { plasma?.on(it) ?: it }.let { if (look.contrast) it.stronger() else it }) {
                focus = LocalFocusManager.current
                Feed(state, frame)
                CompositionLocalProvider(
                    LocalFrame provides frame, LocalHeaderAbove provides true, LocalCalm provides (look.calm || state.taste.time == 0f), LocalIndication provides Shade,
                    LocalUriHandler provides InBrowser, LocalContextMenuRepresentation provides remember { SystemMenus(menu) },
                    LocalDensity provides Density(LocalDensity.current.density, look.words),
                ) { Gestures(state) { App(state, systemSidebar = true) } }
            }
        }
    }

    /** For GNOME's high contrast: no pale words, and lines that can be seen around everything. */
    private fun ColorScheme.stronger() = copy(onSurfaceVariant = onSurface, outline = onSurface, outlineVariant = onSurface.copy(alpha = 0.6f))

    private fun family(name: String) =
        if (name.isEmpty() || FontMgr.default.matchFamily(name).count() == 0) FontFamily.Default
        else FontFamily(SystemFont(name, FontWeight.Normal), SystemFont(name, FontWeight.SemiBold), SystemFont(name, FontWeight.Bold))

    private object InBrowser : UriHandler {
        override fun openUri(uri: String) = openLinkInBrowser(uri)
    }
}
