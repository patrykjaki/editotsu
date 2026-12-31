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
    val state = LocalApp.current?.takeIf { it.account != null }
    ContextMenuArea({
        val mine = state?.mine?.get(media.id) ?: Mine(media)
        listOfNotNull(
            Entry("Open", "arrow.up.forward.square", open),
            state?.takeIf { canAdvance(mine, media) }?.let { Entry(if (media.manga != null) "Mark Next Chapter Read" else "Mark Next Episode Watched", "plus.circle") { it.advance(media) } },
            state?.let { Entry(if (mine.status == null) text(R.string.add_list) else "Edit List Entry", "square.and.pencil") { it.edit(media) } },
            state?.let { Entry(if (mine.favourite) "Remove from Favourites" else "Add to Favourites", if (mine.favourite) "heart.slash" else "heart") { it.toggleFavourite(media) } },
            media.shareLink?.let { Entry(text(R.string.view_on_anilist), "safari") { browser.openUri(it) } },
            media.shareLink?.let { Entry("Copy Link", "link") { copy(it) } },
            Entry("Copy Title", "doc.on.doc") { copy(media.userPreferredName) },
        )
    }, content = content)
}

/** For people, studios and posts: what has a [link] and maybe a [name]. */
@Composable
fun LinkMenu(name: String?, link: String, open: (() -> Unit)?, content: @Composable () -> Unit) {
    val browser = LocalUriHandler.current
    ContextMenuArea({
        listOfNotNull(
            open?.let { Entry("Open", "arrow.up.forward.square", it) },
            Entry(text(R.string.view_on_anilist), "safari") { browser.openUri(link) },
            Entry("Copy Link", "link") { copy(link) },
            name?.let { Entry("Copy Name", "doc.on.doc") { copy(it) } },
        )
    }, content = content)
}

private fun copy(words: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(words), null)
