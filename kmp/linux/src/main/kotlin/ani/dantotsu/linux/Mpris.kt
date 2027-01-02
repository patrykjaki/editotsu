package ani.dantotsu.linux

import ani.dantotsu.desktop.MediaControls
import ani.dantotsu.desktop.MediaNow
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.gio.BusNameOwnerFlags
import org.gnome.gio.DBusConnection
import org.gnome.gio.DBusInterfaceGetPropertyFunc
import org.gnome.gio.DBusInterfaceMethodCallFunc
import org.gnome.gio.DBusInterfaceSetPropertyFunc
import org.gnome.gio.DBusInterfaceVTable
import org.gnome.gio.DBusNodeInfo
import org.gnome.gio.Gio
import org.gnome.glib.GLib
import org.gnome.glib.Variant
import org.gnome.glib.VariantBuilder
import org.gnome.glib.VariantType

/**
 * Exposes playback over D-Bus as `org.mpris.MediaPlayer2.editotsu`, so GNOME, KDE, playerctl,
 * and hardware media keys can see what is playing and control it.
 */
internal class Mpris(private val app: Application, private val window: ApplicationWindow) {
    private val arena = Arena.ofAuto()
    private var connection: DBusConnection? = null
    private var ownerId = 0
    private var rootReg = 0
    private var playerReg = 0

    // Kept as fields so the GC never collects the upcall tables while D-Bus holds them.
    private var rootVTable: DBusInterfaceVTable? = null
    private var playerVTable: DBusInterfaceVTable? = null

    @Volatile private var now: MediaNow? = null
    @Volatile private var controls: MediaControls? = null

    fun update(new: MediaNow?, newControls: MediaControls?) {
        val previous = now
        now = new
        controls = newControls
        GLib.idleAddOnce {
            if (new != null && connection == null) start()
            emitChanges(previous, new)
        }
    }

    fun seeked(positionMs: Long) {
        GLib.idleAddOnce {
            val conn = connection ?: return@idleAddOnce
            runCatching {
                conn.emitSignal(
                    null,
                    OBJECT_PATH,
                    PLAYER_IFACE,
                    "Seeked",
                    Variant.tuple(arrayOf(Variant.int64(positionMs * 1000L))),
                )
            }
        }
    }

