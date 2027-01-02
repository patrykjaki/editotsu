package ani.dantotsu.desktop

import ani.dantotsu.FileUrl
import ani.dantotsu.animethemes.ThemeFileKind
import ani.dantotsu.animethemes.ThemeTrack
import ani.dantotsu.animethemes.ThemeWarningType
import ani.dantotsu.media.Media
import ani.dantotsu.media.novel.BookPart
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlinx.coroutines.*

/** What the taskbar shows of several downloads. */
private fun togetherCheck() {
    fun info(key: String) = CopyInfo(Medium.Manga, 31, "Rain", "Blue", key, key, 1.0, false)
    fun at(key: String, part: Float?) = Pending(info(key), "", part = part)
    fun done(key: String) = Saved(info(key), java.io.File("none"), 1, 1)
    val one = Together()
    check(one.part(Library()) == null)
    // One that waits is at its beginning, so the other is all that is known.
    check(one.part(Library(queue = listOf(at("1", 0.5f), Pending(info("2"), "")))) == 0.25f)
    // One that runs without a size leaves nothing to say, also when it is the last.
    check(one.part(Library(queue = listOf(at("1", 0.5f), at("2", null)))) == 0f)
    check(one.part(Library(listOf(done("1")), listOf(at("2", null)))) == 0f)
    check(one.part(Library(listOf(done("1")), listOf(at("2", 0.5f)))) == 0.75f)
    check(one.part(Library(listOf(done("1"), done("2")))) == null)
    // The next ones begin anew.
    check(one.part(Library(listOf(done("1"), done("2")), listOf(at("3", 0.5f), at("4", 0f)))) == 0.25f)
    // Cancelled, it doesn't count any more. Asked for again, it does, from its beginning.
    check(one.part(Library(listOf(done("1"), done("2")), listOf(at("3", 0.5f)))) == 0.5f)
    check(one.part(Library(listOf(done("1"), done("2")), listOf(at("3", 0.5f), at("4", 0f)))) == 0.25f)
    // One that failed is over until somebody tries it again.
    check(one.part(Library(queue = listOf(at("3", 0.5f), Pending(info("4"), "", failed = true)))) == 0.75f)
    check(one.part(Library(queue = listOf(Pending(info("4"), "", failed = true)))) == null)
}

