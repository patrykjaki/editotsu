package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.sections.RowList
import java.io.File
import kotlin.system.exitProcess

/** Rows are pulled with a made-up mouse: to another place, out of the shown ones and back. What can't be hidden stays, and everything is saved. */
@OptIn(InternalComposeUiApi::class)
fun main(args: Array<String>) {
    val folder = File(args[0]).apply { mkdirs() }
    AndroidLayer.start(folder)
    var bad = 0
    fun same(what: String, is_: Any?, should: Any?) {
        if (is_ == should) return
        bad++
        println("$what: $is_ instead of $should")
    }

    var order = listOf("home", "two", "three", "phone", "four", "five")
    var hidden = listOf("five")
    val pieces = Pieces<String>({ it }, load = { RowList(order, hidden, keepsPlace = true) }, save = { order = it.order; hidden = it.hidden }, here = { it != "phone" }, canHide = { it != "home" })
    val scene = ImageComposeScene(600, 420, Density(1f)) {
        EditotsuTheme(Look(theme = "PURPLE", mode = Look.DARK, black = false), mac = true) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Box(Modifier.padding(20.dp)) { Arranger(pieces) } } }
    }
    var at = 0L
    fun frames(number: Int) = repeat(number) { scene.render(at); at += 16_666_667 }
    fun pull(from: Float, to: Float, picture: String? = null) {
        val x = 200f
        fun send(type: PointerEventType, y: Float, down: Boolean) =
            scene.sendPointerEvent(type, Offset(x, y), timeMillis = at / 1_000_000, buttons = PointerButtons(isPrimaryPressed = down), button = PointerButton.Primary.takeIf { type != PointerEventType.Move })
        send(PointerEventType.Move, from, false); frames(2)
        send(PointerEventType.Press, from, true); frames(1)
        for (step in 1..20) { send(PointerEventType.Move, from + (to - from) * step / 20, true); frames(1) }
        picture?.let { File(folder, it).writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes) }
        send(PointerEventType.Release, to, false)
        frames(90)
    }
    fun row(index: Int) = 20f + 52f * index + 26f
    frames(10)
    pull(row(0), row(2), "held.png")
    same("pulled down", order, listOf("two", "three", "home", "phone", "four", "five"))
    pull(row(3), row(0))
    same("pulled up", order.filter { it != "phone" }, listOf("four", "two", "three", "home", "five"))
    // Shown: four two three home, then the heading, then five.
    pull(row(1), row(4) + 44f)
    same("pulled out", hidden.toSet(), setOf("two", "five"))
    val shown = { order.filter { it !in hidden && it != "phone" } }
    same("left", shown(), listOf("four", "three", "home"))
    pull(row(2), row(4) + 44f, "refused.png")
    same("home stays", "home" in hidden, false)
    val first = hidden.first()
    pull(row(3) + 44f, row(0), "back.png")
    same("pulled back", shown().first(), first)
    same("phone's part is still there", order.toSet(), setOf("home", "two", "three", "phone", "four", "five"))
    val before = shown()
    scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown)); frames(2)
    scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown, isAltPressed = true)); frames(30)
    same("by key", shown(), before.toMutableList().apply { add(1, removeAt(0)) })

    SidebarTabs.reset()
    same("sidebar at first", SidebarTabs.load().shown, Tab.entries - Tab.SEARCH)
    SidebarTabs.save(listOf(Tab.FEED, Tab.HOME, Tab.ANIME_LIST))
    same("sidebar", SidebarTabs.load().shown, listOf(Tab.FEED, Tab.HOME, Tab.ANIME_LIST))
    SidebarTabs.save(listOf(Tab.FEED))
    same("sidebar keeps home", SidebarTabs.load().shown.toSet(), setOf(Tab.FEED, Tab.HOME))
    SidebarTabs.start = Tab.FEED
    same("start", SidebarTabs.start, Tab.FEED)
    SidebarTabs.save(listOf(Tab.HOME, Tab.MANGA))
    same("start that is hidden", SidebarTabs.start, Tab.HOME)
    println("arranging: $bad bad")
    exitProcess(if (bad == 0) 0 else 1)
}
