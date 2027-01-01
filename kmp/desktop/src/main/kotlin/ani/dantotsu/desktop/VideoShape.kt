package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import ani.dantotsu.util.Logger
import java.awt.Dimension
import java.awt.EventQueue
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import kotlin.math.abs
import kotlin.math.roundToInt

/** A place on the screen, in pixels. */
internal data class Edges(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    /** [wide] by [high] around the same middle, but not off [room]. */
    fun around(wide: Int, high: Int, room: Edges): Edges {
        val x = ((left + right - wide) / 2).coerceAtMost(room.right - wide).coerceAtLeast(room.left)
        val y = ((top + bottom - high) / 2).coerceAtMost(room.bottom - high).coerceAtLeast(room.top)
        return Edges(x, y, x + wide, y + high)
    }
}

/**
 * How large a window with a video is. The video is [shape] times as wide as high and at least [least] and at most [most] wide; beside it
 * the window has [across], and above and below it [down].
 */
internal class VideoRoom(private val shape: Double, private val across: Int, private val down: Int, least: Int, private val most: Int) {
    private val least = least.coerceAtMost(most)

    fun size(wide: Double): Pair<Int, Int> = wide.coerceIn(least.toDouble(), most.toDouble()).let { it.roundToInt() + across to (it / shape).roundToInt() + down }

    /** [asked] is where somebody pulls the window's edges to. [side] is the one they hold, in Windows' numbers: 1 left, 2 right, 3 top, 6 bottom, and their sums. */
    fun pulled(asked: Edges, side: Int): Edges {
        val byWidth = (asked.width - across).toDouble()
        val byHeight = (asked.height - down) * shape
        val (wide, high) = size(when (side) { LEFT, RIGHT -> byWidth; TOP, BOTTOM -> byHeight; else -> maxOf(byWidth, byHeight) })
        // The edges across from it stay where they are.
        val left = if (side % TOP == LEFT) asked.right - wide else asked.left
        val top = if (side in TOP until BOTTOM) asked.bottom - high else asked.top
        return Edges(left, top, left + wide, top + high)
    }

    companion object {
        const val LEFT = 1
        const val RIGHT = 2
        const val TOP = 3
        const val BOTTOM = 6
    }
}

/**
 * On Windows, gives the window the shape of the video in it, so that there are no black bars, and keeps it while somebody makes the window
 * larger or smaller. One that fills the screen or a part of it stays as large as it is. Used from the page's thread.
 */
class VideoShape(private val window: ComposeWindow, private val bar: TitleBar) {
    private val handle by lazy { MemorySegment.ofAddress(window.windowHandle) }
    private var usual: MemorySegment? = null

    /** How much wider than high the video is, 0 without one. */
    @Volatile private var shape = 0.0
    /** Somebody has the window in hand. */
    @Volatile private var held = false

    /** How large the window was before the video, at 100 %. */
    private var before: Pair<Double, Double>? = null

    /** True while the window follows the video. */
    var fits by mutableStateOf(false)
        private set

    fun set(wide: Double) {
        if (wide == shape) return
        shape = wide
        runCatching {
            if (wide > 0) listen()
            settle()
        }.onFailure { Logger.log("Video's shape: $it") }
    }

    /** How high the window is with a video that is [wide], both at 100 %; null without a video. */
    fun high(wide: Int): Int? = if (shape > 0) (wide / shape + down() / scale()).roundToInt() else null

    /** Brings the window in order: into the video's shape, or back to what it was. Not while it fills something or is held; then later. */
    fun settle() {
        val free = isFree()
        fits = shape > 0 && free
        if (!free || held) return
        if (shape > 0) fit() else before?.let { (wide, high) ->
            before = null
            val scale = scale()
            place(edges().around((wide * scale).roundToInt(), (high * scale).roundToInt(), room()))
            window.minimumSize = Dimension(640, 480)
        }
    }

    private fun fit() {
        val now = edges()
        val scale = scale()
        if (before == null) before = now.width / scale to now.height / scale
        val room = videoRoom()
        val (least, low) = room.size(0.0)
        window.minimumSize = Dimension((least / scale).toInt(), (low / scale).toInt())
        val (wide, high) = room.size((now.width - across()).toDouble())
        // A pixel more or less comes from rounding.
        if (wide != now.width || abs(high - now.height) > 1) place(now.around(wide, high, room()))
    }

    private fun videoRoom(): VideoRoom {
        val (across, down) = across() to down()
        val screen = room()
        // In the corner, over all others, it may be smaller.
        val least = (if (window.isAlwaysOnTop) 260 else 480) * scale()
        return VideoRoom(shape, across, down, least.toInt(), minOf(screen.width - across, ((screen.height - down) * shape).toInt()))
    }