internal fun offlineCheck(draw: (String, AppState) -> Unit) {
    togetherCheck()
    val root = Files.createTempDirectory("offline-check").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val manager = Downloads(scope, root)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val manga = CopyInfo(Medium.Manga, 31, "Flowers After Rain", "Studio A", "3", "Chapter 3 · Umbrellas", 3.0, false)
    val novel = CopyInfo(Medium.Novel, 32, "The Long Way Home", "Studio B", "fiction_locator", "A light in the kitchen", 1.0, false)
    val anime = CopyInfo(Medium.Anime, 33, "Made Up Band", "Studio C", "1", "Episode 1", 1.0, false)
    val movie = root.resolve("clip.mp4")
    val page = root.resolve("page.png")
    ffmpeg("-f", "lavfi", "-i", "testsrc2=size=480x270:rate=24:duration=12", "-c:v", "libx264", movie.path)
    ffmpeg("-f", "lavfi", "-i", "color=c=purple:s=480x720", "-frames:v", "1", page.path)
    server.createContext("/") { exchange ->
        val bytes = movie.readBytes()
        if (exchange.requestHeaders.getFirst("X-Fixture") != "present") exchange.sendResponseHeaders(403, -1)
        else {
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        exchange.close()
    }
    val address = "http://127.0.0.1:${server.address.port}"
    fun art(id: Int) = DownloadArt("$address/art/$id", if (id == 32) null else "$address/art/$id/banner", 0, 81, 12, 3, id == 31)
    val images = (31..33).associateWith(::testCover)
    server.createContext("/art/") { exchange ->
        val bytes = images.getValue(exchange.requestURI.path.split('/')[2].toInt())
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }
    val silence = root.resolve("audio.ogg")
    ffmpeg("-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo", "-t", "3", "-c:a", "libopus", silence.path)
    server.createContext("/silent") { exchange ->
        val bytes = (if (exchange.requestURI.path.endsWith(".ogg")) silence else movie).readBytes()
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
        exchange.close()
    }
    server.start()
    PrefManager.setVal(PrefName.OfflineMode, false)
    val started = CompletableDeferred<Unit>()
    manager.enqueue(manga) { folder, _ ->
        folder.resolve("0").writeBytes(page.readBytes())
        started.complete(Unit)
        awaitCancellation()
    }
    until("partial download") { started.isCompleted }
    manager.enqueue(anime) { _, _ -> error("cancelled queue item started") }
    manager.cancel(anime)
    manager.cancel(manga)
    until("cancel removes partial files") { root.listFiles()!!.none { it.isDirectory } }
    val finish = CompletableDeferred<Unit>()
    val running = CompletableDeferred<Unit>()
    manager.enqueue(manga) { folder, _ ->
        folder.resolve("0").writeBytes(page.readBytes())
        running.complete(Unit)
        withContext(NonCancellable) { finish.await() }
        1
    }
    until("second attempt started") { running.isCompleted }
    manager.cancel(manga)
    finish.complete(Unit)
    until("late completion discarded") { root.listFiles()!!.none { it.isDirectory } }
    check(manager.library.value.saved.isEmpty())
    var attempt = 0
    manager.enqueue(manga, art(31)) { folder, _ ->
        if (++attempt == 1) error("interrupted")
        repeat(2) { folder.resolve(it.toString()).writeBytes(page.readBytes()) }
        2
    }
    until("failure") { manager.library.value.queue.singleOrNull()?.failed == true }
    manager.cancel(manga, retry = true)
    manager.enqueue(novel, art(32)) { folder, progress -> saveNovel(folder, "<p>Morning.</p><img src='art.png'>", progress) { page.readBytes() } }
    manager.enqueue(anime, art(33)) { folder, progress ->
        try { saveMedia(folder.resolve("0"), FileUrl("http://127.0.0.1:${server.address.port}/clip", mapOf("X-Fixture" to "present")), progress) } catch (e: Exception) { e.printStackTrace(); throw e }
        1
    }
    until("three downloads") { manager.library.value.saved.size == 3 || manager.library.value.queue.any { it.failed } }
    val song = ThemeTrack(19, "ED 1", "Two moons", "", null, "$address/silent", emptyList(),
        ThemeWarningType.NONE, entryId = 32, audioUrl = "$address/silent/audio.ogg")
    val band = Media(id = 33, name = anime.title, nameRomaji = anime.title,
        userPreferredName = anime.title, isAdult = false, cover = "$address/art/33")
    for (kind in ThemeFileKind.entries) manager.song(band, song, kind)
    until("song downloads") { manager.library.value.saved.size == 5 || manager.library.value.queue.any { it.failed } }
    server.stop(0)
    check(manager.library.value.saved.size == 5)
    PrefManager.setVal(PrefName.OfflineMode, true)
    val state = AppState(scope, root)
    check(state.settingsPart == Part.DOWNLOADS && state.opened.last() == Opened.Settings)
    val reopened = state.downloads
    until("restart") { reopened.library.value.saved.size == 5 }
    val copies = reopened.library.value.saved
    check(copies.all { it.intact() })
    for (copy in copies) {
        check(checkNotNull(copy.cover).readBytes().contentEquals(images.getValue(copy.info.mediaId)))
        if (copy.info.kind == Medium.Song) continue
        check((copy.banner == null) == (copy.info == novel))
        check(copy.art?.total == 12 && copy.art.mean == 81)
        check(!copy.folder.resolve("title.json").readText().contains(address))
    }
    println("Local covers, optional banner and metadata survived restart")
    check(copies.single { it.info == anime }.part(0).readBytes().contentEquals(movie.readBytes()))
    val book = SavedNovel(copies.filter { it.info == novel })
    runBlocking {
        val image = book.text(0).parts.filterIsInstance<BookPart.Picture>().single()
        check(book.picture(0, image.address)!!.contentEquals(page.readBytes()))
    }
    PrefManager.setVal(PrefName.OfflineMode, true)
    try {
        for (copy in copies) {
            if (copy.info.kind != Medium.Song) state.openCopy(copy, listOf(copy))
            when (copy.info.kind) {
                Medium.Song -> {
                    val audio = copy.info.source == ThemeFileKind.AUDIO.name
                    check(copy.part(0).readBytes().contentEquals((if (audio) silence else movie).readBytes()))
                    val player = SongPlayer(scope)
                    player.audioOnly = audio
                    player.start(listOf(copy.localSong()))
                    check(player.playing?.url == copy.part(0).path)
                    until("offline song ${copy.info.source}") { player.position > 0.25 }
                    player.stop()
                    continue
                }
                Medium.Manga -> {
                    val reader = checkNotNull(state.reading)
                    until("offline page") { reader.pictures.of(reader.chapter.images().first()).size != null }
                }
                Medium.Novel -> until("offline text") { state.novel?.textOf(0)?.parts?.any { it is BookPart.Words && it.text == "Morning." } == true }
                Medium.Anime -> until("offline video") { (state.watching?.position ?: 0) > 500 }
            }
            println("Opened offline ${copy.info.kind}")
            state.back()
        }
        PrefManager.setVal(PrefName.OfflineView, 0)
        draw("downloads", state)
        PrefManager.setVal(PrefName.OfflineView, 1)
        draw("downloads-grid", state)
        state.change(state.look.copy(mode = Look.LIGHT))
        draw("downloads-grid-light", state)
        PrefManager.setVal(PrefName.OfflineView, 0)
        draw("downloads-light", state)
        copies.forEach(reopened::delete)
        until("remove") { reopened.library.value.saved.isEmpty() && copies.none { it.folder.exists() } }
        draw("downloads-empty", state)
        println("Offline queue, retry, cancellation, restart, playback, reading and deletion passed")
    } finally {
        PrefManager.setVal(PrefName.OfflineMode, false)
        scope.cancel()
        root.deleteRecursively()
    }
}

internal fun testCover(id: Int): ByteArray {
    val canvas = java.awt.image.BufferedImage(320, 480, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val paint = canvas.createGraphics()
    val base = listOf(0x5F3B87, 0x134D6A, 0x962D50)[id - 31]
    paint.paint = java.awt.GradientPaint(0f, 0f, java.awt.Color(base), 180f, 440f, java.awt.Color(0xFFBD80))
    paint.fillRect(0, 0, 320, 480)
    paint.color = java.awt.Color(0xFFF4C2)
    paint.fillOval(36 + (id - 31) * 55, 84, 150, 150)
    repeat(5) { ridge ->
        paint.color = java.awt.Color(base).darker().let { java.awt.Color(it.red, it.green, it.blue, 130) }
        val points = java.awt.Polygon()
        for (x in 0..320) points.addPoint(x, 254 + ridge * 40 + (42 * kotlin.math.sin(x / 62.0 + ridge + id)).toInt())
        points.addPoint(320, 480)
        points.addPoint(0, 480)
        paint.fillPolygon(points)
    }
    paint.dispose()
    return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(canvas, "png", it) }.toByteArray()
}
