package ani.dantotsu.linux

import java.io.File
import java.nio.file.Files
import org.gnome.gdk.Display
import org.gnome.gtk.IconTheme

/** The Android app's icons for GTK, which wants files. A system has only some of GNOME's, and which ones differs. */
object OwnIcons {
    private val viewport = Regex("android:viewport(Width|Height)=\"([^\"]+)\"")
    private val path = Regex("android:pathData=\"([^\"]+)\"")

    fun name(icon: String) = "editotsu-$icon-symbolic"

    fun svg(icon: String): String {
        val drawable = checkNotNull(javaClass.getResource("/drawable/$icon.xml")) { "no icon $icon" }.readText()
        val (width, height) = viewport.findAll(drawable).associate { it.groupValues[1] to it.groupValues[2] }.let { it.getValue("Width") to it.getValue("Height") }
        val paths = path.findAll(drawable).joinToString("") { "<path fill=\"#000000\" d=\"${it.groupValues[1]}\"/>" }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"16\" height=\"16\" viewBox=\"0 0 $width $height\">$paths</svg>"
    }

    fun add(display: Display, icons: List<String>) {
        val folder = Files.createTempDirectory("editotsu-icons").toFile().apply { deleteOnExit() }
        icons.forEach { File(folder, "${name(it)}.svg").apply { writeText(svg(it)); deleteOnExit() } }
        // Register the app icon in GTK's icon theme so AdwAboutDialog finds it even when run unpacked outside Flatpak.
        javaClass.getResourceAsStream("/ic_launcher-playstore.png")?.use { stream ->
            val bytes = stream.readBytes()
            val apps = File(folder, "hicolor/512x512/apps").apply { mkdirs(); deleteOnExit() }
            File(apps, "ani.editotsu.desktop.png").apply { writeBytes(bytes); deleteOnExit() }
            File(folder, "ani.editotsu.desktop.png").apply { writeBytes(bytes); deleteOnExit() }
        }
        IconTheme.getForDisplay(display).addSearchPath(folder.path)
    }
}
