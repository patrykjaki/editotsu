package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime

/** How long each picture takes while a title opens over a full page and closes again. A window has 16 ms for one. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal fun smoothness(state: AppState) {
    val rows = List(6) { row ->
        List(25) { Media(anime = Anime(totalEpisodes = 12), id = 1000 * (row + 1) + it, name = "Title $row $it", nameRomaji = "Title $row $it", userPreferredName = "Title $row $it", isAdult = false) }
    }
    rows.flatten().forEach { state.details[it.id] = Load.Done(it); state.mine[it.id] = Mine(it).copy(status = "CURRENT") }
    val scene = ImageComposeScene(1180, 780, Density(1f), coroutineContext = Turns) {
        EditotsuTheme(state.look, mac = true) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                val pages = rememberSaveableStateHolder()
                AnimatedContent(state.opened.lastOrNull() as? Opened.Title, transitionSpec = { pageChange(if (targetState == null) -1 else 1, false) }) { title ->
                    CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalPage provides this, LocalApp provides state) {
                        pages.SaveableStateProvider(title?.media?.id ?: 0) {
                            if (title != null) TitlePage(state, title)
                            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 60.dp)) {
                                items(rows.size) { CoverRow("Row $it", rows[it], "row $it", state::open) }
                            }
                        }
                    }
                }
            }
        }
    }
    var time = 0L
    fun frames(count: Int) = List(count) {
        time += 16_000_000L
        val from = System.nanoTime()
        Turns.take()
        scene.render(time).close()
        ((System.nanoTime() - from) / 1_000_000).toInt().also { took -> if (took < 16) Thread.sleep(16L - took) }
    }
    frames(20)
    repeat(3) { round ->
        state.open(rows[round % 2][round], "row ${round % 2} ${rows[round % 2][round].id}")
        val into = frames(18)
        frames(6)
        state.back()
        val back = frames(18)
        frames(6)
        println("smooth $round into $into back $back")
    }
    scene.close()
}
