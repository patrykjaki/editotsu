package ani.dantotsu.linux

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import ani.dantotsu.R
import ani.dantotsu.desktop.Account
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.Look
import ani.dantotsu.desktop.PanelOf
import ani.dantotsu.desktop.Suggestion
import ani.dantotsu.desktop.Tab
import ani.dantotsu.desktop.accountActions
import ani.dantotsu.desktop.tabActions
import ani.dantotsu.desktop.choose
import ani.dantotsu.desktop.leave
import ani.dantotsu.desktop.text
import kotlin.math.roundToInt
import org.gnome.adw.ColorScheme as AdwColorScheme
import org.gnome.adw.HeaderBar
import org.gnome.adw.NavigationPage
import org.gnome.adw.NavigationSplitView
import org.gnome.adw.StyleManager
import org.gnome.adw.ToolbarView
import org.gnome.gdk.Display
import org.gnome.gdk.Rectangle
import org.gnome.gio.Menu
import org.gnome.gio.SimpleAction
import org.gnome.gio.SimpleActionGroup
import org.gnome.glib.GLib
import org.gnome.gtk.Align
import org.gnome.gtk.Box
import org.gnome.gtk.Button
import org.gnome.gtk.CssProvider
import org.gnome.gtk.EventControllerFocus
import org.gnome.gtk.EventControllerKey
import org.gnome.gtk.GestureClick
import org.gnome.gtk.Gtk
import org.gnome.gtk.Image
import org.gnome.gtk.Label
import org.gnome.gtk.ListBox
import org.gnome.gtk.MenuButton
import org.gnome.gtk.Orientation
import org.gnome.gtk.PolicyType
import org.gnome.gtk.Popover
import org.gnome.gtk.PopoverMenu
import org.gnome.gtk.PropagationPhase
import org.gnome.gtk.ScrolledWindow
import org.gnome.gtk.SearchEntry
import org.gnome.gtk.SelectionMode
import org.gnome.gtk.Widget
import org.gnome.pango.EllipsizeMode

/** Android drawable names for the sidebar tabs, matching [ani.dantotsu.desktop.Icons]. */
private fun Tab.drawable(): String = when (this) {
    Tab.HOME -> "ic_round_home_24"
    Tab.ANIME -> "ic_round_movie_filter_24"
    Tab.MANGA -> "ic_round_import_contacts_24"
    Tab.CALENDAR -> "ic_round_calendar_today_24"
    Tab.ANIME_LIST -> "ic_round_playlist_play_24"
    Tab.MANGA_LIST -> "ic_round_view_list_24"
    Tab.FEED -> "ic_round_comment_24"
    Tab.ALERTS -> "ic_round_notifications_24"
    Tab.SEARCH -> "ic_round_search_24"
}

/** GTK's numbers of the keys. */
private const val KEY_UP = 0xFF52
private const val KEY_DOWN = 0xFF54
private const val KEY_ESCAPE = 0xFF1B

private val extraIcons = listOf("ic_round_edit_note_24", "ic_round_tune_24", "ic_round_search_24")

/**
 * Libadwaita chrome around the Compose page: sidebar with search, tabs and account; content header bar with back and panel
 * buttons; CSS theme variables; and right-click popovers.
 */
