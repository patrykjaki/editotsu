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
            Entry(text(R.string.theme_versions_open), "arrow.up.forward.square", open),
            state?.takeIf { canAdvance(mine, media) }?.let { Entry(if (media.manga != null) text(R.string.mark_read) + " +1" else text(R.string.mark_watched) + " +1", "plus.circle") { it.advance(media) } },
            state?.let { Entry(if (mine.status == null) text(R.string.add_list) else text(R.string.cover_hold_edit), "square.and.pencil") { it.edit(media) } },
            state?.let { Entry(if (mine.favourite) text(R.string.theme_favourite_remove) else text(R.string.add_fav), if (mine.favourite) "heart.slash" else "heart") { it.toggleFavourite(media) } },
            media.shareLink?.let { Entry(text(R.string.view_on_anilist), "safari") { browser.openUri(it) } },
            media.shareLink?.let { Entry(text(R.string.repo_copy_link), "link") { copy(it) } },
            Entry(text(R.string.cover_hold_copy), "doc.on.doc") { copy(media.userPreferredName) },
        )
    }, content = content)
}

/** For people, studios and posts: what has a [link] and maybe a [name]. */
@Composable
fun LinkMenu(name: String?, link: String, open: (() -> Unit)?, content: @Composable () -> Unit) {
    val browser = LocalUriHandler.current
    ContextMenuArea({
        listOfNotNull(
            open?.let { Entry(text(R.string.theme_versions_open), "arrow.up.forward.square", it) },
            Entry(text(R.string.view_on_anilist), "safari") { browser.openUri(link) },
            Entry(text(R.string.repo_copy_link), "link") { copy(link) },
            name?.let { Entry("Copy Name", "doc.on.doc") { copy(it) } },
        )
    }, content = content)
}

private fun copy(words: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(words), null)
