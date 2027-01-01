package ani.dantotsu.linux

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import ani.dantotsu.desktop.Account
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Frame
import ani.dantotsu.desktop.PanelOf
import ani.dantotsu.desktop.Suggestion
import ani.dantotsu.desktop.Tab
import ani.dantotsu.desktop.choose
import ani.dantotsu.extensions.AndroidLayer
import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.Surface

/** Stands in for GTK's loop. */
private object Loop : CoroutineDispatcher() {
    private val waiting = ArrayDeque<Runnable>()
    override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { synchronized(waiting) { waiting += block } }
    fun turn() { while (true) synchronized(waiting) { waiting.removeFirstOrNull() }?.run() ?: return }
}

private class TestFrame : Frame {
    var selected = Int.MIN_VALUE
    var canGoBack = false
    var tinted = false
    var appearanceMode = -1
    var panelOf: PanelOf? = null
    override fun account(account: Account?) = Unit
    override fun count(tab: Tab, number: Int) = Unit
    override fun suggest(suggestions: List<Suggestion>) = Unit
    override fun update(selected: Int, canGoBack: Boolean) { this.selected = selected; this.canGoBack = canGoBack }
    override fun panel(of: PanelOf?) { panelOf = of }
    override fun appearance(mode: Int) { appearanceMode = mode }
    override fun tint(colours: ColorScheme) { tinted = true }
    override fun focusSearch() = Unit
    override fun tabs(tabs: List<Tab>) = Unit
}

/** Plays through the real LinuxApp without GTK, on any system, and stops at the first thing that doesn't hold. */
fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    mainLoop = Loop

    val to = File(args[0]).apply { mkdirs() }
    val data = Files.createTempDirectory("editotsu-linux-try").toFile().apply { deleteOnExit() }
    AndroidLayer.start(data)

    val scope = CoroutineScope(SupervisorJob() + Loop)
    val state = AppState(scope)
    val look = SystemLook().apply { dark = true }
    val frame = TestFrame()
    val app = LinuxApp(state, look, frame) {}

    val page = Page(Loop, object : Host {
        override val clipboard = null
        override fun before(event: KeyEvent) = app.before(event)
        override fun after(event: KeyEvent) = app.after(event)
    }) { app.Content() }

    val surface = Surface.makeRasterN32Premul(1350, 900)
    page.resize(1350, 900, 1.5f)
    var nanos = 0L
    fun frames(count: Int, name: String? = null) {
        repeat(count) {
            nanos += 16_666_667L
            Loop.turn()
            surface.canvas.clear(0xFF1A1A1E.toInt())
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
    fun ok(what: String, holds: Boolean) { println("${if (holds) "ok   " else "WRONG"} $what"); if (!holds) exitProcess(1) }

    // 1. All sidebar icons convert to SVG cleanly.
    val tabIcons = listOf(
        "ic_round_home_24", "ic_round_movie_filter_24", "ic_round_import_contacts_24", "ic_round_calendar_today_24",
        "ic_round_playlist_play_24", "ic_round_view_list_24", "ic_round_comment_24", "ic_round_notifications_24",
    )
    tabIcons.forEach { ok("svg for $it", OwnIcons.svg(it).contains("<path")) }

    val odd = LinkHandler.command("/home/a b/100% \$fun/editotsu.sh")
    ok("a folder with odd letters starts: $odd", odd == "Exec=\"/home/a b/100%% \\\\\$fun/editotsu.sh\" %u")

    // 2. Initial draw feeds the frame.
    frames(15, "1-initial")
    ok("frame received tint", frame.tinted)
    ok("frame received appearance (${frame.appearanceMode})", frame.appearanceMode >= 0)
    ok("initial back button hidden", !frame.canGoBack)

    // 3. Open Settings via Frame.SETTINGS, verify light & dark rendering.
    state.choose(Frame.SETTINGS)
    frames(15, "2-settings-dark")
    ok("settings opened", state.inSettings)
    ok("back button shown in settings", frame.canGoBack)

    look.dark = false
    frames(10, "3-settings-light")
    look.dark = true
    frames(6)

    // 4. Escape leaves Settings.
    page.key(Key.Escape, true, 0, ctrl = false, alt = false, shift = false)
    page.key(Key.Escape, false, 0, ctrl = false, alt = false, shift = false)
    frames(12)
    ok("escape leaves settings", !state.inSettings && !frame.canGoBack)

    // 5. Two-finger swipe right leaves Settings.
    state.choose(Frame.SETTINGS)
    frames(12)
    val mid = Offset(700f, 450f)
    page.move(mid, entered = true)
    stroke(mid, Offset(-45f, 0f), 20)
    frames(40)
    ok("swipe back leaves settings", !state.inSettings)

    // 6. Pinch resizes covers.
    val before = state.zoom
    page.pinch(mid, Page.Step.BEGIN)
    repeat(10) { page.pinch(mid, Page.Step.MOVE, 1.03f); frames(1) }
    page.pinch(mid, Page.Step.END)
    frames(6)
    ok("pinch grows covers ($before -> ${state.zoom})", state.zoom > before * 1.1f)

    page.close()
    scope.cancel()
    exitProcess(0)
}
