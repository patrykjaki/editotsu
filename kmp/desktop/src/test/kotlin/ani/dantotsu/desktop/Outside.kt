package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import ani.dantotsu.desktop.player.InstalledMpv
import ani.dantotsu.desktop.player.LeaveSheet
import ani.dantotsu.desktop.player.Phase
import ani.dantotsu.desktop.player.PlayerPage
import ani.dantotsu.desktop.player.Watching
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.anime.SubtitlePick
import ani.dantotsu.media.anime.WatchedEpisode
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.sun.net.httpserver.HttpServer
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow

private const val OUTSIDE = 999_000_222

/**
 * Plays a made-up series in an mpv of its own, and closes it in every way there is: -Papk=path to mpv.exe. Its own mpv.conf should have
 * mute=yes, where somebody sits at the computer.
 */
fun outside(program: File, to: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    check(program.isFile) { "no mpv at $program" }
    val folder = to.resolve("made-up").apply { mkdirs() }
    val words = folder.resolve("words.srt").apply { writeText("1\n00:00:00,000 --> 00:00:39,000\nFrom inside the video\n") }
    for (high in listOf(1080, 720)) ffmpeg(
        "-f", "lavfi", "-i", "testsrc2=size=${high * 16 / 9}x$high:rate=30:duration=40", "-f", "lavfi", "-i", "sine=440:duration=40", "-f", "lavfi", "-i", "sine=660:duration=40", "-i", words.path,
        "-map", "0", "-map", "1", "-map", "2", "-map", "3", "-metadata:s:a:0", "language=eng", "-metadata:s:a:1", "language=jpn", "-metadata:s:s:0", "language=eng",
        "-c:v", "libx264", "-preset", "ultrafast", "-b:v", "20M", "-g", "30", "-c:a", "aac", folder.resolve("video$high.mkv").path,
    )
    folder.resolve("signs.ass").writeText(ani.dantotsu.desktop.player.SUBTITLES)
    val ranges = ConcurrentLinkedQueue<String>()
    val refused = ConcurrentLinkedQueue<String>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        createContext("/") { call ->
            runCatching {
                val file = folder.resolve(call.requestURI.path.drop(1))
                val heard = listOf("User-Agent", "Referer").map { call.requestHeaders.getFirst(it).orEmpty() }
                if (file.extension in listOf("mkv", "ass") && heard != listOf("made-up", "http://127.0.0.1:${address.port}/")) { refused += "${file.name} $heard"; call.sendResponseHeaders(403, -1); return@runCatching }
                if (!file.isFile) { call.sendResponseHeaders(404, -1); return@runCatching }
                val from = call.requestHeaders.getFirst("Range")?.substringAfter("bytes=")?.substringBefore('-')?.toLongOrNull()
                if (from != null && from > 0) ranges += "$from"
                call.responseHeaders["Accept-Ranges"] = "bytes"
                if (from != null) call.responseHeaders["Content-Range"] = "bytes $from-${file.length() - 1}/${file.length()}"
                call.sendResponseHeaders(if (from != null) 206 else 200, file.length() - (from ?: 0))
                file.inputStream().use { it.skip(from ?: 0); it.copyTo(call.responseBody) }
            }
            call.close()
        }
        start()
    }
    @Suppress("UNCHECKED_CAST")
    val found = Extensions::class.java.getDeclaredField("animeFound").apply { isAccessible = true }.get(Extensions) as MutableStateFlow<List<AnimeExtension.Installed>>
    found.value = listOf(AnimeExtension.Installed("Made up", "made.up", "16.1", 1, 16.0, "en", false, false, false, null, listOf(MadeUpSource("http://127.0.0.1:${server.address.port}")), null))
    val media = Media(anime = Anime(totalEpisodes = 3), id = OUTSIDE, name = "Made Up Band", nameRomaji = "Made Up Band", userPreferredName = "Zespół z „Próbą” 練習", isAdult = false)
    PrefManager.getAllCustomValsForMedia("").keys.filter { "$OUTSIDE" in it }.forEach(PrefManager::removeCustomVal)
    PrefManager.setVal(PrefName.AskIndividualPlayer, false)
    PrefManager.setCustomVal("desktop_volume", 0f)
    val titles = state.episodesOf(media).apply { follow("test") }
    until("the source's episodes are there") { titles.state.value.episodes.count { it.playable } == 3 }
    fun key(number: Int) = titles.state.value.episodes.first { it.number == "$number" }.key
    fun place(number: Int) = WatchedEpisode(titles, key(number)).startAt()
    fun open() = ProcessHandle.allProcesses().filter { it.info().command().orElse("") == program.path }.toList()
    fun pipe() = ProcessBuilder("powershell", "-NoProfile", "-Command", "[IO.Directory]::GetFiles('\\\\.\\pipe\\') -like '*editotsu-*'").start().inputStream.bufferedReader().readText().trim()
    /** What the person does in mpv's own window. */
    fun byHand(order: String) = RandomAccessFile(pipe(), "rw").use { it.write("$order\n".toByteArray()); Thread.sleep(300) }
    fun pick(watching: Watching, elsewhere: Boolean? = null) {
        until("there is a list") { (watching.phase as? Phase.Choosing)?.more == false }
        val list = checkNotNull((watching.phase as Phase.Choosing).list)
        val stream = checkNotNull(list.stream(list.list.entries.first().refs.first()))
        if (elsewhere == null) watching.choose(stream) else watching.choose(stream, elsewhere)
    }
    fun plays(watching: Watching) = watching.phase == Phase.Playing && watching.position > 500 && !watching.waits
    check(open().isEmpty()) { "another one is open" }

    InstalledMpv.choose(program)
    check(InstalledMpv.program == program)
    InstalledMpv.isWanted = true
    state.watch(media, key(1))
    val watching = checkNotNull(state.watching)
    fun page(name: String, width: Int = 1300, height: Int = 760) = draw(name, width, height) { PlayerPage(state, watching, closes = false) }
    pick(watching)
    until("it plays outside") { plays(watching) && watching.outside == "mpv" }
    check(!state.onVideo && refused.isEmpty()) { "refused: $refused" }
    until("its length is known") { watching.duration in 39_000L..41_500L }
    until("the source's English subtitles are chosen") { watching.subtitle == SubtitlePick.OfSource(0) && watching.tracks.any { it.type == TrackType.SUBTITLE && it.external && it.selected } }
    until("the sound is Japanese") { watching.tracks.find { it.type == TrackType.AUDIO && it.selected }?.language == "jpn" }
    check(refused.isEmpty()) { "the subtitles were refused: $refused" }
    until("the opening can be skipped") { watching.skips.singleOrNull()?.type == "op" }
    watching.seekTo(12_000)
    until("it is at the opening") { watching.part != null && watching.position >= 12_000 }
    watching.togglePause()
    until("it stands still") { watching.paused }
    page("outside-plays")
    page("outside-narrow", 640, 800)
    state.change(state.look.copy(theme = "SAIKOU", mode = Look.LIGHT))
    page("outside-light")
    state.change(state.look.copy(theme = "OCEAN", mode = Look.DARK))
    val one = open().single().pid()
    byHand("""{"command":["set_property","pause",false]}""")
    until("going on there is heard here") { !watching.paused }
    watching.relist()
    until("the list comes without stopping it") { watching.changing?.more == false && watching.phase == Phase.Playing }
    watching.leaveList()

    state.back()
    check(state.watching === watching && state.opened.isEmpty()) { "leaving the page ended it" }
    val then = watching.position
    until("it goes on without its page") { watching.position > then + 500 }
    var left = false
    state.leave { left = true }
    check(!left && state.asksToLeave != null) { "nobody was asked" }
    draw("outside-leave", 1100, 700) { LeaveSheet(state) {} }
    state.asksToLeave = null
    state.watch(media, key(1))
    check(state.watching === watching && watching.phase == Phase.Playing) { "the way back started it anew" }

    ranges.clear()
    byHand("""{"command":["seek","36.5","absolute+exact"]}""")
    until("the next episode starts by itself, in the same window") { watching.key == key(2) && plays(watching) && watching.position < 10_000 }
    check(open().single().pid() == one)
    check(place(1) == 0L) { "the first one doesn't start over: ${place(1)}" }

    val switched = watching.position
    watching.changeStream()
    until("there is a list beside it") { watching.changing?.more == false }
    val list = checkNotNull(watching.changing?.list)
    watching.choose(checkNotNull(list.stream(list.list.entries.first().refs.first())), elsewhere = false)
    until("it goes on in the page") { state.onVideo && watching.outside == null && plays(watching) && watching.position >= switched - 500 }
    until("the other window is closed") { open().isEmpty() }
    watching.changeStream()
    until("there is a list over it") { watching.changing?.more == false }
    val again = checkNotNull(watching.changing?.list)
    watching.choose(checkNotNull(again.stream(again.list.entries.first().refs.first())), elsewhere = true)
    until("and outside again") { !state.onVideo && watching.outside == "mpv" && plays(watching) && watching.position >= switched - 500 }

    watching.seekTo(15_000)
    until("it jumps") { watching.position >= 15_500 && !watching.waits }
    byHand("""{"command":["quit"]}""")
    until("closing its window brings the list back") { watching.outside == null && (watching.phase as? Phase.Choosing)?.more == false }
    println("place ${place(2)}")
    check(place(2) in 15_000L..20_000L) { "the place wasn't kept: ${place(2)}" }

    pick(watching)
    until("it starts where one was") { plays(watching) && watching.position >= 15_000 }
    watching.seekTo(20_000)
    until("it jumps") { watching.position >= 20_500 && !watching.waits }
    open().single().destroyForcibly()
    until("it was ended hard, and the list is back") { watching.outside == null && (watching.phase as? Phase.Choosing)?.more == false }
    check(place(2) in 20_000L..25_000L) { "the place wasn't kept: ${place(2)}" }

    pick(watching)
    until("it plays") { plays(watching) && watching.position >= 20_000 }
    val before = watching.position
    byHand("""{"command":["loadfile","${folder.resolve("video720.mkv").path.replace("\\", "/")}"]}""")
    until("another file there isn't this episode") { watching.outside == null && watching.phase is Phase.Choosing }
    Thread.sleep(2_000)
    check(place(2) in before - 500..before + 2_000) { "the other file's place was kept: ${place(2)}, not $before" }
    check(open().size == 1) { "the person's own file was closed" }
    open().single().destroyForcibly()

    pick(watching)
    until("it plays") { plays(watching) }
    state.back()
    byHand("""{"command":["quit"]}""")
    until("closed without its page, nothing is left of it") { state.watching == null }

    InstalledMpv.choose(File("C:\\Windows\\System32\\where.exe"))
    state.watch(media, key(3))
    until("one that doesn't answer: it plays in the page") { state.onVideo && plays(checkNotNull(state.watching)) }
    state.back()
    InstalledMpv.choose(program)
    state.watch(media, key(3))
    until("the remembered one starts outside by itself") { plays(checkNotNull(state.watching)) && state.watching?.outside == "mpv" }
    state.leave { left = true }
    check(!left)
    checkNotNull(state.asksToLeave).let { go -> state.closeAll(); go() }
    check(left)
    until("the app's end closes it") { open().isEmpty() }
    InstalledMpv.isWanted = false
    server.stop(0)
    println("the player outside works")
}
