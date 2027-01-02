package ani.dantotsu.desktop

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.text.TextContextMenu
import androidx.compose.foundation.text.TextContextMenuArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLocalization
import androidx.compose.ui.platform.LocalUriHandler
import ani.dantotsu.R
import ani.dantotsu.media.Media

/** [symbol] is the name of the icon among Apple's symbols. */
internal class MenuEntry(label: String, val symbol: String, enabled: Boolean = true, onClick: () -> Unit) : ContextMenuItem(label, enabled, onClick)

/** Right-click menus, also those of selected text, as the system draws them: [show] gets name, Apple's name of the icon, and what it does. */
class SystemMenus(private val show: (List<Triple<String, String, () -> Unit>>) -> Unit) : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val open = state.status is ContextMenuState.Status.Open
        LaunchedEffect(open) {
            if (!open) return@LaunchedEffect
            show(items().map { Triple(it.label, (it as? MenuEntry)?.symbol.orEmpty(), it.onClick) })
            state.status = ContextMenuState.Status.Closed
        }
    }
}

/** The same menus where the app draws them itself, as Windows 11 does. */
internal object FluentMenus : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val open = state.status as? ContextMenuState.Status.Open ?: return
        val close = { state.status = ContextMenuState.Status.Closed }
        // As they were when it opened. They would change under the mouse.
        val entries = remember(open) { items() }
        if (entries.isEmpty()) return SideEffect(close)
        var at by remember(open) { mutableStateOf<Offset?>(null) }
        // The menu stays where it opened, also if what was pressed moves or grows.
        Spacer(Modifier.onPlaced { if (at == null) at = it.parentLayoutCoordinates?.localToWindow(open.rect.center) })
        at?.let { FluentMenuAt(it, entries, close) }
    }
}

/** The menu of fields and of selected text, with icons. Its words are Compose's own, which has them in every language. */
@OptIn(ExperimentalFoundationApi::class)
internal object FluentTextMenu : TextContextMenu {
    @Composable
    override fun Area(textManager: TextContextMenu.TextManager, state: ContextMenuState, content: @Composable () -> Unit) {
        val words = LocalLocalization.current
        fun TextContextMenu.Action.named(name: String, symbol: String) = MenuEntry(name, symbol, enabled, execute)
        TextContextMenuArea(textManager, {
            listOfNotNull(
                textManager.cut?.named(words.cut, "scissors"), textManager.copy?.named(words.copy, "doc.on.doc"),
                textManager.paste?.named(words.paste, "doc.on.clipboard"), textManager.selectAll?.named(words.selectAll, "selection.pin.in.out"),
            )
        }, state, content)
    }
}

@Composable
fun TitleMenu(media: Media, open: () -> Unit, content: @Composable () -> Unit) {
    val browser = LocalUriHandler.current
    val state = LocalApp.current?.takeIf { it.account != null }
    ContextMenuArea({
        val mine = state?.mine?.get(media.id) ?: Mine(media)
        listOfNotNull(
            MenuEntry(text(R.string.theme_versions_open), "arrow.up.forward.square", onClick = open),
            state?.takeIf { canAdvance(mine, media) }?.let { MenuEntry(if (media.manga != null) text(R.string.mark_read) + " +1" else text(R.string.mark_watched) + " +1", "plus.circle") { it.advance(media) } },
            state?.let { MenuEntry(if (mine.status == null) text(R.string.add_list) else text(R.string.cover_hold_edit), "square.and.pencil") { it.edit(media) } },
            state?.let { MenuEntry(if (mine.favourite) text(R.string.theme_favourite_remove) else text(R.string.add_fav), if (mine.favourite) "heart.slash" else "heart") { it.toggleFavourite(media) } },
            media.shareLink?.let { MenuEntry(text(R.string.view_on_anilist), "safari") { browser.openUri(it) } },
            media.shareLink?.let { MenuEntry(text(R.string.repo_copy_link), "link") { windowSystem.copy(it) } },
            MenuEntry(text(R.string.cover_hold_copy), "doc.on.doc") { windowSystem.copy(media.userPreferredName) },
        )
    }, content = content)
}

/** A page in the sidebar: to another place, out of it, or to where all of them are arranged. */
@Composable
fun TabMenu(tab: Tab, state: AppState, content: @Composable () -> Unit) = ActionMenu({ state.tabActions(tab) }, content)

/** Any list of things to do: name, Apple's name of the icon, and what it does. */
@Composable
fun ActionMenu(actions: () -> List<Triple<String, String, () -> Unit>>, content: @Composable () -> Unit) =
    ContextMenuArea({ actions().map { (name, symbol, act) -> MenuEntry(name, symbol, onClick = act) } }, content = content)

fun AppState.tabActions(tab: Tab): List<Triple<String, String, () -> Unit>> {
    val at = tabs.indexOf(tab)
    fun place(to: Int) = { arrange(tabs.toMutableList().apply { add(to, removeAt(at)) }) }
    return listOfNotNull(
        if (at > 0) Triple(text(R.string.row_move_up), "arrow.up", place(at - 1)) else null,
        if (at in 0..<tabs.lastIndex) Triple(text(R.string.row_move_down), "arrow.down", place(at + 1)) else null,
        if (tab != Tab.HOME) Triple(text(R.string.remove), "minus.circle") { arrange(tabs - tab) } else null,
        Triple(text(R.string.edit), "slider.horizontal.3") { choose(Frame.EDIT) },
    )
}

/** For people, studios and posts: what has a [link] and maybe a [name]. */
@Composable
fun LinkMenu(name: String?, link: String, open: (() -> Unit)?, content: @Composable () -> Unit) {
    val browser = LocalUriHandler.current
    ContextMenuArea({
        listOfNotNull(
            open?.let { MenuEntry(text(R.string.theme_versions_open), "arrow.up.forward.square", onClick = it) },
            MenuEntry(text(R.string.view_on_anilist), "safari") { browser.openUri(link) },
            MenuEntry(text(R.string.repo_copy_link), "link") { windowSystem.copy(link) },
            name?.let { MenuEntry("Copy Name", "doc.on.doc") { windowSystem.copy(it) } },
        )
    }, content = content)
}
