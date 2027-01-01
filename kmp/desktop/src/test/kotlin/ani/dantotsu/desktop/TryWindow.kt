package ani.dantotsu.desktop

import androidx.compose.ui.window.application
import java.io.File

/** The real window with a folder of its own and no account, to try what only a real window does: a folder to use */
fun main(vararg args: String) {
    System.setProperty("apple.awt.application.appearance", "system")
    startApp(File(args[0]).apply { mkdirs() })
    application { Editotsu() }
}
