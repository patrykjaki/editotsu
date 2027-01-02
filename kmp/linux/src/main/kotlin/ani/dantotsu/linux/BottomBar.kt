package ani.dantotsu.linux

import androidx.compose.ui.geometry.Offset
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.Tab
import ani.dantotsu.desktop.choose
import ani.dantotsu.desktop.tabActions
import ani.dantotsu.desktop.text
import org.gnome.gdk.ScrollUnit
import org.gnome.glib.GLib
import org.gnome.graphene.Rect
import org.gnome.gtk.Align
import org.gnome.gtk.Box
import org.gnome.gtk.EventControllerScroll
import org.gnome.gtk.EventControllerScrollFlags
import org.gnome.gtk.GestureClick
import org.gnome.gtk.Image
import org.gnome.gtk.Label
import org.gnome.gtk.Orientation
import org.gnome.gtk.Overlay
import org.gnome.gtk.PolicyType
import org.gnome.gtk.PropagationPhase
import org.gnome.gtk.ScrolledWindow
import org.gnome.gtk.ToggleButton
import org.gnome.gtk.Widget
import org.gnome.pango.EllipsizeMode

/**
 * The sidebar's pages and the account at the bottom of a narrow window, which has no room for the sidebar. Libadwaita's own switcher
 * squeezes all of them into the width; this one is scrolled, with fingers or the mouse's wheel. [menu] shows a right-click menu.
 */
class BottomBar(private val state: AppState, private val menu: (Widget, Offset, MenuItems) -> Unit, private val away: () -> Unit) {
    private val buttons = mutableMapOf<Int, ToggleButton>()
    private val badge = Label("").apply {
        addCssClass("bar-badge")
        addCssClass("numeric")
        setHalign(Align.END)
        setValign(Align.START)
        setVisible(false)
    }
    private val row = Box(Orientation.HORIZONTAL, 2).apply {
        setHomogeneous(true)
        setMarginStart(4)
        setMarginEnd(4)
        setMarginTop(4)
        setMarginBottom(4)
    }
    val widget = ScrolledWindow().apply {
        setPolicy(PolicyType.EXTERNAL, PolicyType.NEVER)
        // Shows that there is more on that side.
        addCssClass("undershoot-start")
        addCssClass("undershoot-end")
        setChild(row)
    }

    private val accountLabel = Label("")
    private val account = button("ic_round_person_24", accountLabel, null)
    private val accountMenu = AccountMenu(state, account, away)
    private var marked = -1

    init {
        show(signedIn = false)
        account.onClicked {
            mark(marked)
            if (state.account == null) leadTo(Frame.ACCOUNT) else accountMenu.open()
        }
        buttons[Frame.ACCOUNT] = account

        // A usual wheel only turns up and down.
        val wheel = EventControllerScroll().apply { setFlags(EventControllerScrollFlags.VERTICAL); setPropagationPhase(PropagationPhase.CAPTURE) }
        wheel.onScroll { _, by ->
            val turned = wheel.getUnit() == ScrollUnit.WHEEL
            if (turned) widget.getHadjustment()?.let { it.setValue(it.getValue() + by * NOTCH) }
            turned
        }
        widget.addController(wheel)
    }

    fun tabs(tabs: List<Tab>) {
        while (true) row.remove(row.getFirstChild() ?: break)
        (badge.getParent() as? Overlay)?.removeOverlay(badge)
        buttons.keys.retainAll { it == Frame.ACCOUNT }
        tabs.forEach { tab ->
            val button = button(tab.drawable(), Label(text(tab.label)), badge.takeIf { tab == Tab.ALERTS })
            button.onClicked {
                // Pressed again, a toggle would go out; and it leads back from a title that was opened here.
                mark(marked)
                leadTo(tab.ordinal)
            }
            val rightClick = GestureClick().apply { setButton(3) }
            rightClick.onPressed { _, x, y -> menu(button, Offset(x.toFloat(), y.toFloat()), state.tabActions(tab)) }
            button.addController(rightClick)
            buttons[tab.ordinal] = button
            row.append(button)
        }
        row.append(account)
        mark(marked)
    }

    fun show(signedIn: Boolean) {
        val name = text(if (signedIn) R.string.profile else R.string.account_login)
        accountLabel.setText(name)
        account.setTooltipText(name)
        if (!signedIn) accountMenu.close()
    }

    fun modes(incognito: Boolean, rescue: Boolean, offline: Boolean) {
        accountMenu.modes(incognito, rescue, offline)
    }

    fun count(unread: Int) {
        badge.setText("$unread")
        badge.setVisible(unread > 0)
    }

    /** [selected] as in [Frame.update]. */
    fun mark(selected: Int) {
        val moved = marked != selected
        marked = selected
        buttons.forEach { (what, button) -> button.setActive(what == selected) }
        if (moved) reveal()
    }

    /** Brings the page that is open into view, once GTK has laid the bar out. */
    fun reveal() = GLib.idleAddOnce {
        val room = Rect()
        if (buttons[marked]?.computeBounds(row, room) == true) widget.getHadjustment()?.clampPage(room.getX().toDouble(), (room.getX() + room.getWidth()).toDouble())
    }

    private fun leadTo(what: Int) {
        state.choose(what)
        away()
    }

    private fun button(icon: String, label: Label, over: Widget?) = ToggleButton().apply {
        addCssClass("flat")
        addCssClass("bar")
        setSizeRequest(WIDE, -1)
        setTooltipText(label.getText())
        label.addCssClass("caption")
        label.setEllipsize(EllipsizeMode.END)
        setChild(Box(Orientation.VERTICAL, 3).apply {
            append(Overlay().apply {
                setHalign(Align.CENTER)
                setChild(Image.fromIconName(OwnIcons.name(icon)).apply { setMarginStart(12); setMarginEnd(12) })
                over?.let(::addOverlay)
            })
            append(label)
        })
    }

    companion object {
        private const val WIDE = 76
        private const val NOTCH = 60

        const val STYLE = """
            .bar { padding: 5px 2px; font-weight: normal; }
            .bar:checked { background-color: var(--mode-bg-color); color: var(--mode-fg-color); }
            .bar-badge { background-color: var(--accent-bg-color); color: var(--accent-fg-color); border-radius: 99px; padding: 0 4px; font-size: 9px; font-weight: bold; }
        """
    }
}
