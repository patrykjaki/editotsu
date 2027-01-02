@file:OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)

package ani.dantotsu.linux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.SetComposingTextCommand
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.navigationevent.NavigationEventInput
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.skia.Canvas

/** What the page wants from the window it is in. */
interface Host {
    fun pointer(icon: PointerIcon) {}

    /** Whether a text field is being typed into. */
    fun typing(on: Boolean) {}

    /** Whether the page wants two fingers as it gets a mouse wheel, instead of scrolling with them. */
    val fingersTurn get() = false

    /** Whether one finger does the same where nothing takes it: 1 for the same way, -1 for the other one, 0 for not at all. */
    val fingerTurns get() = 0f
    val clipboard: Clipboard?

    /** Hears what is on the page, for a screen reader. */
    val reader: PlatformContext.SemanticsOwnerListener? get() = null

    /** Keys that the page doesn't get, and those it had no use for. */
    fun before(event: KeyEvent) = false
    fun after(event: KeyEvent) = false
}

/**
 * A Compose page without a window of its own: it draws where it is told to and hears of mouse, trackpad and keys from outside.
 * All of it on one thread, the one of [dispatcher]. Places are in pixels.
 */
class Page(dispatcher: CoroutineDispatcher, private val host: Host, content: @Composable () -> Unit) : AutoCloseable {
    init {
        registerSkikoComposeImplementation()
    }

    private var typing: PlatformTextInputMethodRequest? = null
    private var stale = true
    private var closed = false
    private var buttons = PointerButtons()
    private var touched = false
    private var turns = false

    /** Where a finger came down and when, where it was last, and whether it goes through the video by now: to the side, or up and down. */
    private var from = Offset.Zero
    private var since = 0L
    private var last = Offset.Zero
    private var pulls = false
    private var aside = false

    /** Whether something on the page used the last thing that a mouse or a finger did. */
    private var taken = false

    /** Whether the window is the one in front. */
    var inFront by mutableStateOf(true)
    private var room by mutableStateOf(IntSize.Zero)

    /** What a dialog waits for to close. Compose's own windows tell it, and this isn't one of them. */
    private val back = object : NavigationEventInput() {
        var heard = false
            private set

        override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) { heard = hasEnabledHandlers }

