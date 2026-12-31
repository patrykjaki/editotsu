package ani.dantotsu.linux

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerButton
import java.io.File
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import org.jetbrains.skia.Surface

/** Stands in for GTK's loop. */
private object Loop : CoroutineDispatcher() {
    private val waiting = ArrayDeque<Runnable>()
    override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { synchronized(waiting) { waiting += block } }
    fun turn() { while (true) synchronized(waiting) { waiting.removeFirstOrNull() }?.run() ?: return }
}

/** Plays through the test page the way the GTK window does, and stops at the first thing that doesn't do what it should. */
fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val to = File(args[0]).apply { mkdirs() }
    to.resolve("icon.svg").writeText(OwnIcons.svg("ic_round_edit_note_24"))
    val state = TestState()
    var typing = false
    val page = Page(Loop, object : Host {
        override val clipboard = null
        override fun typing(on: Boolean) { typing = on }
    }) { TestPage(state) }
    val surface = Surface.makeRasterN32Premul(1350, 900)
    page.resize(1350, 900, 1.5f)
    var nanos = 0L
    fun frames(count: Int, name: String? = null) {
        repeat(count) {
            nanos += 16_666_667L
            Loop.turn()
            surface.canvas.clear(0xFF222226.toInt())
            page.draw(surface.canvas, nanos)
            Thread.sleep(16)
        }
        if (name != null) to.resolve("$name.png").writeBytes(checkNotNull(surface.makeImageSnapshot().encodeToData()).bytes)
    }
    fun stroke(at: Offset, by: Offset, moves: Int) {
        page.stroke(at, Page.Step.BEGIN)
        repeat(moves) { page.stroke(at, Page.Step.MOVE, by); frames(1) }
        page.stroke(at, Page.Step.END)
    }
    fun click(at: Offset) {
        page.move(at); frames(1)
        page.press(at, PointerButton.Primary, true); frames(2)
        page.press(at, PointerButton.Primary, false); frames(4)
    }
    fun ok(what: String, holds: Boolean) { println("${if (holds) "ok   " else "WRONG"} $what"); if (!holds) exitProcess(1) }

    val row = Offset(700f, 250f)
    page.move(row, entered = true)
    frames(10, "1-rows")
    stroke(row, Offset(25f, 0f), 12); frames(90, "2-row-moved")
    ok("a row moves with two fingers (at ${state.row.firstVisibleItemIndex})", state.row.firstVisibleItemIndex > 0)
    ok("and stops at a cover", state.row.layoutInfo.visibleItemsInfo.any { it.offset == 0 })
    page.pinch(row, Page.Step.BEGIN); repeat(10) { page.pinch(row, Page.Step.MOVE, 1.03f); frames(1) }; page.pinch(row, Page.Step.END); frames(5, "3-pinched")
    ok("a pinch makes covers bigger (${state.size})", state.size > 1.2f)
    val before = state.size
    val below = Offset(row.x, 35f)
    page.pinch(below, Page.Step.BEGIN); repeat(10) { page.pinch(below, Page.Step.MOVE, 0.98f); frames(1) }; page.pinch(below, Page.Step.END); frames(5)
    ok("also where no covers are (${state.size})", state.size < before * 0.9f)

    click(row); frames(5, "4-opened")
    ok("a click opens a cover", state.opened != null)
    val above = Offset(700f, 200f)
    stroke(above, Offset(-7f, 0f), 20); frames(1, "5-half-back"); frames(60)
    ok("a short slow stroke to the right stays", state.opened != null)
    stroke(above, Offset(-45f, 0f), 18); frames(60)
    ok("a long one goes back", state.opened == null)

    click(row); frames(5)
    val inner = Offset(700f, 650f)
    page.move(inner); stroke(inner, Offset(-60f, 0f), 25); frames(60)
    ok("over a row the fingers move the row and not the page", state.opened != null)
    state.show(Part.TYPING); frames(5)
    click(Offset(400f, 115f)); frames(5)
    ok("a text field asks for typing", typing)
    page.write("ą"); page.compose("´"); page.compose(""); page.write("ęśżź"); frames(3)
    ok("letters arrive: ${state.written}", state.written == "ąęśżź")
    page.key(Key.Backspace, true, 0, ctrl = false, alt = false, shift = false); frames(3, "6-typed")
    ok("backspace takes one away: ${state.written}", state.written == "ąęśż")
    exitProcess(0)
}
