package ani.dantotsu

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Resources
import ani.dantotsu.util.Logger
import kotlinx.coroutines.flow.MutableSharedFlow
import java.awt.Desktop
import java.net.URI

// What the shared code calls by name and a computer does differently. The Android versions are in App.kt and Functions.kt.

object App {
    var instance: Application? = null

    val context: Context? get() = instance

    fun currentContext(): Context? = instance
    fun currentActivity(): Activity? = null
}

/** The application object of the pretend phone, with the app's own texts. */
class DesktopApplication : Application() {
    private val texts = object : Resources(DesktopApplication::class.java.classLoader) {
        override fun getString(id: Int): String = this@DesktopApplication.getString(id)
        override fun getString(id: Int, vararg formatArgs: Any?): String = getString(id).format(*formatArgs)
        override fun getText(id: Int): CharSequence = getString(id)
        override fun getStringArray(id: Int): Array<String> = R.LISTS.getValue(id)
        override fun getQuantityString(id: Int, quantity: Int): String = getStringArray(id)[if (quantity == 1) 0 else 1]
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
            getQuantityString(id, quantity).format(*formatArgs)
    }

    override fun getResources(): Resources = texts
}

object BuildConfig {
    const val DEBUG = false
    const val VERSION_NAME = "2.0.0"
    const val VERSION_CODE = 20000000
    const val APPLICATION_ID = "ani.editotsu.desktop"

    /** Blank hides the MyAnimeList sign-in, as in a build of the Android app without it. */
    val MAL_CLIENT_ID: String get() = MalClientId.VALUE
}

/** Short messages for the person; the window shows them. */
val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

fun currContext(): Context? = App.currentContext()

fun currActivity(): Activity? = null

fun getAppString(res: Int): String = currContext()?.getString(res) ?: ""

fun snackString(s: String?, activity: Activity? = null, clipboard: String? = null, action: Pair<Int, () -> Unit>? = null) {
    s ?: return
    Logger.log(s)
    messages.tryEmit(s)
}

fun snackString(r: Int, activity: Activity? = null, clipboard: String? = null) = snackString(getAppString(r), activity, clipboard)

fun toast(string: String?) = snackString(string)

fun toast(res: Int) = snackString(res)

/** Being wrong costs a failed request that says so; asking the system would cost time on every one. */
@Suppress("UNUSED_PARAMETER")
fun isOnline(context: Context): Boolean = true

/** How this system opens a web page. Java's own way needs Java's windows. */
var browse: (String) -> Unit = { Desktop.getDesktop().browse(URI(it)) }

fun openLinkInBrowser(link: String?) {
    link ?: return
    tryWith { browse(link) }
}

/** The Android app goes back to the page that asked for the sign-in; a window is still there. */
object LoginReturn {
    @Suppress("UNUSED_PARAMETER")
    fun remember(context: Context) = Unit
}

/** Something on the lists has changed, so the pages that show them ask again. */
object Refresh {
    val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun all() {
        changes.tryEmit(Unit)
    }
}

/** Pages hear here that a request got through again. */
object MainActivity {
    object noInternet {
        fun online() = Unit
    }

    fun showNoInternet() = snackString(R.string.no_internet_connection)

    /** What the home page is made of has changed. */
    fun accountChanged() = Refresh.all()
}
