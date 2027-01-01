package ani.dantotsu.linux

import ani.dantotsu.desktop.WindowSystem
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.gio.ListStore
import org.gnome.glib.GLib
import org.gnome.gtk.ApplicationInhibitFlags
import org.gnome.gtk.FileDialog
import org.gnome.gtk.FileFilter

/** What pages need from GTK: clipboard, file picker, hidden cursor, and keeping the screen awake during playback. */
class GtkWindows(private val app: Application, private val window: ApplicationWindow) : WindowSystem {
    private var inhibitCookie = 0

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

    override val noPointer = NoPointer

    override fun keepAwake(on: Boolean) {
        GLib.idleAddOnce {
            if (on && inhibitCookie == 0) {
                inhibitCookie = app.inhibit(window, setOf(ApplicationInhibitFlags.IDLE, ApplicationInhibitFlags.SUSPEND), "Playing video")
            } else if (!on && inhibitCookie != 0) {
                app.uninhibit(inhibitCookie)
                inhibitCookie = 0
            }
        }
    }
}
