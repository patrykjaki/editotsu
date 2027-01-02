package ani.dantotsu.linux

import ani.dantotsu.desktop.MediaControls
import ani.dantotsu.desktop.MediaNow
import ani.dantotsu.desktop.WindowSystem
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.attribute.UserDefinedFileAttributeView
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.gio.ListStore
import org.gnome.gio.Notification
import org.gnome.glib.GLib
import org.gnome.gtk.ApplicationInhibitFlags
import org.gnome.gtk.FileDialog
import org.gnome.gtk.FileFilter

/** Where a folder that is lent to a Flatpak really is. */
private const val LENT_FROM = "document-portal.host-path"

/** What pages need from GTK: clipboard, file picker, hidden cursor, notifications, MPRIS, and keeping the screen awake during playback. */
class GtkWindows(private val app: Application, private val window: ApplicationWindow, private val shape: VideoShape) : WindowSystem {
    private var inhibitCookie = 0
    private val mpris = Mpris(app, window)

    /** Wayland leaves that to the person. */
    override val floats = false

    override fun copy(words: String) {
        GLib.idleAddOnce { window.getClipboard().setText(words) }
    }

    override suspend fun chooseFiles(vararg endings: String): List<File> = suspendCancellableCoroutine { waiting ->
        GLib.idleAddOnce {
            val dialog = FileDialog()
            val clean = endings.map { it.trimStart('.') }.filter { it.isNotEmpty() }
            if (clean.isNotEmpty()) {
                val filter = FileFilter().apply {
                    setName(clean.joinToString(", ") { "*.$it" })
                    clean.forEach { addSuffix(it) }
                }
                dialog.setFilters(ListStore<FileFilter>(FileFilter.getType()).apply { append(filter) })
            }
            dialog.openMultiple(window, null) { result ->
                val files = runCatching {
                    val model = dialog.openMultipleFinish(result)
                    buildList {
                        for (i in 0 until model.getNItems()) {
                            val item = model.getItem(i) as? org.gnome.gio.File ?: continue
                            val path = item.getPath()?.toString() ?: continue
                            add(File(path))
                        }
                    }
                }.getOrDefault(emptyList())
                if (waiting.isActive) waiting.resume(files)
            }
        }
    }

    override suspend fun saveFile(name: String): File? = suspendCancellableCoroutine { waiting ->
        GLib.idleAddOnce {
            FileDialog().apply { setInitialName(name) }.let { dialog ->
                dialog.save(window, null) { result ->
                    val file = runCatching { dialog.saveFinish(result)?.getPath()?.toString()?.let(::File) }.getOrNull()
                    if (waiting.isActive) waiting.resume(file)
                }
            }
        }
    }

    /** In a Flatpak the folder is lent to the app, for good, under a path of its own. */
    override suspend fun chooseFolder(initial: File?): File? = suspendCancellableCoroutine { waiting ->
        GLib.idleAddOnce {
            val dialog = FileDialog()
            initial?.takeIf { it.isDirectory }?.let { dialog.setInitialFolder(org.gnome.gio.File.forPath(it.path)) }
            dialog.selectFolder(window, null) { result ->
                val folder = runCatching { dialog.selectFolderFinish(result)?.getPath()?.toString()?.let(::File) }.getOrNull()
                if (waiting.isActive) waiting.resume(folder)
            }
        }
    }

    override fun pathOf(folder: File): String = runCatching {
        val said = Files.getFileAttributeView(folder.toPath(), UserDefinedFileAttributeView::class.java)
        ByteBuffer.allocate(said.size(LENT_FROM)).let { said.read(LENT_FROM, it); String(it.array()).trimEnd('\u0000') }
    }.getOrDefault(folder.path)

    override val noPointer = NoPointer

    override fun videoShape(wide: Double) = shape.set(wide)
    override val fitsVideo get() = shape.fits

    override fun keepAwake(on: Boolean) {
        GLib.idleAddOnce {
            // After its end the app has given that back already, and GTK crashes when it is asked once more.
            if (!app.getIsRegistered()) return@idleAddOnce
            if (on && inhibitCookie == 0) {
                inhibitCookie = app.inhibit(window, setOf(ApplicationInhibitFlags.IDLE, ApplicationInhibitFlags.SUSPEND), "Playing video")
            } else if (!on && inhibitCookie != 0) {
                app.uninhibit(inhibitCookie)
                inhibitCookie = 0
            }
        }
    }

    override fun notify(id: String, title: String, body: String) {
        GLib.idleAddOnce {
            // The sidebar counts them already.
            if (window.isActive()) return@idleAddOnce
            app.sendNotification(id, Notification(title).apply { setBody(body); setDefaultAction("app.$ALERTS") })
        }
    }

    override fun mediaSession(now: MediaNow?, controls: MediaControls?) = mpris.update(now, controls)

    override fun mediaSeeked(positionMs: Long) = mpris.seeked(positionMs)
}
