package ani.dantotsu.linux

import ani.dantotsu.util.Logger
import java.io.File
import kotlin.concurrent.thread

/**
 * Makes the system bring links such as the one that ends AniList's sign-in back to the app, and shows it among the other apps.
 * A Flatpak does that by itself; this is for a folder that was only unpacked.
 */
object LinkHandler {
    private const val ENTRY = "$APP_ID.desktop"

    private const val EXEC = "Exec=editotsu "

    /** Starts [path] with the words in [with], and quotes it as the desktop entry specification wants it. */
    fun command(path: String, with: String = "%u") = "Exec=\"" + path.replace(Regex("""[\\"`$]""")) { "\\" + it.value }.replace("\\", "\\\\").replace("%", "%%") + "\" $with"

    fun register() {
        // Set by editotsu.sh.
        val start = System.getProperty("editotsu.start") ?: return
        if (File("/.flatpak-info").exists()) return
        thread(name = "link handler", isDaemon = true) {
            runCatching {
                val share = System.getenv("XDG_DATA_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".local/share")
                val entry = share.resolve("applications/$ENTRY")
                val wanted = resource(ENTRY).decodeToString().lines().joinToString("\n") { if (it.startsWith(EXEC)) command(start, it.removePrefix(EXEC)) else it }
                // Another folder than last time, or the first time.
                if (entry.exists() && entry.readText() == wanted) return@thread
                entry.parentFile.mkdirs()
                entry.writeText(wanted)
                share.resolve("icons/hicolor/512x512/apps/$APP_ID.png").apply { parentFile.mkdirs() }.writeBytes(resource("ic_launcher-playstore.png"))
                run("update-desktop-database", entry.parent)
                run("xdg-mime", "default", ENTRY, "x-scheme-handler/editotsu")
            }.onFailure { Logger.log("Links won't come back to the app: $it") }
        }
    }

    private fun resource(name: String) = checkNotNull(javaClass.getResourceAsStream("/$name")) { "no $name" }.use { it.readBytes() }

    private fun run(vararg command: String) {
        runCatching { ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() }
    }
}
