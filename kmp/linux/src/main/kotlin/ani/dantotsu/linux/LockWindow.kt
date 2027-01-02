package ani.dantotsu.linux

import ani.dantotsu.R
import ani.dantotsu.desktop.DesktopLock
import ani.dantotsu.desktop.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.gnome.adw.Application
import org.gnome.adw.ApplicationWindow
import org.gnome.adw.Clamp
import org.gnome.adw.HeaderBar
import org.gnome.adw.PasswordEntryRow
import org.gnome.adw.PreferencesGroup
import org.gnome.adw.StatusPage
import org.gnome.adw.ToolbarView
import org.gnome.gtk.Align
import org.gnome.gtk.Box
import org.gnome.gtk.Button
import org.gnome.gtk.Orientation

/** Asks for the password before anything of the app is there. Closing it ends the app. */
internal class LockWindow(app: Application, private val lock: DesktopLock, private val open: () -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + GtkMainDispatcher)
    private val asks = text(R.string.desktop_app_lock_enter_password)
    private val field = PasswordEntryRow().apply {
        setTitle(text(R.string.desktop_app_lock_field))
        onChanged { removeCssClass("error"); button.setSensitive(!busy && getText().isNotEmpty()) }
        onEntryActivated { submit() }
    }
    private val button: Button = Button.withLabel(text(R.string.desktop_app_lock_unlock)).apply {
        setHalign(Align.CENTER)
        setSensitive(false)
        addCssClass("pill")
        addCssClass("suggested-action")
        onClicked { submit() }
    }
    private val page = StatusPage().apply {
        setIconName(APP_ID)
        setTitle("Editotsu")
        setDescription(asks)
        setChild(Clamp().apply {
            setMaximumSize(360)
            setChild(Box(Orientation.VERTICAL, 24).apply {
                append(PreferencesGroup().apply { add(field) })
                append(button)
            })
        })
    }
    private val window = ApplicationWindow(app).apply {
        setTitle("Editotsu")
        setDefaultSize(460, 560)
        setSizeRequest(360, 300)
        setContent(ToolbarView().apply {
            addTopBar(HeaderBar().apply { setShowTitle(false) })
            setContent(page)
        })
        onCloseRequest { scope.cancel(); false }
    }
    private var busy = false

    fun present() {
        window.present()
        field.grabFocus()
    }

    private fun submit() {
        val entered = field.getText()
        if (busy || entered.isEmpty()) return
        busy = true
        button.setSensitive(false)
        scope.launch {
            if (withContext(Dispatchers.IO) { lock.matches(entered) }) {
                open()
                window.close()
                return@launch
            }
            field.setText("")
            field.addCssClass("error")
            page.setDescription(text(R.string.desktop_lock_failed))
            field.grabFocus()
            // Nobody should be able to try one after another.
            delay(1200)
            busy = false
            button.setSensitive(field.getText().isNotEmpty())
        }
    }
}
