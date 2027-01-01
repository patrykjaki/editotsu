package ani.dantotsu.desktop

import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.settings.saving.PrefManager
import java.io.File
import kotlin.system.exitProcess

private const val COUNT = "test_count"

/** With `write` it saves as often as it can until it is stopped, with `end` it saves once and ends at once, otherwise it says what is there. */
fun main(args: Array<String>) {
    AndroidLayer.start(File(args[0]))
    val before = PrefManager.getCustomVal(COUNT, -1)
    when (args[1]) {
        "write" -> generateSequence(before + 1) { it + 1 }.forEach { PrefManager.setCustomVal(COUNT, it); Thread.sleep(1) }
        "end" -> { PrefManager.setCustomVal(COUNT, before + 1000); exitProcess(0) }
        else -> println("count $before")
    }
}
