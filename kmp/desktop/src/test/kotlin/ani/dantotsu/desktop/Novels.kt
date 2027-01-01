package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import ani.dantotsu.desktop.reader.NovelReaderPage
import ani.dantotsu.desktop.reader.NovelReading
import ani.dantotsu.desktop.reader.NovelSide
import ani.dantotsu.desktop.reader.Voice
import ani.dantotsu.desktop.reader.key
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.novel.EpubBook
import ani.dantotsu.media.novel.OwnNovel
import ani.dantotsu.settings.CurrentNovelReaderSettings.Layouts
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import ani.dantotsu.settings.RepositoryAddress
import ani.dantotsu.settings.saving.PrefManager
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

private const val ID = 999_000_333
private val names = listOf("The kettle", "Rain on Tuesday", "A borrowed string", "Nobody knocks", "The last bus")

private const val PLUGIN = """
var __importDefault = (this && this.__importDefault) || function (mod) { return (mod && mod.__esModule) ? mod : { "default": mod }; };
Object.defineProperty(exports, "__esModule", { value: true });
var fetch_1 = require("@libs/fetch");
var cheerio_1 = require("cheerio");
var MadeUp = (function () {
    function MadeUp() { this.id = "made-up"; this.name = "Made up"; this.site = "ADDRESS"; this.version = "1.0.0"; }
    MadeUp.prototype.searchNovels = async function (words, page) { return [{ name: "The Long Way Home", path: "/novel", cover: this.site + "/picture.png" }]; };
    MadeUp.prototype.popularNovels = MadeUp.prototype.searchNovels;
    MadeUp.prototype.parseNovel = async function (path) {
        var page = (0, cheerio_1.load)(await (await (0, fetch_1.fetchApi)(this.site + path)).text());
        var chapters = [];
        page("li a").each(function (at, one) { chapters.push({ name: page(one).text(), path: page(one).attr("href"), releaseTime: "2026-12-0" + (at % 9 + 1), chapterNumber: at + 1 }); });
        return { name: page("h1").text(), path: path, chapters: chapters };
    };
    MadeUp.prototype.parseChapter = async function (path) {
        var answer = await (0, fetch_1.fetchApi)(this.site + path);
        if (!answer.ok) throw new Error("answer " + answer.status);
        return (0, cheerio_1.load)(await answer.text())(".text").html();
    };
    return MadeUp;
}());
exports.default = new MadeUp();
"""

private fun chapter(number: Int): String {
    val prose = listOf(
        "The kettle had been singing for so long that nobody heard it any more. <em>Ritsu</em> sat on the window sill with one drumstick, which was not enough drumsticks, and watched the rain decide what it wanted to be.",
        "“We could practise,” said Mio, in the voice of somebody who had said it on Monday as well.",
        "“We could,” said everyone, and the cake was cut into five.",
        "It was the kind of afternoon that leans against the door. The amplifiers were warm, the floor was cold, and between the two a cable lay in a loop that somebody would trip over before spring. Azusa had already moved it twice. It came back, like cats and melodies do, and she had begun to suspect that it <strong>liked</strong> her.",
        "There was one song they could play from its beginning to its end. They played it. Then they played it again, slower, because the slower it went the longer the rain was outside and they were not.",
    )
    return "<div class='text'>" + (1..9).joinToString("") { round ->
        prose.joinToString("") { "<p>$it</p>" } + when (round) {
            2 -> "<blockquote><p>Dear club, please return the blue chair. It belongs to the chess people, and they are not sitting down without it.</p></blockquote>"
            4 -> "<p>* * *</p>"
            5 -> "<img src='/picture.png' alt='The blue chair'><p>A picture of the chair was pinned to the board for a week.<sup>1</sup></p>"
            7 -> "<ul><li>strings, light</li><li>strings, heavy</li><li>tea</li></ul>"
            else -> ""
        }
    } + "<p>That was the end of chapter $number, and of the cake.</p></div>"
}

