package ani.dantotsu.linux

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.suspendCancellableCoroutine
import org.gnome.gdk.ButtonEvent
import org.gnome.gdk.EventType
import org.gnome.gdk.Gdk
import org.gnome.gdk.InputSource
import org.gnome.gdk.ModifierType
import org.gnome.gdk.ScrollEvent
import org.gnome.gdk.ScrollRelativeDirection
import org.gnome.gdk.ScrollUnit
import org.gnome.gdk.Texture
import org.gnome.glib.GLib
import org.gnome.graphene.Point
import org.gnome.graphene.Rect
import org.gnome.graphene.Size
import org.gnome.gtk.ContentFit
import org.gnome.gtk.EventControllerKey
import org.gnome.gtk.EventControllerLegacy
import org.gnome.gtk.EventControllerMotion
import org.gnome.gtk.EventControllerScroll
import org.gnome.gtk.EventControllerScrollFlags
import org.gnome.gtk.GestureLongPress
import org.gnome.gtk.GestureZoom
import org.gnome.gtk.IMMulticontext
import org.gnome.gtk.Picture
import org.gnome.gtk.Snapshot
import org.gnome.gtk.Widget
import org.javagi.base.Out

/** Runs things on GTK's thread. */
object GtkLoop : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) { GLib.idleAddOnce { block.run() } }
}

/** For a mouse that is in the way of a video. */
object NoPointer : PointerIcon

/** A widget that shows [app]. [back] is asked for by the mouse's back button. */
class PageWidget(private val report: Report, private val plain: Boolean, private val app: LinuxApp, private val back: () -> Boolean) {
    val widget = Picture().apply {
        setContentFit(ContentFit.FILL)
        setCanShrink(true)
        setHexpand(true)
        setVexpand(true)
        setFocusable(true)
    }
    private val letters = IMMulticontext()
    private val keys = EventControllerKey()
    private var typing = false
    private var painter: Painter? = null
    private val pictures = ArrayDeque<Texture>()
    private var scale = 1f
    private var mouse = Offset.Zero

    private val page = Page(GtkLoop, object : Host {
        override fun pointer(icon: PointerIcon) = widget.setCursorFromName(
            when (icon) {
                PointerIcon.Text -> "text"
                PointerIcon.Hand -> "pointer"
                PointerIcon.Crosshair -> "crosshair"
                NoPointer -> "none"
                else -> null
            },
        )

        override fun typing(on: Boolean) {
            typing = on
            keys.setImContext(if (on) letters else null)
            if (on) letters.focusIn() else { letters.reset(); letters.focusOut() }
        }

        override val fingersTurn get() = app.fingersTurn
        override val fingerTurns get() = app.fingerTurns
        override val clipboard = SystemClipboard(widget)
        override fun before(event: KeyEvent) = app.before(event)
        override fun after(event: KeyEvent) = app.after(event)
    }) { app.Content() }

    var inFront by page::inFront

    /** Where the mouse is, in GTK's own measure. */
    val pointer get() = mouse / scale

    fun close() = page.close()

    fun closeDialog() = page.closeDialog()

    init {
        widget.addTickCallback { _, clock -> frame(clock.getFrameTime() * 1000); true }
        listenToMouse()
        listenToTouch()
        listenToTrackpad()
        listenToKeys()
    }

    private fun frame(nanos: Long) {
        val window = widget.getNative()?.getSurface() ?: return
        val (width, height) = widget.getWidth() to widget.getHeight()
        if (width == 0 || height == 0) return
        // The real one, such as 1.25; the widget's own is rounded up.
        scale = window.getScale().toFloat()
        // At 125 % the widget can begin and end in the middle of the screen's pixels, which would blur every letter. So the page
        // covers all pixels the widget touches, and is laid exactly onto them.
        val (left, top) = origin()
        val (x0, y0) = floor(left * scale + NEARLY) to floor(top * scale + NEARLY)
        val across = (ceil((left + width) * scale - NEARLY) - x0).toInt()
        val down = (ceil((top + height) * scale - NEARLY) - y0).toInt()
        val lies = Rect().init(x0 / scale - left, y0 / scale - top, across / scale, down / scale)
        page.resize(across, down, scale)
        report.frame(nanos, page.changed)
        if (!page.changed) return
        fun draw(painter: Painter) = painter.paint(across, down) { page.draw(it, nanos) }
        val began = System.nanoTime()
        val picture = painter?.let(::draw) ?: run {
            val chip = if (plain) null else runCatching { ChipPainter(window).let { it to draw(it) } }.onFailure { report.trouble("graphics chip", it) }.getOrNull()
            val (first, picture) = chip ?: PlainPainter(if (plain) "as asked" else "the graphics chip didn't work").let { it to draw(it) }
            painter = first
            report.painter = first.name
            picture
        }
        // Not as a scaled texture: GTK brings those to 100 % first and enlarges that again.
        val laid = Snapshot().apply { appendTexture(picture, lies) }.toPaintable(Size(width.toFloat(), height.toFloat()))
        widget.setPaintable(laid)
        // Java would let go of them only at its next cleaning, and knows nothing of how big they are.
        pictures += picture
        if (pictures.size > KEPT) pictures.removeFirst().runDispose()
        report.drew(System.nanoTime() - began, "$width x $height at $scale, from $left, $top, drawn as $across x $down")
    }

