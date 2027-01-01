package ani.dantotsu.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

/**
 * Starts the app without a window, an account or the person's own folder and leaves again. Java learns from it which classes a start
 * needs and keeps them ready in a file, and it says how long the parts of a start take.
 */
object Rehearsal {
    fun run(folder: File): Nothing {
        val begin = ProcessHandle.current().info().startInstant().map { it.toEpochMilli() }.orElse(System.currentTimeMillis())
        fun tell(part: String) = println("start: $part after ${System.currentTimeMillis() - begin} ms")
        tell("main")
        startApp(folder)
        tell("settings")
        val state = AppState(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        tell("state")
        // Where the app draws too. A timer of a page goes off there, and on a slow computer it did so in the middle of a picture.
        SwingUtilities.invokeAndWait {
            val scene = ImageComposeScene(1180, 780, Density(1f)) {
                EditotsuTheme(state.look, mac = true) { App(state, systemSidebar = true) }
            }
            var frame = 0L
            fun draw(times: Int) = repeat(times) { scene.render(frame++ * 16_000_000L).close() }
            draw(1)
            tell("first picture")
            // What one comes across in the first minute, so that it is ready as well.
            val title = Media(anime = Anime(), id = 1, name = "Title", nameRomaji = "Title", userPreferredName = "Title", isAdult = false)
            state.rows[Kind.ANIME] = Load.Done(mapOf("row" to List(8) { title.copy(id = it + 1) }))
            draw(20)
            state.openSettings()
            draw(20)
            state.back()
            draw(10)
            scene.close()
        }
        exitProcess(0)
    }
}
