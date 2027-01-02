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
import org.gnome.gtk.PolicyType
import org.gnome.gtk.Revealer
import org.gnome.gtk.RevealerTransitionType
import org.gnome.gtk.ScrolledWindow
import org.gnome.gtk.Separator
import org.gnome.gtk.ToggleButton
import org.gnome.pango.EllipsizeMode

private const val PERSON = "ic_round_person_24"
private const val INCOGNITO = "ic_incognito_24"
private const val OFFLINE = "ic_round_cloud_off_24"
private const val LOGOUT = "ic_round_logout_24"

/**
 * The account at the bottom of the sidebar. A press opens a tray over it, inside the sidebar: Incognito and Offline, the profile and
 * signing out. Who isn't signed in comes straight to the sign-in. [away] leads on to the page.
 */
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
    val row = Button().apply {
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
        onClicked { if (signedIn) open(!isOpen) else leadTo(Frame.ACCOUNT) }
    }

    private val incognito = mode(INCOGNITO, text(R.string.tile_incognito), Frame.TOGGLE_INCOGNITO)
    private val offline = mode(OFFLINE, text(R.string.tile_offline), Frame.TOGGLE_OFFLINE)
    private val tray = Revealer().apply {
        // GTK leaves the motion out by itself where the system wants less of it.
        setTransitionType(RevealerTransitionType.SLIDE_UP)
        setRevealChild(false)
        // The smallest window has no room for all of it.
        setChild(ScrolledWindow().apply {
            setPolicy(PolicyType.NEVER, PolicyType.AUTOMATIC)
            setPropagateNaturalHeight(true)
            setChild(Box(Orientation.VERTICAL, 0).apply {
                setMarginStart(6)
                setMarginEnd(6)
                setMarginTop(6)
                append(Box(Orientation.HORIZONTAL, 6).apply {
                    setHomogeneous(true)
                    append(incognito)
                    append(offline)
                })
                append(Separator(Orientation.HORIZONTAL).apply {
                    setMarginTop(6)
                    setMarginBottom(6)
                })
                append(entry(PERSON, text(R.string.profile), Frame.ACCOUNT))
                append(entry(LOGOUT, text(R.string.logout), Frame.SIGN_OUT))
            })
        })
    }

    val widget = Box(Orientation.VERTICAL, 0).apply {
        append(Separator(Orientation.HORIZONTAL))
        append(tray)
        append(row)
    }

    val isOpen get() = tray.getRevealChild()

    fun open(on: Boolean) {
        if (on == isOpen) return
        tray.setRevealChild(on)
        val expanded = Value()
        AccessibleState.EXPANDED.initValue(expanded)
        // GTK keeps it as a number, as it can also be unknown.
        expanded.setInt(if (on) 1 else 0)
        row.updateStateValue(arrayOf(AccessibleState.EXPANDED), arrayOf(expanded))
    }

    fun show(account: Account?) {
        signedIn = account != null
        if (!signedIn) open(false)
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

    fun modes(incognito: Boolean, offline: Boolean) {
        this.incognito.setActive(incognito)
        this.offline.setActive(offline)
        badge.setVisible(incognito)
        if (incognito) avatar.addCssClass("incognito") else avatar.removeCssClass("incognito")
    }

    fun mark(on: Boolean) = if (on) row.addCssClass("accent") else row.removeCssClass("accent")

    private fun leadTo(what: Int) {
        open(false)
        state.choose(what)
        away()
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
            // One of them can turn the other off, and a press alone doesn't decide it.
            modes(state.incognito, state.offlineMode)
        }
    }

    private fun entry(icon: String, label: String, what: Int) = Button().apply {
        addCssClass("flat")
        addCssClass("entry")
        setChild(Box(Orientation.HORIZONTAL, 10).apply {
            append(Image.fromIconName(OwnIcons.name(icon)))
            append(label(label))
        })
        onClicked { leadTo(what) }
    }

    private fun label(words: String) = Label(words).apply {
        setXalign(0f)
        setHexpand(true)
        setEllipsize(EllipsizeMode.END)
    }

    companion object {
        val icons = listOf(PERSON, INCOGNITO, OFFLINE, LOGOUT)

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
