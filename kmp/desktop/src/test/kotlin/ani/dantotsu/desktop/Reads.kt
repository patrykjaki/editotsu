package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import ani.dantotsu.desktop.reader.Leaf
import ani.dantotsu.desktop.reader.ReaderPage
import ani.dantotsu.desktop.reader.Side
import ani.dantotsu.desktop.reader.key
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import ani.dantotsu.settings.CurrentReaderSettings.Layouts
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.sun.net.httpserver.HttpServer
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

private const val ID = 999_000_222
private const val PAGES = 9
private const val WIDE = 5
private const val BROKEN = "3/8"

private class MadeUpManga(private val address: String) : HttpSource() {
    override val baseUrl = address
    override val name = "Made up"
    override val lang = "en"
    override val supportsLatest = false
    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) =
        MangasPage(listOf(SManga.create().apply { url = "/band"; title = "Made Up Band" }), false)
    override suspend fun getMangaDetails(manga: SManga) = manga
    override suspend fun getChapterList(manga: SManga) = (12 downTo 1).flatMap { number ->
        (if (number == 4) listOf("Evening Club", "Another Group") else listOf("Evening Club")).map { group ->
            SChapter.create().apply {
                url = "/$number"; name = "Chapter $number: ${listOf("Tea first", "A song for the spring", "Nobody tunes the bass", "The long way home")[number % 4]}"
                chapter_number = number.toFloat(); scanlator = group; date_upload = System.currentTimeMillis() - (13 - number) * 3 * 86_400_000L
            }
        }
    }
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        Thread.sleep(150)
        return (1..PAGES).map { Page(it - 1, "", "$address${chapter.url}/$it") }
    }
}

/** Panels, a speech bubble and its number, with paper around them. */
private fun page(chapter: Int, number: Int): ByteArray {
    val wide = if (number == WIDE) 1800 else 900
    val high = 1300
    val surface = Surface.makeRasterN32Premul(wide, high)
    val on: Canvas = surface.canvas.apply { clear(Color.WHITE) }
    val line = Paint().apply { color = Color.BLACK; mode = PaintMode.STROKE; strokeWidth = 5f; isAntiAlias = true }
    val edge = 60f
    val tops = if (number % 2 == 0) listOf(0f, 0.38f, 1f) else listOf(0f, 0.6f, 1f)
    tops.zipWithNext { from, to ->
        val top = edge + from * (high - 2 * edge) + 8
        val end = edge + to * (high - 2 * edge) - 8
        val box = Rect.makeLTRB(edge, top, wide - edge, end)
        on.drawRect(box, Paint().apply { color = listOf(0xFFE4E4E4, 0xFFBDBDBD, 0xFFF4F4F4, 0xFF8C8C8C)[(number + chapter + (from * 10).toInt()) % 4].toInt() })
        on.save(); on.clipRect(box)
        for (at in 0..40) on.drawLine(wide * 0.7f, top + 60, wide * at / 40f * 1.6f - wide * 0.3f, end, Paint().apply { color = Color.BLACK; strokeWidth = 1.2f; isAntiAlias = true })
        on.drawCircle(wide * 0.3f, (top + end) / 2, (end - top) * 0.3f, Paint().apply { color = Color.WHITE; isAntiAlias = true })
        on.drawCircle(wide * 0.3f, (top + end) / 2, (end - top) * 0.3f, line)
        on.restore(); on.drawRect(box, line)
    }
    val font = Font(FontMgr.default.matchFamilyStyle("Helvetica", FontStyle.BOLD), 90f)
    on.drawString("$chapter/$number", wide * 0.3f - 70, high * 0.3f, font, Paint().apply { color = Color.BLACK; isAntiAlias = true })
    return checkNotNull(surface.makeImageSnapshot().encodeToData()).bytes
}

