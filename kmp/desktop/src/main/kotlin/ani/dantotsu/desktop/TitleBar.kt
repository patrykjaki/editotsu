package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import ani.dantotsu.util.Logger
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
import java.util.concurrent.ConcurrentHashMap

/** What Windows calls the places of a window. */
enum class Spot(val code: Long) { PAGE(1), TITLE(2), MINIMIZE(8), MAXIMIZE(9), TOP(12), TOP_LEFT(13), TOP_RIGHT(14), CLOSE(20) }

private val windowButtons = listOf(Spot.MINIMIZE, Spot.MAXIMIZE, Spot.CLOSE)

/**
 * The app draws its own title bar, as other Windows apps do. What lies where is asked by Windows itself: only so can the bar be dragged,
 * doubleclicked and snapped, and only so do the window layouts open over the middle button.
 */
class TitleBar(ours: Boolean = false) {
    /** True once the system has left the strip to the app. Until then there is Windows' own title bar above the page. */
    var ours by mutableStateOf(ours)
        private set
    /** The window button under the mouse, and the one that is held. */
    var over by mutableStateOf<Spot?>(null)
        private set
    var held by mutableStateOf<Spot?>(null)
        private set

    /** WinUI's sidebar with Windows' own title bar, once it is there. */
    var frame by mutableStateOf<WinFrame?>(null)
        private set
    /** True where nothing of it is drawn here: [frame] is there, or still on its way. */
    var framed by mutableStateOf(Windows.here && WinFrame.offered)
        private set

    /** In pixels of the window: the strip, the window's buttons, and what else in the strip takes the mouse. */
    @Volatile var strip = Rect.Zero
    val buttons = mutableStateMapOf<Spot, Rect>()
    val parts = mutableStateMapOf<String, Rect>()

    /** What is at [at]. The upper [edge] pixels make the window larger, unless it [fills] the screen. */
    fun spot(at: Offset, width: Float, edge: Float, fills: Boolean): Spot = when {
        !fills && at.y < edge && at.x < edge * 2 -> Spot.TOP_LEFT
        !fills && at.y < edge && at.x >= width - edge * 2 -> Spot.TOP_RIGHT
        !fills && at.y < edge -> Spot.TOP
        !strip.contains(at) -> Spot.PAGE
        else -> buttons.entries.firstOrNull { it.value.contains(at) }?.key ?: if (parts.values.any { it.contains(at) }) Spot.PAGE else Spot.TITLE
    }

    private var window = MemorySegment.NULL
    private var frameBefore = MemorySegment.NULL
    private val before = ConcurrentHashMap<Long, MemorySegment>()

    /** Leaves the strip to WinUI where the app was started with it. Without, or if that fails, the app draws it. */
    fun take(window: ComposeWindow, state: AppState) {
        fun draw(plain: Boolean) { framed = false; if (!plain) take(window.windowHandle) }
        if (!framed) return draw(plain = false)
        runCatching { WinFrame(state, window, ready = { frame = it; ours = true }, failed = ::draw) }.onFailure {
            Logger.log("WinUI: $it")
            draw(plain = false)
        }
    }

    /** Takes the strip over. If Windows doesn't let it, everything stays as it was. */
    private fun take(handle: Long) {
        if (!Windows.here || ours || System.getProperty("editotsu.titlebar") == "system") return
        runCatching {
            window = MemorySegment.ofAddress(handle)
            // First the page, which lies over the whole window: what it lets through comes to the frame.
            val page = callable("pageAsked")
            var child = near.invokeWithArguments(window, 5) as MemorySegment
            while (child.address() != 0L) {
                before[child.address()] = MemorySegment.ofAddress(styleOf.invokeWithArguments(child, PROCEDURE) as Long)
                changeStyle.invokeWithArguments(child, PROCEDURE, page.address())
                child = near.invokeWithArguments(child, 2) as MemorySegment
            }
            check(before.isNotEmpty()) { "no page in the window" }
            frameBefore = MemorySegment.ofAddress(styleOf.invokeWithArguments(window, PROCEDURE) as Long)
            val frame = callable("frameAsked")
            ours = true
            changeStyle.invokeWithArguments(window, PROCEDURE, frame.address())
            // Neither moved nor resized nor raised, only measured again.
            move.invokeWithArguments(window, MemorySegment.NULL, 0, 0, 0, 0, 0x37)
        }.onFailure {
            ours = false
            Logger.log("Title bar: $it")
        }
    }

    /** One of the two below, in a form that Windows can call. */
    internal fun callable(name: String): MemorySegment {
        val kind = MethodType.methodType(Long::class.java, MemorySegment::class.java, Int::class.java, Long::class.java, Long::class.java)
        return Linker.nativeLinker().upcallStub(MethodHandles.lookup().bind(this, name, kind), FunctionDescriptor.of(JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG), Arena.global())
    }

    // Both are called by Windows. An error that got out of them would end the app.

    @Suppress("unused")
    private fun pageAsked(page: MemorySegment, what: Int, first: Long, second: Long): Long {
        val through = -1L
        if (what == HIT && runCatching { at(second) != Spot.PAGE }.getOrDefault(false)) return through
        return passOn(before[page.address()] ?: return 0, page, what, first, second)
    }