/** Installs a made-up source of novels from a made-up repository and reads from it, by what the buttons and keys call. */
@OptIn(InternalComposeUiApi::class)
fun novels(to: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    val breaks = AtomicBoolean(true)
    var version = "1.0.0"
    lateinit var address: String
    val picture = File(to, "picture.png").also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(1200, 700, java.awt.image.BufferedImage.TYPE_INT_RGB).apply {
        createGraphics().apply { paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(0x6C8EBF), 1200f, 700f, java.awt.Color(0x223355)); fillRect(0, 0, 1200, 700); color = java.awt.Color.WHITE; fillRoundRect(520, 260, 160, 300, 30, 30) }
    }, "png", it) }
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        createContext("/") { call ->
            runCatching {
                val path = call.requestURI.path
                val answer: ByteArray? = when {
                    path == "/plugins.json" -> """[{"id":"made-up","name":"Made up","site":"$address","lang":"English","version":"$version","url":"$address/made-up.js","iconUrl":"$address/picture.png"}]""".toByteArray()
                    path == "/made-up.js" -> PLUGIN.replace("ADDRESS", address).toByteArray()
                    path == "/novel" -> ("<h1>The Long Way Home</h1><ol>" + names.withIndex().joinToString("") { (at, name) -> "<li><a href='/chapter/${at + 1}'>Chapter ${at + 1}: $name</a></li>" } + "</ol>").toByteArray()
                    path == "/picture.png" -> picture.readBytes()
                    path == "/chapter/4" && breaks.get() -> null
                    else -> "<html><body><nav>not this</nav>${chapter(path.substringAfterLast('/').toInt())}</body></html>".toByteArray()
                }
                if (answer == null) call.sendResponseHeaders(503, -1) else { call.sendResponseHeaders(200, answer.size.toLong()); call.responseBody.write(answer) }
            }
            call.close()
        }
        start()
    }
    address = "http://127.0.0.1:${server.address.port}"
    PrefManager.getAllCustomValsForMedia("").keys.filter { "$ID" in it || "_locator" in it }.forEach(PrefManager::removeCustomVal)
    ani.dantotsu.currContext()!!.filesDir.listFiles()!!.filter { "novel_settings" in it.name }.forEach(File::delete)
    Extensions.novels.value.forEach { Extensions.novelPlugins.uninstallPlugin(it.id) }
    check(ani.dantotsu.connections.anilist.Anilist.token == null) { "somebody is signed in" }

    // The store.
    PrefManager.setVal(RepositoryAddress.prefFor(MediaType.NOVEL), setOf("$address/plugins.json"))
    fun offers() = ExtensionStores.state.value.offers.filter { it.type == MediaType.NOVEL }
    runBlocking {
        ExtensionStores.refresh().join()
        check(offers().single().run { name == "Made up" && repository == "$address/plugins.json" }) { "offered: ${offers()}" }
        ExtensionStores.install(offers().single())
        check(Extensions.novels.value.single().version == "1.0.0" && ExtensionStores.updates(offers()).isEmpty())
        version = "1.1.0"
        check(ExtensionStores.update(setOf("made-up")).isEmpty() && Extensions.novels.value.single().version == "1.1.0") { "not updated" }
    }

    val media = Media(manga = Manga(), id = ID, name = "The Long Way Home", nameRomaji = "The Long Way Home", userPreferredName = "The Long Way Home", isAdult = false, countryOfOrigin = "JP", format = "NOVEL")
    val title = state.novelOf(media).apply { follow(Extensions.novels.value) }
    until("the source's chapters are there") { title.order.size == names.size }
    state.details[ID] = Load.Done(media)
    draw("title", 1300, 900) { TitlePage(state, Opened.Title(media, "none")) }

    state.read(media, title.order.first())
    val reading = checkNotNull(state.novel)
    fun view(name: String, of: NovelReading = reading, width: Int = 1300, height: Int = 820, side: NovelSide? = null) = draw(name, width, height) { NovelReaderPage(state, of, closes = false, side = side) }
    fun press(key: Key, of: NovelReading = reading) = check(of.key(KeyEvent(key, KeyEventType.KeyDown), state)) { "nobody listens to $key" }
    until("the text is there") { reading.textOf(0) != null }
    check(state.alone && reading.chapterName == "Chapter 1: The kettle")
    reading.change { it.layout = Layouts.PAGED; it.dualPageMode = DualPageModes.Automatic }
    view("double")
    until("two pages lie beside each other") { reading.seen == 0..1 }
    val pages = checkNotNull(reading.pages(0))
    // Nothing is lost or said twice between two pages.
    pages.flatMap { it.slices }.groupBy { it.part }.forEach { (part, slices) -> slices.zipWithNext { one, next -> check(one.top + one.height == next.top) { "part $part has a gap" } } }
    check(pages.flatMap { it.slices }.map { it.part }.distinct() == checkNotNull(reading.textOf(0)).parts.indices.toList())
    press(Key.DirectionRight); check(reading.page == 2)
    press(Key.Spacebar); check(reading.page == 4)
    press(Key.DirectionLeft); check(reading.page == 2)
    val at = reading.at
    press(Key.Equals); press(Key.Equals)
    view("larger")
    until("larger letters, the same place") { reading.pages(0) != null && reading.at == at && reading.spread != null && checkNotNull(reading.pages(0)).let { it[reading.page].from <= at && at < (it.getOrNull(reading.page + 2)?.from ?: Int.MAX_VALUE) } }
    press(Key.Zero)
    view("usual")
    press(Key.MoveEnd); check(reading.ended) { "not at the end" }
    until("the next chapter is ready") { reading.textOf(1) != null }
    view("end")
    press(Key.DirectionRight); check(reading.file == 1 && reading.page == 0 && reading.chapter == 1)
    press(Key.DirectionRight)
    val there = reading.at
    state.back()
    check(state.novel == null && state.opened.isEmpty()) { "the reader stays" }
    check(title.part(title.order[0]) == 1.0 && title.part(title.order[1]) in 0.01..0.9) { "kept: ${title.order.map(title::part)}" }
    check(title.next() === title.order[1])
    draw("title-read", 1300, 900) { TitlePage(state, Opened.Title(media, "none")) }

    state.read(media, title.order[1])
    val again = checkNotNull(state.novel)
    until("it opens where one was") { kotlin.math.abs(again.at - there) < 3 }
    view("chapters", again, side = NovelSide.CHAPTERS)
    view("layout", again, height = 1500, side = NovelSide.LAYOUT)
    again.change { it.currentThemeName = "Desert"; it.useDarkTheme = false; it.useOledTheme = false }
    view("light", again)
    again.change(again.type.copy(font = "OpenDyslexic"))
    view("single", again, 760, 900)
    again.change(again.type.copy(font = "Default"))
    again.change { it.currentThemeName = "Ocean"; it.useDarkTheme = true }
    again.change { it.layout = Layouts.SCROLLED }
    view("strip", again)
    check(kotlin.math.abs(again.at - there) < 400) { "the strip is at ${again.at}, not at $there" }
    press(Key.Spacebar, again)
    view("strip-further", again)
    check(again.at > there) { "the strip didn't move" }
    again.show(checkNotNull(again.textOf(1)).run { starts[parts.indexOfFirst { it is ani.dantotsu.media.novel.BookPart.Picture }] })
    view("strip-picture", again)
    press(Key.MoveEnd, again)
    view("strip-end", again)
    check(again.ended) { "the strip doesn't know its end" }
    press(Key.Spacebar, again); check(again.file == 2)
    again.chapter(1)
    until("a chapter that can't be had says so") { again.state(3) == ani.dantotsu.desktop.reader.Waiting.FAILED }
    view("broken", again)
    breaks.set(false)
    again.retry()
    until("and comes when asked again") { again.textOf(3) != null }
    state.back()

    // Aloud, by somebody who only takes notes.
    val said = Collections.synchronizedList(ArrayList<String>())
    val aloud = NovelReading(media, ani.dantotsu.media.novel.OnlineNovel(title), CoroutineScope(Dispatchers.Main), Voice { words, _ -> said += words; delay(40) })
    runBlocking(Dispatchers.Main) { aloud.change { it.layout = Layouts.PAGED }; aloud.open(4, place = "") }
    until("the last chapter") { aloud.textOf(4) != null }
    runBlocking(Dispatchers.Main) { aloud.speak() }
    until("several sentences are said") { said.size > 4 }
    view("aloud", aloud)
    runBlocking(Dispatchers.Main) { aloud.pausesSpeaking() }
    check(said[0] == "Chapter 5: The last bus" && said[1].startsWith("The kettle had been") && said[2].startsWith("Ritsu sat")) { "$said" }
    val last = checkNotNull(aloud.spoken)
    runBlocking(Dispatchers.Main) { aloud.skip(-1) }
    check(aloud.spoken != last && !aloud.speaks)
    runBlocking(Dispatchers.Main) { aloud.speakFrom("That was the end of chapter 5") }
    until("it stops after the last one") { !aloud.speaks && aloud.spoken == null }
    check(said.last().startsWith("That was the end"))

    // A book of one's own.
    val file = File(to, "book.epub").also(::madeUpEpub)
    val own = OwnNovel(EpubBook.open(file))
    state.read(media, own)
    val book = checkNotNull(state.novel)
    until("the book is there") { book.textOf(0) != null }
    check(book.chapterName == "First") { book.chapterName }
    book.change { it.layout = Layouts.PAGED }
    view("book", book, side = NovelSide.CHAPTERS)
    book.open(book.book.chapters[1])
    until("half way") { book.chapterName == "Half way" }
    press(Key.N, book)
    until("the second file") { book.file == 1 && book.textOf(1) != null }
    state.back()
    state.read(media, OwnNovel(EpubBook.open(file)))
    check(checkNotNull(state.novel).file == 1) { "the book opens at its beginning" }
    state.back()
    Extensions.novelPlugins.uninstallPlugin("made-up")
    server.stop(0)
    println("novels can be read from the store to the last page")
}
