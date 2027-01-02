package ani.dantotsu.linux

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.gnome.gio.BusType
import org.gnome.gio.DBusCallFlags
import org.gnome.gio.DBusConnection
import org.gnome.gio.DBusSignalFlags
import org.gnome.gio.Gio
import org.gnome.glib.Variant

/**
 * The colours of KDE's desktop, for an app that follows the system. Libadwaita only takes whether it is dark from there, and the
 * nearest of its own nine accents. Plasma's portal tells all of them, also inside of Flatpak.
 */
class Plasma private constructor(private val bus: DBusConnection) {
    class Colours(private val of: Map<String, Map<String, Color>>, accent: Color?) {
        val page = of("View", "BackgroundNormal")
        val words = of("View", "ForegroundNormal")
        val pale = of("View", "ForegroundInactive")
        val side = of("Window", "BackgroundNormal")
        val raised = of("Window", "BackgroundAlternate")
        val button = of("Button", "BackgroundNormal")
        val accent = accent ?: of("Selection", "BackgroundNormal")
        val onAccent = of("Selection", "ForegroundNormal")
        val bad = of("View", "ForegroundNegative")
        val dark get() = page.luminance() < 0.5f

        private fun of(set: String, role: String) = of.getValue(set).getValue(role)

        fun on(scheme: ColorScheme): ColorScheme {
            val chosen = accent.copy(alpha = 0.3f).compositeOver(side)
            return scheme.copy(
                primary = accent, onPrimary = onAccent, surfaceTint = accent, error = bad,
                primaryContainer = chosen, onPrimaryContainer = words, secondaryContainer = chosen, onSecondaryContainer = words,
                background = page, onBackground = words, surface = page, onSurface = words, onSurfaceVariant = pale,
                surfaceContainerLowest = page, surfaceContainerLow = side, surfaceContainer = side, surfaceContainerHigh = raised, surfaceContainerHighest = button,
                outline = words.copy(alpha = 0.3f).compositeOver(side), outlineVariant = words.copy(alpha = 0.2f).compositeOver(side),
            )
        }
    }

    /** Null while Plasma hasn't told any. */
    var colours by mutableStateOf<Colours?>(null)
        private set

    private fun read() {
        val all = bus.callSync(
            PORTAL, PATH, SETTINGS, "ReadAll", Variant.tuple(arrayOf(Variant.strv(arrayOf("$KDE*", APPEARANCE)))), null, DBusCallFlags.NONE, 1000, null,
        ).getChildValue(0).entries()
        val accent = all[APPEARANCE]?.entries()?.get("accent-color")?.variant?.let { Color(it.double(0), it.double(1), it.double(2)) }
        val sets = all.filterKeys { it.startsWith(SET) }.entries.associate { (name, set) -> name.removePrefix(SET) to set.entries().mapNotNull { (role, value) -> colour(value.variant.getString(null))?.let { role to it } }.toMap() }
        colours = runCatching { Colours(sets, accent) }.getOrNull()
    }

    companion object {
        private const val PORTAL = "org.freedesktop.portal.Desktop"
        private const val PATH = "/org/freedesktop/portal/desktop"
        private const val SETTINGS = "org.freedesktop.portal.Settings"
        private const val APPEARANCE = "org.freedesktop.appearance"
        private const val KDE = "org.kde.kdeglobals."
        private const val SET = "${KDE}Colors:"

        val here = System.getenv("XDG_CURRENT_DESKTOP").orEmpty().split(':').any { it == "KDE" }

        fun follow(): Plasma? = if (!here) null else runCatching {
            Plasma(Gio.busGetSync(BusType.SESSION, null)).apply {
                read()
                bus.signalSubscribe(PORTAL, SETTINGS, "SettingChanged", PATH, null, DBusSignalFlags.NONE) { _, _, _, _, _, _ -> runCatching { read() } }
            }
        }.onFailure { it.printStackTrace() }.getOrNull()

        private fun Variant.entries(): Map<String, Variant> = (0 until nChildren()).associate { at -> getChildValue(at).let { it.getChildValue(0).getString(null) to it.getChildValue(1) } }
        private fun Variant.double(at: Long) = getChildValue(at).double.toFloat()
        private fun colour(words: String) = words.split(',').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size >= 3 }?.let { (red, green, blue) -> Color(red, green, blue) }

        /** Breeze's shapes: smaller corners, lower bars, bare window buttons and lines around what one can write into. */
        const val STYLE = """
            :root { --window-radius: 5px; --dialog-radius: 5px; --card-radius: 5px; --sidebar-backdrop-color: var(--sidebar-bg-color); }
            headerbar { min-height: 38px; }
            headerbar > windowhandle > box { border-bottom: 1px solid color-mix(in srgb, currentColor 15%, transparent); }
            windowcontrols > button > image { background: none; }
            windowcontrols > button.close:hover > image { background-color: var(--destructive-bg-color); color: white; }
            button, menubutton > button, entry, .navigation-sidebar > row, popover.menu modelbutton { border-radius: 5px; }
            popover > contents { border-radius: 5px; }
            entry, .search { background-color: var(--view-bg-color); box-shadow: inset 0 0 0 1px color-mix(in srgb, currentColor 25%, transparent); }
            .navigation-sidebar > row { min-height: 28px; }
            .navigation-sidebar > row:selected { background-color: color-mix(in srgb, var(--accent-bg-color) 30%, transparent); box-shadow: inset 0 0 0 1px var(--accent-bg-color); }
        """
    }
}
