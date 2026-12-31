package ani.dantotsu.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalUriHandler
import ani.dantotsu.R
import ani.dantotsu.media.Media
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** [symbol] is the name of the icon among Apple's symbols. */
private class Entry(label: String, val symbol: String, onClick: () -> Unit) : ContextMenuItem(label, onClick)

/** Right-click menus, also those of selected text, as macOS draws them. */
class MacMenus(private val chrome: MacChrome) : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val open = state.status is ContextMenuState.Status.Open
        LaunchedEffect(open) {
            if (!open) return@LaunchedEffect
            chrome.menu(items().map { Triple(it.label, (it as? Entry)?.symbol.orEmpty(), it.onClick) })
            state.status = ContextMenuState.Status.Closed
        }
    }
}

@Composable
fun TitleMenu(media: Media, open: () -> Unit, content: @Composable () -> Unit) {
    val browser = LocalUriHandler.current
    ContextMenuArea({
        listOfNotNull(
            Entry("Open", "arrow.up.forward.square", open),
            media.shareLink?.let { Entry(text(R.string.view_on_anilist), "safari") { browser.openUri(it) } },
            media.shareLink?.let { Entry("Copy Link", "link") { copy(it) } },
            Entry("Copy Title", "doc.on.doc") { copy(media.userPreferredName) },
        )
    }, content = content)
}

private fun copy(words: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(words), null)