    /** Where the widget begins in the window's surface, shadows included. */
    private fun origin(): Pair<Float, Float> {
        val native = widget.getNative() ?: return 0f to 0f
        val (x, y) = Out(0.0) to Out(0.0)
        native.getSurfaceTransform(x, y)
        val at = Point()
        return if (widget.computePoint(native as Widget, Point(0f, 0f), at)) (at.readX() + (x.get() ?: 0.0).toFloat()) to (at.readY() + (y.get() ?: 0.0).toFloat()) else 0f to 0f
    }

    private fun listenToMouse() {
        val moves = EventControllerMotion()
        // GTK lets a finger enter and leave as if it were a mouse, and what it only passed would stay lit.
        fun finger() = moves.getCurrentEventDevice()?.getSource() == InputSource.TOUCHSCREEN
        fun moved(x: Double, y: Double, entered: Boolean) {
            if (finger()) return
            mouse = Offset(x.toFloat(), y.toFloat()) * scale
            page.move(mouse, entered)
        }
        moves.onEnter { x, y -> moved(x, y, entered = true) }
        moves.onMotion { x, y -> moved(x, y, entered = false) }
        moves.onLeave { if (!finger()) page.leave(mouse) }
        widget.addController(moves)
        val clicks = EventControllerLegacy()
        clicks.onEvent { event ->
            val down = event?.getEventType() == EventType.BUTTON_PRESS
            if (event is ButtonEvent && (down || event.getEventType() == EventType.BUTTON_RELEASE)) {
                if (down) widget.grabFocus()
                when (event.getButton()) {
                    1 -> page.press(mouse, PointerButton.Primary, down)
                    3 -> page.press(mouse, PointerButton.Secondary, down)
                    8 -> if (down) { report.saw("back button"); back() }
                }
            }
            false
        }
        widget.addController(clicks)
    }

    /** One finger is the page's own. Two of them pinch, as on a trackpad. */
    private fun listenToTouch() {
        val touches = EventControllerLegacy()
        var fingers = 0
        var selects = false
        touches.onEvent { event ->
            val step = when (event?.getEventType()) {
                EventType.TOUCH_BEGIN -> Page.Step.BEGIN
                EventType.TOUCH_UPDATE -> Page.Step.MOVE
                EventType.TOUCH_END -> Page.Step.END
                EventType.TOUCH_CANCEL -> { fingers = 0; selects = false; page.letGo(); return@onEvent true }
                else -> return@onEvent false
            }
            val (x, y) = Out(0.0) to Out(0.0)
            event.getPosition(x, y)
            val (left, top) = origin()
            val at = Offset((x.get() ?: 0.0).toFloat() - left, (y.get() ?: 0.0).toFloat() - top) * scale
            if (step == Page.Step.BEGIN) fingers++
            if (step == Page.Step.BEGIN && fingers == 1) {
                report.saw("touch")
                widget.grabFocus()
                // The mouse points at nothing while somebody touches the screen. A menu opens at the finger.
                page.leave(mouse)
                mouse = at
            }
            if (fingers > 1) {
                // What is between them stays there.
                if (step == Page.Step.BEGIN && fingers == 2) mouse = (mouse + at) / 2f
                selects = false
                page.letGo()
            } else if (selects && step == Page.Step.END) {
                selects = false
                page.touch(at, step)
                // Right at the finger are the handles of what is selected, which would take the press.
                openMenu(at + Offset(0f, BELOW * scale))
            } else page.touch(at, step)
            if (step == Page.Step.END) fingers--
            true
        }
        widget.addController(touches)
        // As everywhere in GNOME, holding a finger still is the right button.
        val held = GestureLongPress().apply { setTouchOnly(true) }
        held.onPressed { _, _ ->
            // A video has no menu, and goes faster while it is held.
            if (app.onVideo) return@onPressed
            // The page selects the word below the finger, and more of them as it moves. The menu is for what is selected in the end.
            if (app.onNovel) selects = true else openMenu(mouse)
        }
        widget.addController(held)
    }

    private fun openMenu(at: Offset) {
        page.letGo()
        page.press(at, PointerButton.Secondary, true)
        page.press(at, PointerButton.Secondary, false)
        page.leave(at)
    }