    @Suppress("unused")
    private fun frameAsked(frame: MemorySegment, what: Int, first: Long, second: Long): Long =
        runCatching { answer(what, first, second) }.getOrNull() ?: passOn(frameBefore, frame, what, first, second)

    private fun passOn(to: MemorySegment, window: MemorySegment, what: Int, first: Long, second: Long) =
        runCatching { callBefore.invokeWithArguments(to, window, what, first, second) as Long }.getOrDefault(0)

    /** Null for what the window goes on answering as before. */
    private fun answer(what: Int, first: Long, second: Long): Long? {
        when (what) {
            MEASURE -> {
                if (first == 0L || !hasFrame()) return null
                // The edges at the sides and below stay Windows', only the strip on top becomes the page's.
                val lies = MemorySegment.ofAddress(second).reinterpret(16)
                val top = lies.get(JAVA_INT, 4)
                passOn(frameBefore, window, what, first, second)
                // A window that fills the screen reaches over its edge by the width of its frame.
                lies.set(JAVA_INT, 4, top + if (fills()) edge() else 0)
                return 0
            }
            HIT -> {
                val usual = passOn(frameBefore, window, what, first, second)
                if (usual != Spot.PAGE.code) return usual
                val spot = at(second)
                over = spot.takeIf { it in windowButtons }
                return spot.code
            }
            MOVE -> Arena.ofConfined().use { arena ->
                // Otherwise Windows doesn't say when the mouse has left.
                val ask = arena.allocate(24, 8)
                ask.set(JAVA_INT, 0, 24)
                ask.set(JAVA_INT, 4, 0x12)
                ask.set(ADDRESS, 8, window)
                tellWhenGone.invokeWithArguments(ask)
            }
            GONE -> { over = null; held = null }
            PRESS, PRESS_TWICE -> {
                EventQueue.invokeLater { closeMenu?.invoke() }
                held = windowButtons.find { it.code == first }
                if (held != null) return 0
            }
            RELEASE -> {
                val pressed = held
                held = null
                if (pressed != null) {
                    if (pressed.code == first) post.invokeWithArguments(window, COMMAND, command(pressed, fills()), 0L)
                    return 0
                }
            }
        }
        return null
    }

    /** What lies under a place on the screen, which Windows gives as two short numbers in one. */
    private fun at(screen: Long): Spot = Arena.ofConfined().use { arena ->
        if (!hasFrame()) return Spot.PAGE
        val point = arena.allocate(8, 4)
        point.set(JAVA_INT, 0, screen.toShort().toInt())
        point.set(JAVA_INT, 4, (screen shr 16).toShort().toInt())
        toPage.invokeWithArguments(window, point)
        val page = arena.allocate(16, 4)
        pageOf.invokeWithArguments(window, page)
        spot(Offset(point.get(JAVA_INT, 0).toFloat(), point.get(JAVA_INT, 4).toFloat()), page.get(JAVA_INT, 8).toFloat(), edge().toFloat(), fills())
    }

    private fun fills() = isZoomed.invokeWithArguments(window) as Int != 0
    /** Not on the whole screen, where the window has neither edges nor a title bar. */
    private fun hasFrame() = (styleOf.invokeWithArguments(window, -16) as Long) and 0x00C00000L != 0L

    private fun edge(): Int {
        val dots = dotsOf.invokeWithArguments(window) as Int
        return (measure.invokeWithArguments(33, dots) as Int) + (measure.invokeWithArguments(92, dots) as Int)
    }

    companion object {
        private const val PROCEDURE = -4
        private const val MEASURE = 0x83
        private const val HIT = 0x84
        private const val MOVE = 0xA0
        private const val PRESS = 0xA1
        private const val RELEASE = 0xA2
        private const val PRESS_TWICE = 0xA3
        private const val GONE = 0x2A2
        private const val COMMAND = 0x112

        fun command(button: Spot, fills: Boolean) = when (button) {
            Spot.MINIMIZE -> 0xF020L
            Spot.MAXIMIZE -> if (fills) 0xF120L else 0xF030L
            else -> 0xF060L
        }

        private val styleOf by lazy { Windows.user("GetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT) }
        private val changeStyle by lazy { Windows.user("SetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG) }
        private val callBefore by lazy { Windows.user("CallWindowProcW", JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG) }
        private val near by lazy { Windows.user("GetWindow", ADDRESS, ADDRESS, JAVA_INT) }
        private val move by lazy { Windows.user("SetWindowPos", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT) }
        private val post by lazy { Windows.user("PostMessageW", JAVA_INT, ADDRESS, JAVA_INT, JAVA_LONG, JAVA_LONG) }
        private val toPage by lazy { Windows.user("ScreenToClient", JAVA_INT, ADDRESS, ADDRESS) }
        private val pageOf by lazy { Windows.user("GetClientRect", JAVA_INT, ADDRESS, ADDRESS) }
        private val isZoomed by lazy { Windows.user("IsZoomed", JAVA_INT, ADDRESS) }
        private val dotsOf by lazy { Windows.user("GetDpiForWindow", JAVA_INT, ADDRESS) }
        private val measure by lazy { Windows.user("GetSystemMetricsForDpi", JAVA_INT, JAVA_INT, JAVA_INT) }
        private val tellWhenGone by lazy { Windows.user("TrackMouseEvent", JAVA_INT, ADDRESS) }
    }
}
