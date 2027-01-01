package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.time.ZonedDateTime
import javax.imageio.ImageIO
import org.jetbrains.skia.Bitmap

/** Use the actual card and title composables, with a solid test picture distinct from the banner. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal fun cardJourneys(to: File, folder: File, state: AppState) {
    fun image(name: String, color: Color) = File(folder, "$name.png").also { file ->
        val bitmap = BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB)
        bitmap.createGraphics().apply { this.color = color; fillRect(0, 0, 600, 600); dispose() }
        ImageIO.write(bitmap, "png", file)
    }.path
    val pink = image("poster", Color.MAGENTA)
    val media = Media(anime = Anime(totalEpisodes = 12), id = 77, name = "Harbour", nameRomaji = "Harbour",
        userPreferredName = "Harbour", isAdult = false, cover = pink, banner = image("banner", Color.BLACK))
    state.details[77] = Load.Done(media)
    val at = ZonedDateTime.now()
    val week = mapOf(at.toLocalDate() to listOf(Airing(media, "4", at)))
    state.put("week", Load.Done(week))
    state.mine[77] = Mine(media).copy(status = "CURRENT")
    fun measure(label: String, key: String, source: @Composable () -> Unit) {
        val scene = ImageComposeScene(1180, 780, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(state.look, mac = true) {
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    AnimatedContent(state.opened.lastOrNull() as? Opened.Title,
                        transitionSpec = { pageChange(if (targetState == null) -1 else 1, false) }) { title ->
                        CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalPage provides this, LocalApp provides state) {
                            if (title == null) Column(Modifier.fillMaxSize().padding(top = 88.dp)) { source() }
                            else TitlePage(state, title)
                        }
                    }
                }
            }
        }
        var time = 0L
        fun frame(count: Int, name: String? = null): Int {
            val frames = minOf(count, 20)
            repeat(frames) {
                time += count * 16_000_000L / frames
                Turns.take()
                scene.render(time).close()
                Thread.sleep(8)
            }
            return scene.render(time).use { picture ->
                if (name != null) to.resolve("$label-$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
                Bitmap.makeFromImage(picture).use { pixels ->
                    (0 until 780 step 6).maxOf { y ->
                        (0 until 1180 step 2).count { x ->
                            val c = pixels.getColor(x, y)
                            (c shr 16 and 255) > 150 && (c shr 8 and 255) < 90 && (c and 255) > 150
                        } * 2
                    }
                }
            }
        }
        try {
            val start = frame(55, "start")
            state.open(media, key)
            val into = List(9) { frame(2, if (it == 2) "into" else null) }
            val end = frame(48, "title")
            state.back()
            val back = List(9) { frame(2, if (it == 2) "back" else null) }
            val again = frame(48, "return")
            println("$label $start -> $into -> $end -> $back -> $again")
            check(start > 20 && end in 160..175 && kotlin.math.abs(again - start) <= 2)
            val between = (minOf(start, end) + 5)..(maxOf(start, end) - 5)
            check(listOf(into, back).all { samples -> samples.distinct().count { it in between } >= 2 })
        } finally { scene.close() }
    }
    measure("feed", "post 3") { LinkedCover(null, media.userPreferredName, pink, "post 3", 72.dp, 103.dp) {} }
    measure("row", "search all anime 77") { CoverRow("Anime", listOf(media), "search all anime", state::open) }
    measure("week", "week 77 $at 4") { Week(week, state, 0, true) }
    measure("list", "row ANIME Watching 77") {
        val lists = mapOf("Watching" to listOf(media))
        ListGrids(Kind.ANIME, state, lists, "Watching", listFilters(state, Kind.ANIME, lists, "Watching"), true) {}
    }
    measure("upcoming", "upcoming 77 4") { Box(Modifier.width(310.dp)) { Upcoming(state) } }
    measure("continue", "continue 77") { ContinueRow("Continue", listOf(media.copy(banner = pink)), state::open) }
}
