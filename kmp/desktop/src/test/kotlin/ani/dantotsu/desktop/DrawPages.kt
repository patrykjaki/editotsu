package ani.dantotsu.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.io.File
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private const val SCALE = 1.5f

fun main(args: Array<String>) {
    val to = File(args[0]).apply { mkdirs() }
    AndroidLayer.start(File(args[1]))
    val state = AppState(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    check(state.account == null)
    val look = Look("OCEAN", Look.DARK, black = false)
    state.change(look)

    /** Far enough into the animations that everything has arrived. */
    fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene((width * SCALE).toInt(), (height * SCALE).toInt(), Density(SCALE)) {
            EditotsuTheme(state.look, mac = true) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content) }
        }
        repeat(90) {
            scene.render(it * 33_000_000L).close()
            Thread.sleep(4)
        }
        val picture = scene.render(3_000_000_000L)
        to.resolve("$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
        scene.close()
        println("drew $name")
    }

    draw("settings-wide", 860, 600) { SettingsPage(state, 36.dp) }
    draw("settings-narrow", 390, 700) { SettingsPage(state, 0.dp) }
    state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
    draw("settings-light", 1200, 600) { SettingsPage(state, 36.dp) }
    state.change(look)
    val media = Media(anime = Anime(totalEpisodes = 13), id = 1, name = "Guitar Hero", nameRomaji = "Guitar Hero", userPreferredName = "Guitar Hero", isAdult = false)
    val mine = Mine("CURRENT", progress = 4, score = 80, private = false, favourite = false)
    draw("editor-wide", 1100, 720) { ListEditor(media, mine, state) {} }
    draw("editor-narrow", 390, 720) { CompositionLocalProvider(LocalPageStart provides 16.dp) { ListEditor(media, mine, state) {} } }
    exitProcess(0)
}