    private fun start() {
        runCatching {
            val conn = app.getDbusConnection() ?: return
            val node = DBusNodeInfo.forXml(INTROSPECTION_XML)
            val rootInfo = node.lookupInterface(ROOT_IFACE) ?: return
            val playerInfo = node.lookupInterface(PLAYER_IFACE) ?: return

            val rTable = DBusInterfaceVTable(
                DBusInterfaceMethodCallFunc { _, _, _, _, method, _, invocation ->
                    invocation.returnValue(null)
                    when (method) {
                        "Raise" -> window.present()
                        // As with its button, so that the place in the episode is kept.
                        "Quit" -> window.close()
                    }
                },
                DBusInterfaceGetPropertyFunc { _, _, _, _, prop, _ ->
                    when (prop) {
                        "CanQuit" -> Variant.boolean_(true)
                        "CanRaise" -> Variant.boolean_(true)
                        "HasTrackList" -> Variant.boolean_(false)
                        "Identity" -> Variant.string("Editotsu")
                        "DesktopEntry" -> Variant.string("ani.editotsu.desktop")
                        "SupportedUriSchemes" -> Variant.strv(emptyArray())
                        "SupportedMimeTypes" -> Variant.strv(emptyArray())
                        else -> null
                    }
                },
                DBusInterfaceSetPropertyFunc { _, _, _, _, _, _, _ -> false },
                arena,
            )

            val pTable = DBusInterfaceVTable(
                DBusInterfaceMethodCallFunc { _, _, _, _, method, params, invocation ->
                    val ctrl = controls
                    if (ctrl != null) {
                        when (method) {
                            "Play" -> ctrl.play()
                            "Pause" -> ctrl.pause()
                            "PlayPause" -> ctrl.playPause()
                            "Stop" -> ctrl.stop()
                            "Next" -> ctrl.next()
                            "Previous" -> ctrl.previous()
                            "Seek" -> runCatching {
                                val offsetUs = params.getChildValue(0).getInt64()
                                ctrl.seekBy(offsetUs / 1000L)
                            }
                            "SetPosition" -> runCatching {
                                val posUs = params.getChildValue(1).getInt64()
                                ctrl.seekTo((posUs / 1000L).coerceAtLeast(0L))
                            }
                        }
                    }
                    invocation.returnValue(null)
                },
                DBusInterfaceGetPropertyFunc { _, _, _, _, prop, _ ->
                    val state = now
                    when (prop) {
                        "PlaybackStatus" -> Variant.string(status(state))
                        "Rate" -> Variant.double_(state?.rate ?: 1.0)
                        "Metadata" -> metadata(state)
                        "Volume" -> Variant.double_(1.0)
                        "Position" -> Variant.int64((state?.positionMs ?: 0L) * 1000L)
                        "MinimumRate" -> Variant.double_(0.25)
                        "MaximumRate" -> Variant.double_(4.0)
                        "CanGoNext" -> Variant.boolean_(state?.canNext == true)
                        "CanGoPrevious" -> Variant.boolean_(state?.canPrevious == true)
                        "CanPlay" -> Variant.boolean_(state != null)
                        "CanPause" -> Variant.boolean_(state != null)
                        "CanSeek" -> Variant.boolean_(state != null && state.durationMs > 0L)
                        "CanControl" -> Variant.boolean_(true)
                        else -> null
                    }
                },
                DBusInterfaceSetPropertyFunc { _, _, _, _, _, _, _ -> false },
                arena,
            )

            rootVTable = rTable
            playerVTable = pTable
            rootReg = conn.registerObject(OBJECT_PATH, rootInfo, rTable, MemorySegment.NULL, null)
            playerReg = conn.registerObject(OBJECT_PATH, playerInfo, pTable, MemorySegment.NULL, null)
            ownerId = Gio.busOwnNameOnConnection(conn, BUS_NAME, BusNameOwnerFlags.NONE, null, null)
            connection = conn
        }
    }

    private fun emitChanges(old: MediaNow?, new: MediaNow?) {
        val conn = connection ?: return
        val changed = VariantBuilder(VariantType("a{sv}"))
        var any = false
        fun put(key: String, value: Variant) {
            changed.addValue(Variant.dictEntry(Variant.string(key), Variant.variant(value)))
            any = true
        }
        if (status(old) != status(new)) put("PlaybackStatus", Variant.string(status(new)))
        if (old?.rate != new?.rate) put("Rate", Variant.double_(new?.rate ?: 1.0))
        if (old?.id != new?.id || old?.title != new?.title || old?.subtitle != new?.subtitle || old?.artwork != new?.artwork || old?.durationMs != new?.durationMs) {
            put("Metadata", metadata(new))
        }
        if ((old?.canNext == true) != (new?.canNext == true)) put("CanGoNext", Variant.boolean_(new?.canNext == true))
        if ((old?.canPrevious == true) != (new?.canPrevious == true)) put("CanGoPrevious", Variant.boolean_(new?.canPrevious == true))
        if ((old != null) != (new != null)) {
            put("CanPlay", Variant.boolean_(new != null))
            put("CanPause", Variant.boolean_(new != null))
        }
        val oldSeek = old != null && old.durationMs > 0L
        val newSeek = new != null && new.durationMs > 0L
        if (oldSeek != newSeek) put("CanSeek", Variant.boolean_(newSeek))
        if (!any) return
        runCatching {
            conn.emitSignal(
                null,
                OBJECT_PATH,
                "org.freedesktop.DBus.Properties",
                "PropertiesChanged",
                Variant.tuple(arrayOf(Variant.string(PLAYER_IFACE), changed.end(), Variant.strv(emptyArray()))),
            )
        }
    }