    private fun listenToTrackpad() {
        val scroll = EventControllerScroll().apply { setFlags(EventControllerScrollFlags.BOTH_AXES) }
        var stroke = false
        scroll.onScrollBegin { stroke = true; report.saw("trackpad begin"); page.stroke(mouse, Page.Step.BEGIN) }
        scroll.onScroll { x, y ->
            // Who scrolls naturally carries a page along. A video has nothing to carry: it goes on to the right, and up is louder.
            val turned = app.onVideo && (scroll.getCurrentEvent() as? ScrollEvent)?.getRelativeDirection() == ScrollRelativeDirection.INVERTED
            val by = Offset(x.toFloat(), y.toFloat()) * if (turned) -1f else 1f
            if (scroll.getUnit() == ScrollUnit.WHEEL) { report.saw("wheel"); page.wheel(mouse, by) }
            else {
                report.saw(if (stroke) "trackpad move" else "trackpad move without a begin")
                page.stroke(mouse, Page.Step.MOVE, by * scale)
            }
            true
        }
        scroll.onScrollEnd { stroke = false; report.saw("trackpad end"); page.stroke(mouse, Page.Step.END) }
        widget.addController(scroll)

        val pinch = GestureZoom()
        var last = 1f
        pinch.onBegin { last = 1f; report.saw("pinch begin"); page.pinch(mouse, Page.Step.BEGIN) }
        pinch.onScaleChanged { now -> page.pinch(mouse, Page.Step.MOVE, now.toFloat() / last); last = now.toFloat(); report.saw("pinch") }
        pinch.onEnd { report.saw("pinch end"); page.pinch(mouse, Page.Step.END) }
        widget.addController(pinch)
    }

    private fun listenToKeys() {
        letters.setClientWidget(widget)
        letters.onCommit { report.saw("typing"); page.write(it) }
        letters.onPreeditChanged {
            val text = Out<String>()
            letters.getPreeditString(text, null, null)
            if (!text.get().isNullOrEmpty()) report.saw("unfinished letters")
            page.compose(text.get().orEmpty())
        }
        fun send(value: Int, state: Set<ModifierType>, down: Boolean): Boolean {
            val alt = ModifierType.ALT_MASK in state
            val known = keyOf(value) ?: return false
            return page.key(known, down, Gdk.keyvalToUnicode(value), ModifierType.CONTROL_MASK in state, alt, ModifierType.SHIFT_MASK in state)
        }
        keys.onKeyPressed { value, _, state -> send(value, state, true) }
        keys.onKeyReleased { value, _, state -> send(value, state, false) }
        widget.addController(keys)
    }
}

/** Less than any real distance, more than what rounding gets wrong. */
private const val NEARLY = 0.01f

/** In dp, how far below a finger the menu for selected words opens. */
private const val BELOW = 40f

private val letterKeys = listOf(
    Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M,
    Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z,
)

/** GTK's numbers of the keys. Letters only arrive here when no text field is being typed into, or together with Ctrl. */
private fun keyOf(value: Int): Key? = when (value) {
    0xFF08 -> Key.Backspace
    0xFF09, 0xFE20 -> Key.Tab
    0xFF0D, 0xFF8D -> Key.Enter
    0xFF1B -> Key.Escape
    0xFF50 -> Key.MoveHome
    0xFF51 -> Key.DirectionLeft
    0xFF52 -> Key.DirectionUp
    0xFF53 -> Key.DirectionRight
    0xFF54 -> Key.DirectionDown
    0xFF55 -> Key.PageUp
    0xFF56 -> Key.PageDown
    0xFF57 -> Key.MoveEnd
    0xFFFF -> Key.Delete
    0x20 -> Key.Spacebar
    '['.code -> Key.LeftBracket
    ']'.code -> Key.RightBracket
    '+'.code -> Key.Plus
    '='.code -> Key.Equals
    '-'.code -> Key.Minus
    0xFFAB -> Key.NumPadAdd
    0xFFAD -> Key.NumPadSubtract
    ','.code -> Key.Comma
    0xFFC2 -> Key.F5
    0xFFC6 -> Key.F9
    0xFFC8 -> Key.F11
    in '0'.code..'9'.code -> digitKeys[value - '0'.code]
    else -> letterKeys.getOrNull((value or 0x20) - 'a'.code)
}

private val digitKeys = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

/** GTK's clipboard, as Java's own needs X11. Only text. */
@OptIn(ExperimentalComposeUiApi::class)
private class SystemClipboard(private val widget: Picture) : Clipboard {
    override suspend fun getClipEntry(): ClipEntry? = suspendCancellableCoroutine { waiting ->
        val clipboard = widget.getClipboard()
        clipboard.readTextAsync(null) { result ->
            val text = runCatching { clipboard.readTextFinish(result) }.getOrNull()
            waiting.resume(text?.let { ClipEntry(StringSelection(it)) })
        }
    }

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        val text = (clipEntry?.nativeClipEntry as? Transferable)?.takeIf { it.isDataFlavorSupported(DataFlavor.stringFlavor) }?.getTransferData(DataFlavor.stringFlavor) as? String
        widget.getClipboard().setText(text.orEmpty())
    }
}
