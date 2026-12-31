package ani.dantotsu.linux

import androidx.compose.ui.graphics.Color
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.adw.Breakpoint
import org.gnome.adw.BreakpointCondition
import org.gnome.adw.HeaderBar
import org.gnome.adw.NavigationPage
import org.gnome.adw.NavigationSplitView
import org.gnome.adw.StyleManager
import org.gnome.adw.ToolbarView
import org.gnome.gio.ApplicationFlags
import org.gnome.glib.GLib
import org.gnome.gtk.Box
import org.gnome.gtk.Button
import org.gnome.gtk.Image
import org.gnome.gtk.Label
import org.gnome.gtk.ListBox
import org.gnome.gtk.Orientation
import org.gnome.gtk.SelectionMode

/** A libadwaita window with a Compose page in it, to find out whether that works. `--plain` draws without the graphics chip. */
fun main(args: Array<String>) {
    // Java's own windows aren't used, and looking for them needs X11.
    System.setProperty("java.awt.headless", "true")
    val app = Application("ani.editotsu.LinuxTest", ApplicationFlags.NON_UNIQUE)
    app.onActivate { open(app, plain = "--plain" in args) }
    app.run(emptyArray())
}

private fun open(app: Application, plain: Boolean) {
    val state = TestState()
    val report = Report()
    val style = StyleManager.getDefault()
    state.dark = style.getDark()
    style.onNotify("dark") { state.dark = style.getDark() }
    fun accent() = style.getAccentColorRgba().let { state.accent = Color(it.readRed(), it.readGreen(), it.readBlue()) }
        .also { report.accent = "${style.getAccentColor()}, ${if (style.getSystemSupportsAccentColors()) "from the system" else "the system has none"}" }
    accent()
    style.onNotify("accent-color-rgba") { accent() }

    val goBack = Button.fromIconName("go-previous-symbolic").apply { setTooltipText("Back"); setVisible(false) }
    val page = PageWidget(report, plain, back = { (state.opened != null).also { state.back() } }) { TestPage(state) }
    goBack.onClicked { state.back() }

    val copy = Button.withLabel("Copy report")
    copy.onClicked {
        copy.getClipboard().setText(report.toString())
        println(report)
        copy.setLabel("Copied")
        GLib.timeoutAddOnce(1500) { copy.setLabel("Copy report") }
    }
    val content = NavigationPage(
        ToolbarView().apply {
            addTopBar(HeaderBar().apply { packStart(goBack); packEnd(copy) })
            setContent(page.widget)
        }, Part.ROWS.label,
    )
    // The page changes this by itself too, when it is swiped away.
    page.widget.addTickCallback { _, _ ->
        if (goBack.getVisible() != (state.opened != null)) goBack.setVisible(state.opened != null)
        true
    }

    val split = NavigationSplitView()
    OwnIcons.add(split.getDisplay(), listOf("ic_round_edit_note_24"))
    val rows = ListBox().apply { setSelectionMode(SelectionMode.SINGLE); addCssClass("navigation-sidebar") }
    Part.entries.forEach { part ->
        rows.append(Box(Orientation.HORIZONTAL, 12).apply { append(Image.fromIconName(part.icon)); append(Label(part.label)) })
    }
    rows.onRowActivated { row ->
        val part = Part.entries[row?.getIndex() ?: return@onRowActivated]
        state.show(part)
        content.setTitle(part.label)
        split.setShowContent(true)
    }
    split.setSidebar(NavigationPage(ToolbarView().apply { addTopBar(HeaderBar()); setContent(rows) }, "Editotsu test"))
    split.setContent(content)
    split.setMinSidebarWidth(200.0)

    val window = ApplicationWindow(app)
    window.setTitle("Editotsu Linux test")
    window.setDefaultSize(1180, 760)
    window.setSizeRequest(360, 300)
    window.setContent(split)
    window.addBreakpoint(Breakpoint(BreakpointCondition.parse("max-width: 700sp")).apply {
        onApply { split.setCollapsed(true) }
        onUnapply { split.setCollapsed(false) }
    })
    window.present()
    rows.selectRow(rows.getRowAtIndex(0))
    page.widget.grabFocus()
}