        fun press() = heard.also { if (it) dispatchOnBackCompleted() }
    }

    private val context = object : PlatformContext.Empty() {
        override val windowInfo = object : WindowInfo {
            override val isWindowFocused get() = inFront
            override val containerSize get() = room
        }
        override val clipboard get() = host.clipboard ?: super.clipboard
        override val semanticsOwnerListener get() = host.reader
        override fun setPointerIcon(pointerIcon: PointerIcon) = host.pointer(pointerIcon)
        override suspend fun startInputMethod(request: PlatformTextInputMethodRequest): Nothing {
            typing = request
            host.typing(true)
            try {
                awaitCancellation()
            } finally {
                if (typing === request) {
                    typing = null
                    host.typing(false)
                }
            }
        }
    }
    private val recomposer = FrameRecomposer(dispatcher) { stale = true }
    private val scene = CanvasLayersComposeScene(recomposer, platformContext = context, invalidateLayout = { stale = true }, invalidateDraw = { stale = true })

    private val backs get() = context.architectureComponentsOwner.navigationEventDispatcherOwner.navigationEventDispatcher

    init {
        backs.addInput(back)
        scene.setContent {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) taken = awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed } }
            }) { content() }
        }
    }

    /** Whether there is anything new to draw. */
    val changed get() = !closed && (stale || recomposer.hasPendingWork())

    fun resize(width: Int, height: Int, scale: Float) {
        val size = IntSize(width, height)
        if (closed || scene.size == size && scene.density.density == scale) return
        scene.density = Density(scale)
        scene.size = size
        room = size
        stale = true
    }

    fun draw(canvas: Canvas, nanos: Long) {
        stale = false
        recomposer.performFrame(nanos)
        scene.measureAndLayout()
        scene.draw(canvas.asComposeCanvas())
    }

    // GTK takes the mouse away from the page once a finger is there. To Compose that would be the end of the touch.
    fun move(at: Offset, entered: Boolean = false) { if (!touched) send(if (entered) PointerEventType.Enter else PointerEventType.Move, at) }
    fun leave(at: Offset) { if (!touched) send(PointerEventType.Exit, at) }

    fun press(at: Offset, button: PointerButton, down: Boolean) {
        buttons = PointerButtons(isPrimaryPressed = down && button == PointerButton.Primary, isSecondaryPressed = down && button == PointerButton.Secondary)
        send(if (down) PointerEventType.Press else PointerEventType.Release, at, button = button)
    }

    /** Notches of a mouse wheel. */
    fun wheel(at: Offset, by: Offset) = send(PointerEventType.Scroll, at, scroll = by)

    /** Two fingers on a trackpad, from touching it to letting go. What they do is settled when they touch it. */
    fun stroke(at: Offset, step: Step, by: Offset = Offset.Zero) {
        if (step == Step.BEGIN) turns = host.fingersTurn
        if (!turns) send(when (step) { Step.BEGIN -> PointerEventType.PanStart; Step.MOVE -> PointerEventType.PanMove; Step.END -> PointerEventType.PanEnd }, at, pan = by)
        else if (step == Step.MOVE) wheel(at, Offset(part(by.x), part(by.y)))
    }

    /** So many pixels as parts of a notch. Never a whole one, by which the page knows a mouse. */
    private fun part(pixels: Float): Float {
        val notches = pixels / scene.density.density / NOTCH
        return if (notches != 0f && notches % 1f == 0f) notches * 0.999f else notches
    }

    /** [by] how much two fingers moved apart since the last time, 1 for not at all. */
    fun pinch(at: Offset, step: Step, by: Float = 1f) =
        send(when (step) { Step.BEGIN -> PointerEventType.ScaleStart; Step.MOVE -> PointerEventType.ScaleChange; Step.END -> PointerEventType.ScaleEnd }, at, scale = by)

    /** One finger on a touch screen. */
    fun touch(at: Offset, step: Step) {
        if (step == Step.BEGIN) { from = at; since = System.nanoTime(); pulls = false; taken = true }
        if (pulls) return pull(at, step)
        // One that was let go of can still be on the screen.
        if (closed || step != Step.BEGIN && !touched) return
        touched = step != Step.END
        scene.sendPointerEvent(
            when (step) { Step.BEGIN -> PointerEventType.Press; Step.MOVE -> PointerEventType.Move; Step.END -> PointerEventType.Release },
            // The mouse is 0. The novel reader asks for the button.
            listOf(ComposeScenePointer(PointerId(1), at, pressed = touched, type = PointerType.Touch)), PointerButtons(isPrimaryPressed = touched), timeMillis = System.nanoTime() / 1_000_000,
        )
        // What a list or the time bar took stays theirs, and on a video one that was held still first makes the video faster.
        val gone = at - from
        if (step != Step.MOVE || host.fingerTurns == 0f || taken || gone.getDistance() < PULLS * scene.density.density || System.nanoTime() - since > HELD) return
        letGo()
        pulls = true
        aside = abs(gone.x) > abs(gone.y)
        last = at
    }

    /** The player and the novel reader know this from a trackpad. */
    private fun pull(at: Offset, step: Step) {
        val by = (at - last) * host.fingerTurns
        last = at
        if (step == Step.MOVE) wheel(from, if (aside) Offset(part(by.x), 0f) else Offset(0f, part(by.y)))
        else { pulls = false; leave(from) }
    }

    /** What the finger was about to do doesn't happen. */
    fun letGo() {
        pulls = false
        if (closed || !touched) return
        touched = false
        scene.cancelPointerInput()
    }

    enum class Step { BEGIN, MOVE, END }

    private companion object {
        /** In dp, the same as the readers count for one. */
        const val NOTCH = 10f

        /** In dp, further than a list needs to know that it is scrolled. */
        const val PULLS = 24f

        /** In nanoseconds, as long as the player waits before it goes faster. */
        const val HELD = 450_000_000L
    }

    /** False when nothing on the page wanted it. */
    fun key(key: Key, down: Boolean, codePoint: Int, ctrl: Boolean, alt: Boolean, shift: Boolean): Boolean {
        val event = KeyEvent(key, if (down) KeyEventType.KeyDown else KeyEventType.KeyUp, codePoint, isCtrlPressed = ctrl, isAltPressed = alt, isShiftPressed = shift)
        val leaves = down && (key == Key.Escape || key == Key.DirectionLeft && alt)
        return !closed && (host.before(event) || scene.sendKeyEvent(event) || leaves && closeDialog() || host.after(event))
    }

    /** False when none is open. */
    fun closeDialog() = !closed && back.press()

    fun write(text: String) = typing?.onEditCommand?.invoke(listOf(CommitTextCommand(text, 1)))

    /** A letter that isn't finished, as after a dead key. */
    fun compose(text: String) = typing?.onEditCommand?.invoke(listOf(SetComposingTextCommand(text, 1)))

    private fun send(type: PointerEventType, at: Offset, scroll: Offset = Offset.Zero, pan: Offset = Offset.Zero, scale: Float = 1f, button: PointerButton? = null) {
        // A window that closes still tells that the mouse has left it.
        if (closed) return
        scene.sendPointerEvent(
            type, at, scroll, System.nanoTime() / 1_000_000, buttons = buttons, button = button, scaleGestureFactor = scale, panGestureOffset = pan,
        )
    }

    override fun close() {
        closed = true
        backs.removeInput(back)
        scene.close()
        recomposer.close()
    }
}
