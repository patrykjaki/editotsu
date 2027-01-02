package ani.dantotsu.linux

import ani.dantotsu.R
import ani.dantotsu.desktop.Account
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.choose
import ani.dantotsu.desktop.text
import java.net.URI
import kotlin.concurrent.thread
import org.gnome.adw.Avatar
import org.gnome.gdk.Texture
import org.gnome.glib.GLib
import org.gnome.gobject.Value
import org.gnome.gtk.AccessibleState
import org.gnome.gtk.Align
import org.gnome.gtk.Box
import org.gnome.gtk.Button
import org.gnome.gtk.Image
import org.gnome.gtk.Label
import org.gnome.gtk.Orientation
import org.gnome.gtk.Overlay
import org.gnome.gtk.Popover
import org.gnome.gtk.PositionType
import org.gnome.gtk.Separator
import org.gnome.gtk.ToggleButton
import org.gnome.gtk.Widget
import org.gnome.pango.EllipsizeMode

private const val PERSON = "ic_round_person_24"
private const val INCOGNITO = "ic_incognito_24"
private const val RESCUE = "ic_myanimelist"
private const val OFFLINE = "ic_round_cloud_off_24"
private const val LOGOUT = "ic_round_logout_24"

/** Incognito, Rescue and Offline, the profile and signing out, in a popover above [over]. [away] leads on to the page. */
class AccountMenu(private val state: AppState, private val over: Widget, private val away: () -> Unit) {
    private val incognito = mode(INCOGNITO, text(R.string.tile_incognito), Frame.TOGGLE_INCOGNITO)
    private val rescue = mode(RESCUE, text(R.string.tile_rescue), Frame.TOGGLE_RESCUE)
    private val offline = mode(OFFLINE, text(R.string.tile_offline), Frame.TOGGLE_OFFLINE)
    private val popover = Popover().apply {
        setParent(over)
        setPosition(PositionType.TOP)
        setChild(Box(Orientation.VERTICAL, 0).apply {
            setSizeRequest(WIDE, -1)
            append(Box(Orientation.HORIZONTAL, 6).apply {
                setHomogeneous(true)
                append(incognito)
                append(rescue)
                append(offline)
            })
            append(Separator(Orientation.HORIZONTAL).apply {
                setMarginTop(6)
                setMarginBottom(6)
            })
            append(entry(PERSON, text(R.string.profile), Frame.ACCOUNT))
            append(entry(LOGOUT, text(R.string.logout), Frame.SIGN_OUT))
        })
        onMap { tell(open = true) }
        onUnmap { tell(open = false) }
    }

    fun open(): Unit = popover.popup()

    fun close(): Unit = popover.popdown()

    fun modes(incognito: Boolean, rescue: Boolean, offline: Boolean) {
        this.incognito.setActive(incognito)
        this.rescue.setActive(rescue)
        this.offline.setActive(offline)
    }

    /** For screen readers. */
    private fun tell(open: Boolean) {
        val expanded = Value()
        AccessibleState.EXPANDED.initValue(expanded)
        // GTK keeps it as a number, as it can also be unknown.
        expanded.setInt(if (open) 1 else 0)
        over.updateStateValue(arrayOf(AccessibleState.EXPANDED), arrayOf(expanded))
    }

    private fun mode(icon: String, label: String, what: Int) = ToggleButton().apply {
        addCssClass("mode")
        setChild(Box(Orientation.VERTICAL, 4).apply {
            append(Image.fromIconName(OwnIcons.name(icon)))
            append(Label(label).apply {
                addCssClass("caption")
                setEllipsize(EllipsizeMode.END)
            })
        })
        onClicked {
            state.choose(what)
            // One of them can turn another off, and a press alone doesn't decide it.
            modes(state.incognito, state.rescueMode, state.offlineMode)
        }
    }

    private fun entry(icon: String, label: String, what: Int) = Button().apply {
        addCssClass("flat")
        addCssClass("entry")
        setChild(Box(Orientation.HORIZONTAL, 10).apply {
            append(Image.fromIconName(OwnIcons.name(icon)))
            append(Label(label).apply { setXalign(0f) })
        })
        onClicked {
            close()
            state.choose(what)
            away()
        }
    }

    private companion object {
        const val WIDE = 270
    }
}

/** The account at the bottom of the sidebar. A press opens its [AccountMenu]; who isn't signed in comes straight to the sign-in. */
class AccountTray(private val state: AppState, private val away: () -> Unit) {
    private var signedIn = false
    private var picture: String? = null

    private val avatar = Avatar(28, null, true)
    private val badge = Image.fromIconName(OwnIcons.name(INCOGNITO)).apply {
        addCssClass("incognito-badge")
        setPixelSize(11)
        setHalign(Align.END)
        setValign(Align.END)
        setVisible(false)
    }
    private val called = label(text(R.string.account_login))

    /** The row that is always there. */
    val row: Button = Button().apply {
        addCssClass("flat")
        setMarginStart(6)
        setMarginEnd(6)
        setMarginTop(6)
        setMarginBottom(6)
        setChild(Box(Orientation.HORIZONTAL, 10).apply {
            setValign(Align.CENTER)
            append(Overlay().apply {
                setChild(avatar)
                addOverlay(badge)
            })
            append(called)
        })
        onClicked {
            if (signedIn) return@onClicked menu.open()
            state.choose(Frame.ACCOUNT)
            away()
        }
    }

    private val menu = AccountMenu(state, row, away)

    val widget = Box(Orientation.VERTICAL, 0).apply {
        append(Separator(Orientation.HORIZONTAL))
        append(row)
    }

    fun close(): Unit = menu.close()

    fun show(account: Account?) {
        signedIn = account != null
        if (!signedIn) close()
        called.setText(account?.name ?: text(R.string.account_login))
        avatar.setText(account?.name)
        val url = account?.picture
        if (url == picture) return
        picture = url
        if (url == null) {
            avatar.setCustomImage(null)
            return
        }
        thread(name = "linux-avatar", isDaemon = true) {
            val bytes = runCatching { URI(url).toURL().openStream().use { it.readBytes() } }.getOrNull() ?: return@thread
            GLib.idleAddOnce {
                if (picture != url) return@idleAddOnce
                runCatching { Texture.fromBytes(bytes) }.getOrNull()?.let { avatar.setCustomImage(it) }
            }
        }
    }

    fun modes(incognito: Boolean, rescue: Boolean, offline: Boolean) {
        menu.modes(incognito, rescue, offline)
        badge.setVisible(incognito)
        if (incognito) avatar.addCssClass("incognito") else avatar.removeCssClass("incognito")
    }

    fun mark(on: Boolean) = if (on) row.addCssClass("accent") else row.removeCssClass("accent")

    private fun label(words: String) = Label(words).apply {
        setXalign(0f)
        setHexpand(true)
        setEllipsize(EllipsizeMode.END)
    }

    companion object {
        val icons = listOf(PERSON, INCOGNITO, RESCUE, OFFLINE, LOGOUT)

        /** Its colours are the app's, which [LinuxFrame] writes into the variables. */
        const val STYLE = """
            .entry { font-weight: normal; }
            .mode { padding: 8px 6px; }
            .mode:checked { background-color: var(--mode-bg-color); color: var(--mode-fg-color); }
            .incognito { border-radius: 99px; box-shadow: 0 0 0 2px var(--incognito-color); }
            .incognito-badge { background-color: var(--incognito-bg-color); color: var(--incognito-fg-color); border-radius: 99px; padding: 1px; }
        """
    }
}
