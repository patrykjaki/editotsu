package ani.dantotsu.desktop

import androidx.compose.ui.window.application
import java.awt.Window
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.system.exitProcess

/** The real window with a folder of its own and no account, to try what only a real window does: a folder to use, and "shape" to check how it takes a video's shape */
fun main(vararg args: String) {
    System.setProperty("apple.awt.application.appearance", "system")
    startApp(File(args[0]).apply { mkdirs() })
    if (args.getOrNull(1) == "shape") thread { checkShape() }
    application { Editotsu() }
}

private fun checkShape() {
    val library = SymbolLookup.libraryLookup(File(System.getProperty("compose.application.resources.dir"), "libMacChrome.dylib").toPath(), Arena.global())
    val shape = Linker.nativeLinker().downcallHandle(library.findOrThrow("editotsu_chrome_video_shape"), FunctionDescriptor.ofVoid(JAVA_DOUBLE))
    fun size() = Window.getWindows().first { it.isShowing }.size
    Thread.sleep(6_000)
    val before = size()
    val good = listOf(16 / 9.0, 4 / 3.0, 2.39).all { wide ->
        shape.invokeWithArguments(wide)
        Thread.sleep(1_500)
        size().also { println("$wide: ${it.width}x${it.height}") }.let { abs(it.width / wide - it.height) <= 2 }
    }
    val float = Linker.nativeLinker().downcallHandle(library.findOrThrow("editotsu_chrome_float"), FunctionDescriptor.ofVoid(JAVA_BOOLEAN))
    fun place() = Window.getWindows().first { it.isShowing }.bounds
    val large = place()
    float.invokeWithArguments(true)
    Thread.sleep(1_500)
    val small = place()
    float.invokeWithArguments(false)
    Thread.sleep(1_500)
    val back = place()
    // Leaving the video from the corner gives the old window back too.
    float.invokeWithArguments(true)
    Thread.sleep(1_500)
    val floats = small.width in 260..440 && small.x > large.x && back == large
    println("large $large, small $small, back $back: ${if (floats) "all right" else "WRONG"}")
    shape.invokeWithArguments(0.0)
    Thread.sleep(1_500)
    val after = size()
    println("before ${before.width}x${before.height}, after ${after.width}x${after.height}: ${if (good && floats && before == after) "all right" else "WRONG"}")
    exitProcess(if (good && floats && before == after) 0 else 1)
}