class LinuxFrame(
    private val state: AppState,
    private val style: StyleManager,
    display: Display,
    mainMenu: Menu,
    private val focusPage: () -> Unit,
) : Frame {
    private val css = CssProvider()
    private var tabs = emptyList<Tab>()
    private val badges = mutableMapOf<Tab, Label>()
    private var shownSuggestions: List<Suggestion> = emptyList()
    private var shownWords: String? = null
    private val covers = SmallCovers()
    private var activePopover: PopoverMenu? = null

    val split = NavigationSplitView().apply {
        setMinSidebarWidth(220.0)
        setMaxSidebarWidth(280.0)
    }

    val contentBar = ToolbarView()
    private val header = HeaderBar().apply { setShowTitle(false) }
    private val goBack = Button.fromIconName("go-previous-symbolic").apply {
        setTooltipText(text(R.string.back))
        setVisible(false)
        onClicked { state.leave() }
    }
    private val panelButton = Button.fromIconName("sidebar-show-right-symbolic").apply {
        setTooltipText(text(R.string.filter))
        setVisible(false)
        onClicked { state.choose(Frame.PANEL) }
    }

    private val search = SearchEntry().apply {
        setPlaceholderText(text(R.string.search))
        setHexpand(true)
        setMarginStart(10)
        setMarginEnd(10)
        setMarginTop(4)
        setMarginBottom(6)
    }
    private val suggestionList = ListBox().apply {
        setSelectionMode(SelectionMode.SINGLE)
        addCssClass("navigation-sidebar")
    }
    private val suggestionsPopover = Popover().apply {
        setParent(search)
        setAutohide(false)
        setHasArrow(false)
        setCanFocus(false)
        setFocusable(false)
        setSizeRequest(240, -1)
        setChild(ScrolledWindow().apply {
            setPolicy(PolicyType.NEVER, PolicyType.AUTOMATIC)
            setPropagateNaturalHeight(true)
            setMaxContentHeight(420)
            setChild(suggestionList)
        })
    }

    private val rows = ListBox().apply {
        setSelectionMode(SelectionMode.SINGLE)
        addCssClass("navigation-sidebar")
    }

    private lateinit var pulledRows: PulledRows

    private val account = AccountTray(state) {
        split.setShowContent(true)
        focusPage()
    }

    init {
        OwnIcons.add(display, Tab.entries.map { it.drawable() } + extraIcons + AccountTray.icons)
        Gtk.styleContextAddProviderForDisplay(display, css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)

        buildSidebar(mainMenu)
        buildContentHeader()
        wireSearch()
        wireAccountMenu()
    }

    fun setPageWidget(widget: Widget) {
        contentBar.setContent(widget)
    }

    fun setTopBarsRevealed(revealed: Boolean) {
        contentBar.setRevealTopBars(revealed)
    }

    /** Shows a GTK context menu at [at] (in widget logical coordinates) anchored to [anchor]. */
    fun showMenu(anchor: Widget, at: Offset, items: MenuItems) {
        if (items.isEmpty()) return
        activePopover?.popdown()
        activePopover?.unparent()
        val group = SimpleActionGroup()
        val menu = Menu()
        items.forEachIndexed { index, (label, _, act) ->
            val actionName = "item$index"
            val action = SimpleAction(actionName, null)
            action.onActivate { act() }
            group.addAction(action)
            menu.append(label, "ctx.$actionName")
        }
        anchor.insertActionGroup("ctx", group)
        val popover = PopoverMenu.fromModel(menu).apply {
            setParent(anchor)
            setHasArrow(false)
            setPointingTo(Rectangle(at.x.roundToInt(), at.y.roundToInt(), 1, 1))
            onClosed {
                GLib.idleAddOnce {
                    if (activePopover === this) activePopover = null
                    unparent()
                }
            }
        }
        activePopover = popover
        popover.popup()
    }

    private fun buildSidebar(mainMenu: Menu) {
        val menuButton = MenuButton().apply {
            setIconName("open-menu-symbolic")
            setPrimary(true)
            setTooltipText("Main Menu")
            setMenuModel(mainMenu)
        }
        val header = HeaderBar().apply { packEnd(menuButton) }

        // Also for the row that is selected already: from a title that leads back to the page it was opened from.
        rows.onRowActivated { row ->
            val tab = row?.let { tabs.getOrNull(it.getIndex()) } ?: return@onRowActivated
            closeTray()
            state.choose(tab.ordinal)
            split.setShowContent(true)
            focusPage()
        }

        val listScroll = ScrolledWindow().apply {
            setPolicy(PolicyType.NEVER, PolicyType.AUTOMATIC)
            setVexpand(true)
            setChild(rows)
        }
        val body = Box(Orientation.VERTICAL, 0).apply {
            append(search)
            append(listScroll)
        }
        val sidebarBar = ToolbarView().apply {
            addTopBar(header)
            setContent(body)
            addBottomBar(account.widget)
        }
        split.setSidebar(NavigationPage(sidebarBar, "Editotsu"))
        pulledRows = PulledRows(rows, sidebarBar, contentBar, { tabs }, state::arrange)
    }

    private fun buildContentHeader() {
        header.packStart(goBack)
        header.packEnd(panelButton)
        contentBar.addTopBar(header)
        split.setContent(NavigationPage(contentBar, "Editotsu"))
    }

    private fun wireSearch() {
        search.onSearchChanged {
            val words = search.getText().orEmpty()
            if (words != shownWords) {
                shownWords = null
                state.suggest(words)
            }
        }
        search.onActivate {
            val chosen = suggestionList.getSelectedRow()
            if (chosen != null) take(chosen.getIndex())
            else {
                state.searchAnywhere(search.getText().orEmpty())
                showWords()
                split.setShowContent(true)
                focusPage()
            }
        }
        // Before the field gets them: it would only move its cursor to the start or the end.
        val keys = EventControllerKey().apply { setPropagationPhase(PropagationPhase.CAPTURE) }
        keys.onKeyPressed { value, _, _ ->
            val step = when (value) { KEY_DOWN -> 1; KEY_UP -> -1; else -> 0 }
            if (step == 0 || shownSuggestions.isEmpty()) return@onKeyPressed false
            val at = (suggestionList.getSelectedRow()?.getIndex() ?: -1) + step
            // Above the first one is the field itself again.
            if (at < 0) suggestionList.unselectAll() else suggestionList.getRowAtIndex(at)?.let(suggestionList::selectRow)
            true
        }
        search.addController(keys)
        search.onStopSearch {
            suggestionsPopover.popdown()
            if (!search.getText().isNullOrEmpty()) search.setText("")
            state.stopSuggesting()
            focusPage()
        }
        val focus = EventControllerFocus()
        focus.onLeave {
            // A press on a suggestion comes first.
            GLib.timeoutAddOnce(150) { if (!focus.containsFocus()) state.stopSuggesting() }
        }
        search.addController(focus)

        suggestionList.onRowActivated { row ->
            if (row != null) take(row.getIndex())
        }
    }

    /** What is being looked for while the results are there, and nothing elsewhere. That isn't typing, so it asks for no suggestions. */
    private fun showWords() {
        val words = if (state.tab == Tab.SEARCH) state.query else ""
        shownWords = words
        if (search.getText() != words) search.setText(words)
    }

    private fun take(index: Int) {
        if (index !in shownSuggestions.indices) return
        state.take(index)
        showWords()
        split.setShowContent(true)
        focusPage()
    }

    private fun wireAccountMenu() {
        val rightClick = GestureClick().apply { setButton(3) }
        rightClick.onPressed { _, x, y ->
            // Signing out asks first, as in the tray.
            val actions = state.accountActions().map { action -> if (action.first == text(R.string.logout)) action.copy(third = { state.choose(Frame.SIGN_OUT) }) else action }
            if (actions.isNotEmpty()) showMenu(account.row, Offset(x.toFloat(), y.toFloat()), actions)
        }
        account.row.addController(rightClick)

        // Escape, and a press beside the sidebar, only close the tray; the press goes on to the page.
        val keys = EventControllerKey().apply { setPropagationPhase(PropagationPhase.CAPTURE) }
        keys.onKeyPressed { value, _, _ -> (value == KEY_ESCAPE && account.isOpen).also { if (it) closeTray() } }
        split.addController(keys)
        val beside = GestureClick().apply { setButton(0); setPropagationPhase(PropagationPhase.CAPTURE) }
        beside.onPressed { _, _, _ -> closeTray() }
        contentBar.addController(beside)
    }

    override fun tabs(tabs: List<Tab>) {
        this.tabs = tabs
        rows.removeAll()
        badges.clear()
        tabs.forEach { tab ->
            val badge = Label("").apply {
                addCssClass("dim-label")
                addCssClass("numeric")
                setVisible(false)
            }
            badges[tab] = badge
            val row = Box(Orientation.HORIZONTAL, 12).apply {
                setValign(Align.CENTER)
                append(Image.fromIconName(OwnIcons.name(tab.drawable())))
                append(Label(text(tab.label)).apply {
                    setXalign(0f)
                    setHexpand(true)
                    setEllipsize(EllipsizeMode.END)
                })
                append(badge)
            }
            val rightClick = GestureClick().apply { setButton(3) }
            rightClick.onPressed { _, x, y -> showMenu(row, Offset(x.toFloat(), y.toFloat()), state.tabActions(tab)) }
            row.addController(rightClick)
            pulledRows.add(row, tab)
            rows.append(row)
        }
        count(Tab.ALERTS, state.unread)
        update(marked, goBack.getVisible())
    }

    override fun account(account: Account?) = this.account.show(account)
    override fun modes(incognito: Boolean, offline: Boolean) = account.modes(incognito, offline)
    override fun closeTray() = account.open(false)

    override fun count(tab: Tab, number: Int) {
        val badge = badges[tab] ?: return
        badge.setText(if (number > 0) number.toString() else "")
        badge.setVisible(number > 0)
    }

    override fun suggest(suggestions: List<Suggestion>) {
        shownSuggestions = suggestions
        suggestionList.removeAll()
        if (suggestions.isEmpty()) {
            suggestionsPopover.popdown()
            return
        }
        suggestions.forEach { item ->
            val title = item.title
            val iconName = when {
                item.searchedBefore -> "document-open-recent-symbolic"
                title != null -> OwnIcons.name(if (title.manga != null) Tab.MANGA.drawable() else Tab.ANIME.drawable())
                item.words.isEmpty() -> OwnIcons.name("ic_round_tune_24")
                else -> "system-search-symbolic"
            }
            val labels = Box(Orientation.VERTICAL, 2).apply {
                setHexpand(true)
                append(Label(item.label).apply {
                    setXalign(0f)
                    setEllipsize(EllipsizeMode.END)
                })
                if (item.detail.isNotEmpty()) {
                    append(Label(item.detail).apply {
                        setXalign(0f)
                        setEllipsize(EllipsizeMode.END)
                        addCssClass("caption")
                        addCssClass("dim-label")
                    })
                }
            }
            val row = Box(Orientation.HORIZONTAL, 10).apply {
                setMarginTop(6)
                setMarginBottom(6)
                setValign(Align.CENTER)
                append(covers.widget(iconName, title?.cover, search.getNative()?.getSurface()?.getScale() ?: 1.0))
                append(labels)
            }
            suggestionList.append(row)
        }
        suggestionsPopover.setSizeRequest(maxOf(240, search.getWidth()), -1)
        // One that is open already only becomes smaller when it is presented again.
        if (suggestionsPopover.getVisible()) suggestionsPopover.present() else suggestionsPopover.popup()
    }

    private var marked = -1

    override fun update(selected: Int, canGoBack: Boolean) {
        if (selected != marked) showWords()
        marked = selected
        goBack.setVisible(canGoBack)
        // Libadwaita's own one leads from the page to the sidebar where only one of them has room.
        header.setShowBackButton(!canGoBack)
        val index = tabs.indexOfFirst { it.ordinal == selected }
        if (index >= 0) rows.selectRow(rows.getRowAtIndex(index)) else rows.unselectAll()
        account.mark(selected == Frame.ACCOUNT)
    }

    override fun panel(of: PanelOf?) {
        panelButton.setVisible(of != null)
        if (of != null) panelButton.setTooltipText(text(of.label))
    }

    override fun appearance(mode: Int) {
        style.setColorScheme(
            when (mode) {
                Look.LIGHT -> AdwColorScheme.FORCE_LIGHT
                Look.DARK -> AdwColorScheme.FORCE_DARK
                else -> AdwColorScheme.DEFAULT
            },
        )
    }

    override fun tint(colours: ColorScheme) {
        // Libadwaita 1.6+ CSS variables; the app's own colours tint the window chrome without glass.
        val accentVars = if (state.look.theme == Look.SYSTEM) "" else """
            --accent-bg-color: ${colours.primary.hex()};
            --accent-fg-color: ${colours.onPrimary.hex()};
            --accent-color: ${colours.primary.hex()};
        """.trimIndent()
        css.loadFromString(
            """
            :root {
                --window-bg-color: ${colours.surface.hex()};
                --window-fg-color: ${colours.onSurface.hex()};
                --view-bg-color: ${colours.surface.hex()};
                --view-fg-color: ${colours.onSurface.hex()};
                --headerbar-bg-color: ${colours.surface.hex()};
                --headerbar-fg-color: ${colours.onSurface.hex()};
                --sidebar-bg-color: ${colours.surfaceContainerLow.hex()};
                --sidebar-fg-color: ${colours.onSurface.hex()};
                --popover-bg-color: ${colours.surfaceContainerHigh.hex()};
                --popover-fg-color: ${colours.onSurface.hex()};
                --mode-bg-color: ${colours.secondaryContainer.hex()};
                --mode-fg-color: ${colours.onSecondaryContainer.hex()};
                --incognito-color: ${colours.tertiary.hex()};
                --incognito-bg-color: ${colours.tertiaryContainer.hex()};
                --incognito-fg-color: ${colours.onTertiaryContainer.hex()};
                $accentVars
            }
            ${AccountTray.STYLE}
            ${PulledRows.STYLE}
            """.trimIndent(),
        )
    }

    override fun focusSearch() {
        split.setShowContent(false)
        search.grabFocus()
    }
}

private fun Color.hex(): String = "#%06x".format(toArgb() and 0xFFFFFF)