/** Reads a made-up manga from a made-up source by what the reader's keys and buttons call, and draws it. Nobody is signed in, so no list hears of it. */
@OptIn(InternalComposeUiApi::class)
fun reads(to: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    val breaks = AtomicBoolean(true)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        createContext("/") { call ->
            runCatching {
                val (chapter, number) = call.requestURI.path.drop(1).split('/').map(String::toInt)
                if ("$chapter/$number" == BROKEN && breaks.get()) { call.sendResponseHeaders(404, -1); return@runCatching }
                val file = page(chapter, number)
                call.sendResponseHeaders(200, file.size.toLong())
                call.responseBody.write(file)
            }
            call.close()
        }
        start()
    }
    val address = "http://127.0.0.1:${server.address.port}"
    @Suppress("UNCHECKED_CAST")
    val found = Extensions::class.java.getDeclaredField("mangaFound").apply { isAccessible = true }.get(Extensions) as MutableStateFlow<List<MangaExtension.Installed>>
    found.value = listOf(MangaExtension.Installed("Made up", "made.up.manga", "1.4", 1, 1.4, "en", false, false, false, null, listOf(MadeUpManga(address)), null))

    val media = Media(manga = Manga(totalChapters = 12), id = ID, name = "Made Up Band", nameRomaji = "Made Up Band", userPreferredName = "Made Up Band", isAdult = false, countryOfOrigin = "JP", format = "MANGA")
    PrefManager.getAllCustomValsForMedia("").keys.filter { "$ID" in it }.forEach(PrefManager::removeCustomVal)
    ani.dantotsu.currContext()!!.filesDir.resolve("${ID}_current_settings").delete()
    PrefManager.setVal(PrefName.MangaDefaultView, 0)
    check(ani.dantotsu.connections.anilist.Anilist.token == null) { "somebody is signed in" }
    val titles = state.chaptersOf(media).apply { follow(Extensions.manga.value) }
    until("the source's chapters are there") { titles.state.value.chapters.size == 13 }
    state.details[ID] = Load.Done(media)
    draw("title", 1300, 900) { TitlePage(state, Opened.Title(media, "none")) }
    PrefManager.setVal(PrefName.MangaDefaultView, 1)
    draw("title-tiles", 1300, 900) { TitlePage(state, Opened.Title(media, "none")) }
    PrefManager.setVal(PrefName.MangaDefaultView, 0)

    fun chapter(number: Int) = titles.state.value.chapters.first { it.count == number.toFloat() }
    state.read(media, chapter(1))
    val reading = checkNotNull(state.reading)
    fun view(name: String, width: Int = 1300, height: Int = 820, side: Side? = null) = draw(name, width, height) { ReaderPage(state, reading, closes = false, side = side) }
    fun press(key: Key) = check(reading.key(KeyEvent(key, KeyEventType.KeyDown), state)) { "nobody listens to $key" }
    until("the pages are there") { reading.leaf != null && reading.pages == PAGES }
    check(state.alone)
    reading.change { it.layout = Layouts.PAGED; it.direction = Directions.RIGHT_TO_LEFT; it.dualPageMode = DualPageModes.Automatic }
    view("double")
    until("two pages lie beside each other") { (reading.leaf as? Leaf.Pages)?.second == 1 }
    press(Key.DirectionLeft); until("the left arrow goes on") { reading.page == 2 }
    press(Key.Spacebar)
    view("wide")
    until("the wide page is alone") { reading.leaves(reading.chapter).any { it.first == WIDE - 1 && it.second == null } }
    reading.shift()
    check(reading.leaves(reading.chapter).first().second == null) { "nothing was shifted" }
    reading.shift()
    press(Key.DirectionRight); check(reading.page < 4)
    press(Key.MoveEnd)
    check(reading.page >= PAGES - 2)
    until("the next chapter comes by itself") { reading.isOpen(chapter(2)) }
    press(Key.Spacebar)
    until("it goes on in the next chapter") { reading.chapter === chapter(2) && reading.page == 0 }
    reading.show(3)
    state.back()
    check(state.reading == null && state.opened.isEmpty()) { "the reader stays" }
    check(titles.next(0)?.count == 2f) { "goes on with ${titles.next(0)?.number}" }

    state.read(media, chapter(2))
    val again = checkNotNull(state.reading)
    fun look(name: String, width: Int = 1300, height: Int = 820, side: Side? = null) = draw(name, width, height) { ReaderPage(state, again, closes = false, side = side) }
    until("it opens where one was") { (again.leaf as? Leaf.Pages)?.let { 3 in it.first..it.last } == true }
    look("chapters", side = Side.CHAPTERS)
    look("pages", side = Side.PAGES)
    look("layout", 1300, 1100, Side.LAYOUT)
    again.change { it.dualPageMode = DualPageModes.No }
    look("single")
    look("small", 620, 760)
    again.change { it.cropBorders = true }
    until("the paper around it is gone") { again.pictures.of(again.image(again.chapter, again.page)!!).size?.let { it.width < 900 } == true }
    look("cropped")
    again.change { it.cropBorders = false; it.alwaysShowChapterTransition = true }
    again.show(PAGES - 1)
    again.step(1)
    look("between")
    until("the next chapter is ready behind it") { again.isOpen(chapter(3)) }
    again.step(1)
    check(again.chapter === chapter(3))
    again.show(7)
    look("broken")
    until("a page that can't be had says so") { again.pictures.of(again.image(again.chapter, 7)!!).failed }
    breaks.set(false)
    again.pictures.retry(again.image(again.chapter, 7)!!)
    look("repaired")
    until("and comes when asked again") { again.pictures.of(again.image(again.chapter, 7)!!).size != null }

    again.change { it.layout = Layouts.CONTINUOUS; it.direction = Directions.TOP_TO_BOTTOM; it.alwaysShowChapterTransition = false }
    again.show(2)
    look("strip")
    check(again.chapter === chapter(3) && again.page in 1..3) { "the strip is at ${again.chapter.number}, ${again.page}" }
    again.show(PAGES - 1)
    look("strip-end")
    until("the strip grows at its end") { again.strip.any { it is Leaf.Pages && it.chapter === chapter(4) || it is Leaf.Pages && it.chapter.count == 4f } }
    check(again.chapter === chapter(3))
    again.change { it.layout = Layouts.CONTINUOUS_PAGED; it.direction = Directions.LEFT_TO_RIGHT }
    look("sideways")
    again.change { it.layout = Layouts.PAGED; it.backgroundColor = 3 }
    look("white")
    again.turn(1)
    until("the same number from another group isn't the next one") { again.chapter.count == 5f || again.chapter.count == 4f }
    println("after 3 comes ${again.chapter.number} of ${again.chapter.scanlator}")
    again.zoom.by(2f)
    look("zoomed")
    check(again.zoom.isOn)
    press@ run { again.key(KeyEvent(Key.Escape, KeyEventType.KeyDown), state) }
    check(!again.zoom.isOn)
    state.back()
    server.stop(0)
    println("the reader works from the list to the next chapter")
}