    private fun status(state: MediaNow?): String = when {
        state == null -> "Stopped"
        state.playing -> "Playing"
        else -> "Paused"
    }

    private fun metadata(state: MediaNow?): Variant {
        val map = VariantBuilder(VariantType("a{sv}"))
        if (state != null) {
            val safeId = state.id.replace(Regex("[^A-Za-z0-9_]"), "_").ifEmpty { "current" }
            map.addValue(Variant.dictEntry(Variant.string("mpris:trackid"), Variant.variant(Variant.objectPath("/ani/editotsu/track/$safeId"))))
            map.addValue(Variant.dictEntry(Variant.string("xesam:title"), Variant.variant(Variant.string(state.title))))
            if (state.subtitle.isNotEmpty()) {
                // GNOME shows only the artist, and "unknown" without one.
                map.addValue(Variant.dictEntry(Variant.string("xesam:artist"), Variant.variant(Variant.strv(arrayOf(state.subtitle)))))
            }
            state.artwork?.takeIf { it.isNotEmpty() }?.let {
                map.addValue(Variant.dictEntry(Variant.string("mpris:artUrl"), Variant.variant(Variant.string(it))))
            }
            if (state.durationMs > 0L) {
                map.addValue(Variant.dictEntry(Variant.string("mpris:length"), Variant.variant(Variant.int64(state.durationMs * 1000L))))
            }
        }
        return map.end()
    }

    companion object {
        private const val BUS_NAME = "org.mpris.MediaPlayer2.editotsu"
        private const val OBJECT_PATH = "/org/mpris/MediaPlayer2"
        private const val ROOT_IFACE = "org.mpris.MediaPlayer2"
        private const val PLAYER_IFACE = "org.mpris.MediaPlayer2.Player"

        private const val INTROSPECTION_XML = """
<node>
  <interface name="org.mpris.MediaPlayer2">
    <method name="Raise"/>
    <method name="Quit"/>
    <property name="CanQuit" type="b" access="read"/>
    <property name="CanRaise" type="b" access="read"/>
    <property name="HasTrackList" type="b" access="read"/>
    <property name="Identity" type="s" access="read"/>
    <property name="DesktopEntry" type="s" access="read"/>
    <property name="SupportedUriSchemes" type="as" access="read"/>
    <property name="SupportedMimeTypes" type="as" access="read"/>
  </interface>
  <interface name="org.mpris.MediaPlayer2.Player">
    <method name="Next"/>
    <method name="Previous"/>
    <method name="Pause"/>
    <method name="PlayPause"/>
    <method name="Stop"/>
    <method name="Play"/>
    <method name="Seek"><arg direction="in" name="Offset" type="x"/></method>
    <method name="SetPosition"><arg direction="in" name="TrackId" type="o"/><arg direction="in" name="Position" type="x"/></method>
    <signal name="Seeked"><arg name="Position" type="x"/></signal>
    <property name="PlaybackStatus" type="s" access="read"/>
    <property name="Rate" type="d" access="read"/>
    <property name="Metadata" type="a{sv}" access="read"/>
    <property name="Volume" type="d" access="read"/>
    <property name="Position" type="x" access="read"/>
    <property name="MinimumRate" type="d" access="read"/>
    <property name="MaximumRate" type="d" access="read"/>
    <property name="CanGoNext" type="b" access="read"/>
    <property name="CanGoPrevious" type="b" access="read"/>
    <property name="CanPlay" type="b" access="read"/>
    <property name="CanPause" type="b" access="read"/>
    <property name="CanSeek" type="b" access="read"/>
    <property name="CanControl" type="b" access="read"/>
  </interface>
</node>
"""
    }
}
