package ani.dantotsu.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.time.ZonedDateTime
import javax.imageio.ImageIO

/** The cover of a title flies from a card of the calendar into its page and back again, instead of being gone at once. */
internal fun journeys(to: File, folder: File, state: AppState) {
    val cover = File(folder, "pink.png")
    val banner = File(folder, "grey.png")
    ImageIO.write(BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB), "png", banner)
    ImageIO.write(BufferedImage(230, 328, BufferedImage.TYPE_INT_RGB).apply { createGraphics().run { color = Color(255, 0, 255); fillRect(0, 0, 230, 328) } }, "png", cover)
    val now = ZonedDateTime.now()
    val media = Media(anime = Anime(totalEpisodes = 13), id = 77, name = "Guitar Hero", nameRomaji = "Guitar Hero", userPreferredName = "Guitar Hero", isAdult = false, cover = cover.absolutePath, banner = banner.absolutePath)
    val airing = Airing(media, "4", now)
    state.put("week", Load.Done((0L..6L).associate { now.toLocalDate().plusDays(it) to if (it == 0L) listOf(airing) else emptyList() }))
    state.details[77] = Load.Done(media)
    state.select(Tab.CALENDAR)
    val app = ImageComposeScene(1180, 780, Density(1f), coroutineContext = Turns) { EditotsuTheme(state.look, mac = true) { App(state, systemSidebar = true) } }
    var at = 0L
    /** The cover's width after [count] frames. */
    fun wide(count: Int, name: String? = null): Int {
        repeat(count) { at += 16_000_000L; Turns.take(); app.render(at).close(); Thread.sleep(6) }
        val picture = app.render(at)
        if (name != null) to.resolve("$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
        val pixels = org.jetbrains.skia.Bitmap.makeFromImage(picture)
        fun pink(x: Int, y: Int) = pixels.getColor(x, y).let { (it shr 16 and 255) > 150 && (it shr 8 and 255) < 90 && (it and 255) > 150 }
        return (60 until 780 step 4).maxOf { y -> (0 until 1180 step 2).count { x -> pink(x, y) } * 2 }
    }
    val small = wide(80, "journey-0-calendar")
    state.open(media, "calendar 77 ${airing.at} 4")
    val into = List(8) { wide(2, "journey-1-into-$it") }
    val large = wide(80, "journey-2-page")
    state.back()
    val home = List(8) { wide(2, "journey-3-home-$it") }
    val again = wide(80, "journey-4-calendar")
    println("cover $small wide, then $into, on its page $large, back $home, $again at the end")
    check(small in 40..80 && large > 140 && again == small) { "the cover isn't where it belongs" }
    for ((way, seen) in listOf("into" to into, "home" to home)) check(seen.count { it in small + 8..large - 8 } >= 2) { "$way: the cover jumps" }
    app.close()
    println("ok: the cover flies there and back")
}
