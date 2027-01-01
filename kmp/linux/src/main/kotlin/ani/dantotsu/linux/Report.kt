package ani.dantotsu.linux

import java.io.File
import org.gnome.adw.Adw
import org.gnome.gtk.Gtk

/** What worked and how fast, to be copied and sent back. Nothing about who uses the computer. */
class Report {
    var painter = "nothing drawn yet"
    var accent = "?"
    private val seen = linkedMapOf<String, Int>()
    private val troubles = mutableListOf<String>()
    private var last = 0L
    private val gaps = ArrayDeque<Long>()
    private val times = ArrayDeque<Long>()
    private var window = ""

    fun saw(what: String) { seen.merge(what, 1, Int::plus) }

    fun trouble(where: String, why: Throwable) {
        troubles += "$where: $why at ${why.stackTrace.firstOrNull { "dantotsu" in it.className }}"
        why.printStackTrace()
    }

    /** Called for every picture of the screen; only those count between which something moved. */
    fun frame(nanos: Long, moves: Boolean) {
        if (moves && last != 0L) gaps.keep(nanos - last)
        last = if (moves) nanos else 0L
    }

    fun drew(nanos: Long, page: String) {
        times.keep(nanos)
        window = page
    }

    private fun ArrayDeque<Long>.keep(value: Long) {
        if (size == 600) removeFirst()
        addLast(value)
    }

    private fun List<Long>.at(part: Float) = if (isEmpty()) "?" else "%.1f".format(sorted()[((size - 1) * part).toInt()] / 1_000_000f)

    override fun toString() = buildString {
        fun system(name: String) = System.getenv(name) ?: "?"
        val release = runCatching { File("/etc/os-release").readLines().first { it.startsWith("PRETTY_NAME=") }.substringAfter('=').trim('"') }.getOrDefault("?")
        appendLine("Editotsu Linux test 5")
        appendLine("System: $release, ${system("XDG_CURRENT_DESKTOP")}, ${system("XDG_SESSION_TYPE")}, Java ${Runtime.version()}, ${System.getProperty("os.arch")}")
        appendLine("GTK ${Gtk.getMajorVersion()}.${Gtk.getMinorVersion()}.${Gtk.getMicroVersion()}, libadwaita ${Adw.getMajorVersion()}.${Adw.getMinorVersion()}.${Adw.getMicroVersion()}")
        appendLine("Drawn by: $painter")
        appendLine("Accent colour: $accent")
        appendLine("Page: $window")
        appendLine("Between pictures, ms: half under ${gaps.at(0.5f)}, 95 % under ${gaps.at(0.95f)}, longest ${gaps.at(1f)} (last ${gaps.size})")
        appendLine("To draw one, ms: half under ${times.at(0.5f)}, 95 % under ${times.at(0.95f)}, longest ${times.at(1f)}")
        appendLine("Arrived: ${seen.entries.joinToString { "${it.key} ${it.value}" }.ifEmpty { "nothing yet" }}")
        troubles.forEach { appendLine("Trouble: $it") }
    }
}
