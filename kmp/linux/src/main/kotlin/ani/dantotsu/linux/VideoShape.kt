package ani.dantotsu.linux

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt
import org.gnome.adw.ApplicationWindow
import org.gnome.gdk.Toplevel
import org.gnome.gdk.ToplevelState
import org.gnome.glib.GLib
import org.javagi.base.Out

/**
 * Gives the window the shape of the video in it, so that there are no black bars. It gets smaller for that, never larger: where a window
 * lies is up to the system, and a larger one could reach off the screen. Who pulls its edges afterwards decides, until the next shape.
 * [bar] is how high the header over the video is.
 */
class VideoShape(private val window: ApplicationWindow, private val bar: () -> Int) {
    /** How much wider than high the video is, 0 without one. */
    private var shape = 0.0

    /** What the window had before the video, what the video may use, and what it got of that. */
    private var before: Size? = null
    private var room: Size? = null
    private var given: Size? = null
    private var ours = false
    private var waits = false

    /** True while there is nothing beside the video. */
    var fits by mutableStateOf(false)
        private set

    /** How large the window is without a video. */
    val usual get() = before ?: size()

    init {
        listOf("default-width", "default-height", "maximized", "fullscreened").forEach { window.onNotify(it) { changed() } }
    }

    fun set(wide: Double) {
        if (wide == shape) return
        shape = wide
        if (wide > 0) {
            if (before == null) before = size().also { room = it }
            fit()
        } else {
            before?.let { resize(it) }
            before = null
            given = null
            fits = false
        }
    }

    private fun fit() {
        val (wide, high) = room ?: return
        // Then as soon as it is free again.
        given = null
        if (!isFree()) return
        val bar = bar()
        val width = minOf(wide.toDouble(), (high - bar) * shape).coerceAtLeast(LEAST)
        given = Size(width.roundToInt(), (width / shape).roundToInt() + bar).also(::resize)
        fits = true
    }

    /** The system first gives a window that no longer fills the screen the size it had before. */
    private fun fitSoon() {
        if (waits) return
        waits = true
        GLib.timeoutAddOnce(SETTLES_MS) {
            waits = false
            if (shape > 0) fit()
        }
    }

    private fun changed() {
        // GTK tells of the width and of the height one after the other.
        if (shape == 0.0 || ours) return
        val (wide, high) = size()
        if (!isFree()) fits = false
        else if (given == null) fitSoon()
        else {
            if (Size(wide, high) != given) room = Size(wide, high)
            // A pixel more or less comes from rounding.
            fits = abs(wide / shape - (high - bar())) <= 1.5
        }
    }

    /** GTK remembers this one while the window fills the screen. */
    private fun size(): Size {
        val (wide, high) = Out(0) to Out(0)
        window.getDefaultSize(wide, high)
        return Size(wide.get() ?: 0, high.get() ?: 0)
    }

    private fun resize(to: Size) {
        ours = true
        window.setDefaultSize(to.wide, to.high)
        ours = false
    }

    /** Not when it fills the screen or a part of it. */
    private fun isFree() = !window.isFullscreen() && !window.isMaximized() && (window.getSurface() as? Toplevel)?.getState().orEmpty().none { it in TILED }

    data class Size(val wide: Int, val high: Int)

    private companion object {
        /** The player's buttons need that much. */
        const val LEAST = 360.0
        const val SETTLES_MS = 200
        val TILED = setOf(ToplevelState.TILED, ToplevelState.TOP_TILED, ToplevelState.RIGHT_TILED, ToplevelState.BOTTOM_TILED, ToplevelState.LEFT_TILED)
    }
}