    /** What the window has beside the page. Most of it can't be seen: there Windows lets the mouse take hold of the edge. */
    private fun across() = edges().width - page().width
    /** What it has above and below the video, with the strip for the title bar over the page. */
    private fun down() = edges().height - page().height + if (bar.ours) (TITLE_BAR.value * scale()).roundToInt() else 0

    private fun scale() = (dotsOf.invokeWithArguments(handle) as Int) / 96.0
    private fun edges() = read(16, 0) { rectOf.invokeWithArguments(handle, it) }
    private fun page() = read(16, 0) { pageOf.invokeWithArguments(handle, it) }

    /** The screen without the taskbar. The edges that can't be seen may reach over it. */
    private fun room(): Edges {
        val screen = read(40, 20) {
            it.set(JAVA_INT, 0, 40)
            aboutScreen.invokeWithArguments(screenOf.invokeWithArguments(handle, 2), it)
        }
        val unseen = across() / 2
        return Edges(screen.left - unseen, screen.top, screen.right + unseen, screen.bottom + unseen)
    }

    private fun read(bytes: Long, at: Long, ask: (MemorySegment) -> Unit) = Arena.ofConfined().use { arena -> arena.allocate(bytes, 4).also(ask).edges(at) }

    private fun MemorySegment.edges(at: Long = 0) = Edges(get(JAVA_INT, at), get(JAVA_INT, at + 4), get(JAVA_INT, at + 8), get(JAVA_INT, at + 12))

    private fun place(to: Edges) {
        // Neither raised nor brought to the front, and windows that belong to it stay where they are.
        move.invokeWithArguments(handle, MemorySegment.NULL, to.left, to.top, to.width, to.height, 0x214)
    }

    /** Not on the whole screen, where it has no frame, nor maximized, minimized or snapped to a part of the screen. */
    private fun isFree() = (styleOf.invokeWithArguments(handle, -16) as Long) and 0x00C00000L != 0L &&
        listOf(isZoomed, isIconic, isArranged).all { it.invokeWithArguments(handle) as Int == 0 }

    /** From the first video on, hears what Windows tells the window. */
    private fun listen() {
        if (usual != null) return
        val kind = MethodType.methodType(Long::class.java, MemorySegment::class.java, Int::class.java, Long::class.java, Long::class.java)
        val asked = Linker.nativeLinker().upcallStub(MethodHandles.lookup().bind(this, "asked", kind), FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG), Arena.global())
        usual = MemorySegment.ofAddress(styleOf.invokeWithArguments(handle, PROCEDURE) as Long)
        changeStyle.invokeWithArguments(handle, PROCEDURE, asked.address())
    }

    /** Called by Windows, on the window's thread. An error that got out of it would end the app. */
    @Suppress("unused")
    private fun asked(window: MemorySegment, what: Int, first: Long, second: Long): Long {
        val answer = runCatching { callBefore.invokeWithArguments(usual, window, what, first, second) as Long }.getOrDefault(0)
        when (what) {
            TAKEN -> held = true
            LET_GO, RESIZED -> {
                if (what == LET_GO) held = false
                // Also without a video: one that was snapped gets its old size back once it is let go.
                if (!held && (shape > 0 || before != null)) EventQueue.invokeLater { runCatching { settle() } }
            }
            PULLED -> if (shape > 0) runCatching {
                val asked = MemorySegment.ofAddress(second).reinterpret(16)
                videoRoom().pulled(asked.edges(), first.toInt()).run { listOf(left, top, right, bottom) }.forEachIndexed { at, edge -> asked.set(JAVA_INT, at * 4L, edge) }
                return 1
            }
        }
        return answer
    }

    private companion object {
        const val PROCEDURE = -4
        const val RESIZED = 0x5
        const val PULLED = 0x214
        const val TAKEN = 0x231
        const val LET_GO = 0x232

        val styleOf by lazy { Windows.user("GetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT) }
        val changeStyle by lazy { Windows.user("SetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG) }
        val callBefore by lazy { Windows.user("CallWindowProcW", JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG) }
        val move by lazy { Windows.user("SetWindowPos", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT) }
        val rectOf by lazy { Windows.user("GetWindowRect", JAVA_INT, ADDRESS, ADDRESS) }
        val pageOf by lazy { Windows.user("GetClientRect", JAVA_INT, ADDRESS, ADDRESS) }
        val dotsOf by lazy { Windows.user("GetDpiForWindow", JAVA_INT, ADDRESS) }
        val screenOf by lazy { Windows.user("MonitorFromWindow", ADDRESS, ADDRESS, JAVA_INT) }
        val aboutScreen by lazy { Windows.user("GetMonitorInfoW", JAVA_INT, ADDRESS, ADDRESS) }
        val isZoomed by lazy { Windows.user("IsZoomed", JAVA_INT, ADDRESS) }
        val isIconic by lazy { Windows.user("IsIconic", JAVA_INT, ADDRESS) }
        val isArranged by lazy { Windows.user("IsWindowArranged", JAVA_INT, ADDRESS) }
    }
}
