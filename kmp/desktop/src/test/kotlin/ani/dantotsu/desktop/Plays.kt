package ani.dantotsu.desktop

import ani.dantotsu.desktop.player.Side
import androidx.compose.runtime.Composable
import ani.dantotsu.desktop.player.Phase
import ani.dantotsu.desktop.player.PlayerPage
import ani.dantotsu.desktop.player.Watching
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.anime.SubtitlePick
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.sun.net.httpserver.HttpServer
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.ChapterType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.TimeStamp
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Headers

private const val LENGTH = 40
private const val ID = 999_000_111

internal class MadeUpSource(private val address: String, var result: String = "Made Up Band") : AnimeHttpSource() {
    override val baseUrl = address
    override val name = "Made up"
    override val lang = "en"
    override val supportsLatest = false
    val searches = java.util.concurrent.atomic.AtomicInteger()
    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage {
        searches.incrementAndGet()
        return AnimesPage(listOf(SAnime.create().apply { url = "/band"; title = result }), false)
    }
    override suspend fun getAnimeDetails(anime: SAnime) = anime
    override suspend fun getEpisodeList(anime: SAnime) =
        (1..3).map { SEpisode.create().apply { url = "/$it"; name = "Episode $it - Practice number $it"; episode_number = it.toFloat() } }
    override suspend fun getVideoList(episode: SEpisode): List<Video> {
        Thread.sleep(300)
        fun one(name: String, high: Int) = Video(
            videoUrl = "$address/video$high.mkv?${episode.url.drop(1)}${name.substringBefore(" -").filter(Char::isLetter).takeIf { it != "Studio" }.orEmpty()}", videoTitle = name, resolution = high, headers = Headers.headersOf("User-Agent", "made-up", "Referer", "$address/"),
            subtitleTracks = listOf(Track("$address/signs.ass", "English"), Track("$address/signs.ass", "German")),
            timestamps = listOf(TimeStamp(10.0, 20.0, "Opening", ChapterType.Opening)),
        )
        return listOf(one("Studio - 1080p", 1080), one("Studio - 720p", 720), one("Second Hall - 1080p", 1080), one("Garage - 1080p", 1080), one("Garage - 720p", 720))
    }
}

/**
 * Plays a made-up episode from a made-up source on this computer, by what the player's buttons and keys call, and draws it.
 * A page that leaves closes what it plays, which the pictures here must not.
 */
fun player(to: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    val label = text(ani.dantotsu.R.string.episode_n, "2")
    check(ani.dantotsu.desktop.player.systemEpisodeTitle("2", label) == label)
    check(ani.dantotsu.desktop.player.systemEpisodeTitle("2", "Spring") == "$label • Spring")
    val folder = to.resolve("made-up").apply { mkdirs() }
    val words = folder.resolve("words.srt").apply { writeText("1\n00:00:00,000 --> 00:00:39,000\nFrom inside the video\n") }
    for (high in listOf(1080, 720)) ffmpeg(
        "-f", "lavfi", "-i", "testsrc2=size=${high * 16 / 9}x$high:rate=30:duration=$LENGTH", "-f", "lavfi", "-i", "sine=440:duration=$LENGTH", "-f", "lavfi", "-i", "sine=660:duration=$LENGTH", "-i", words.path,
        "-map", "0", "-map", "1", "-map", "2", "-map", "3", "-metadata:s:a:0", "language=jpn", "-metadata:s:a:1", "language=eng", "-metadata:s:s:0", "language=eng",
        "-c:v", "libx264", "-preset", "ultrafast", "-g", "30", "-c:a", "aac", folder.resolve("video$high.mkv").path,
    )
    ffmpeg("-f", "lavfi", "-i", "gradients=size=1900x1070:c0=0x184a6e:c1=0xd98b5f:c2=0x3f8f7a:nb_colors=3:x0=0:y0=0:x1=1900:y1=1070", "-frames:v", "1", folder.resolve("banner.png").path)
    folder.resolve("signs.ass").writeText(ani.dantotsu.desktop.player.SUBTITLES)
    val asked = ConcurrentHashMap<String, String>()
    val log = java.util.concurrent.ConcurrentLinkedQueue<String>()
    val late = java.util.concurrent.atomic.AtomicBoolean(true)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        createContext("/") { call ->
            val file = folder.resolve(call.requestURI.path.drop(1))
            asked[call.requestURI.toString().drop(1)] = call.requestHeaders.getFirst("User-Agent").orEmpty() + " " + call.requestHeaders.getFirst("Referer").orEmpty()
            log += "${call.requestMethod} ${call.requestURI} ${call.requestHeaders.entries.filter { it.key in listOf("User-agent", "Referer", "Range") }}"
            runCatching {
                if (!file.isFile) { call.sendResponseHeaders(404, -1); return@runCatching }
                if (file.extension == "mkv" && late.getAndSet(false)) Thread.sleep(3_000)
                val from = call.requestHeaders.getFirst("Range")?.substringAfter("bytes=")?.substringBefore('-')?.toLongOrNull()
                val rest = file.length() - (from ?: 0)
                call.responseHeaders["Accept-Ranges"] = "bytes"
                if (from != null) call.responseHeaders["Content-Range"] = "bytes $from-${file.length() - 1}/${file.length()}"
                call.sendResponseHeaders(if (from != null) 206 else 200, rest)
                file.inputStream().use { it.skip(from ?: 0); it.copyTo(call.responseBody) }
            }
            call.close()
        }
        start()
    }
    val address = "http://127.0.0.1:${server.address.port}"
    @Suppress("UNCHECKED_CAST")
    val found = Extensions::class.java.getDeclaredField("animeFound").apply { isAccessible = true }.get(Extensions) as MutableStateFlow<List<AnimeExtension.Installed>>
    found.value = listOf(AnimeExtension.Installed("Made up", "made.up", "16.1", 1, 16.0, "en", false, false, false, null, listOf(MadeUpSource(address)), null))

    val media = Media(anime = Anime(totalEpisodes = 3), id = ID, name = "Made Up Band", nameRomaji = "Made Up Band", userPreferredName = "Made Up Band", isAdult = false).apply { banner = "$address/banner.png" }
    PrefManager.getAllCustomValsForMedia("").keys.filter { "$ID" in it }.forEach(PrefManager::removeCustomVal)
    PrefManager.setVal(PrefName.AskIndividualPlayer, false)
    // Somebody may sit at this computer.
    PrefManager.setCustomVal("desktop_volume", 0f)
    val titles = state.episodesOf(media).apply { follow("test") }
    until("the source's episodes are there") { titles.state.value.episodes.count { it.playable } == 3 }
    val first = titles.state.value.episodes.first { it.number == "1" }.key
    state.details[ID] = Load.Done(media)
    draw("player-title", 1300, 900) { TitlePage(state, Opened.Title(media, "none")) }

    state.watch(media, first)
    val watching = checkNotNull(state.watching)
    fun page(name: String, width: Int = 1300, height: Int = 760) = draw(name, width, height) { PlayerPage(state, watching, closes = false, side = when { name.endsWith("episodes") -> Side.EPISODES; "tracks" in name -> Side.TRACKS; else -> null }, tracksAt = if ("online" in name) 1 else if ("sync" in name) 2 else 0) }
    until("nothing is remembered, so there is a list") { (watching.phase as? Phase.Choosing)?.more == false }
    val list = checkNotNull((watching.phase as Phase.Choosing).list)
    println("list: ${list.list.entries.map { entry -> entry.refs.map { list.stream(it)?.video?.quality } }}")
    page("player-list")
    page("player-list-narrow", 640, 800)
    state.change(state.look.copy(theme = "SAIKOU", mode = Look.LIGHT))
    page("player-list-light")
    state.change(state.look.copy(theme = "OCEAN", mode = Look.DARK))
    check(!state.onVideo) { "the sidebar is gone before there is a video" }
    watching.choose(checkNotNull(list.stream(list.list.entries.first().refs.first())))
    until("it is on its way") { watching.phase == Phase.Playing }
    // A source that takes its time shows that it loads, until there is a picture.
    Thread.sleep(1_500)
    check(watching.position == 0L) { "the late video isn't late" }
    check(watching.waits) { "nothing shows that it loads" }
    page("player-loading")
    until("it plays") { watching.phase == Phase.Playing && watching.position > 1000 }
    check(!watching.waits) { "it plays and still shows that it loads" }
    check(state.onVideo)
    until("its length is known") { watching.duration in 39_000L..41_500L }
    until("the source's English subtitles are chosen") { watching.subtitle == SubtitlePick.OfSource(0) }
    until("the sound is Japanese") { watching.tracks.find { it.type == TrackType.AUDIO && it.selected }?.language == "jpn" }
    until("the opening can be skipped") { watching.skips.singleOrNull()?.type == "op" }
    check(asked.filterKeys { it.startsWith("video") || it == "signs.ass" }.let { it.size >= 2 && it.values.all { headers -> headers == "made-up $address/" } }) { "other headers: ${log.joinToString("\n")}" }
    watching.seekTo(12_000)
    until("it is at the opening") { watching.part != null && watching.position >= 12_000 }
    page("player-plays")
    watching.skip(checkNotNull(watching.part))
    until("it is behind the opening") { watching.position >= 20_000 && !watching.waits }
    watching.chooseSubtitle(SubtitlePick.InVideo(watching.tracks.first { it.type == TrackType.SUBTITLE && !it.external }.id))
    watching.chooseAudio(watching.tracks.last { it.type == TrackType.AUDIO })
    watching.changeSpeed(1.5f)
    watching.togglePause()
    until("it stands still") { watching.paused }
    Thread.sleep(300)
    page("player-paused")
    page("player-small", 700, 500)
    page("player-episodes")
    page("player-tracks")
    page("player-tracks-sync")
    watching.online.words = "Made Up Band Episode 1"
    watching.online.found = listOf("English" to "Wyzie", "English" to "OpenSubtitles", "German" to "SubSource", "Spanish" to "Wyzie").mapIndexed { index, (language, from) ->
        ani.dantotsu.connections.subtitles.OnlineSubtitle("$index", "[Studio] Made Up Band - 01 (1080p) $language", from, language, if (index == 0) "ASS" else "SRT") { ani.dantotsu.connections.subtitles.SubtitleText.of("1\n00:00:00,000 --> 00:00:39,000\nFrom somebody else\n") }
    }
    kotlinx.coroutines.runBlocking { watching.add(watching.online.found!!.first()) }
    until("a subtitle from elsewhere is on") { watching.subtitle is SubtitlePick.Added && watching.tracks.any { it.type == TrackType.SUBTITLE && it.selected && it.external } }
    Thread.sleep(300)
    page("player-tracks-online")
    watching.delaySubtitles(500)
    watching.delaySubtitles(-100)
    check(watching.subtitleDelay == 400L)
    page("player-tracks-sync-late")
    watching.delaySubtitles(null)
    check(watching.subtitleDelay == 0L)
    val shots = folder.resolve("shots")
    watching.screenshot(shots)
    until("a picture of the video is saved") { shots.listFiles().orEmpty().any { it.length() > 1000 } }
    println(shots.list().orEmpty().toList())
    watching.small = true
    page("player-float", 440, 248)
    watching.small = false
    watching.chooseSubtitle(SubtitlePick.InVideo(watching.tracks.first { it.type == TrackType.SUBTITLE && !it.external }.id))
    watching.changeStream()
    until("the list lies over the video") { watching.changing?.more == false }
    page("player-change")
    page("player-change-small", 700, 500)
    check(state.onVideo) { "changing the source left the video" }
    watching.leaveList()
    val left = watching.position
    state.back()
    check(state.watching == null && state.opened.isEmpty())
    check(ani.dantotsu.media.anime.WatchedEpisode(titles, first).startAt() == left) { "the place wasn't kept" }

    state.watch(media, first)
    val again = checkNotNull(state.watching)
    until("the remembered stream starts by itself where one was") { again.phase == Phase.Playing && again.position >= left - 1500 }
    until("the subtitles of the video are remembered") { again.subtitle is SubtitlePick.InVideo }
    until("the English sound is remembered") { again.tracks.find { it.type == TrackType.AUDIO && it.selected }?.language == "eng" }
    check(again.speed == 1.5f) { "speed ${again.speed}" }
    again.seekTo(36_500)
    until("the next episode starts by itself") { again.key != first && again.phase == Phase.Playing && again.position in 1..10_000 }
    println("plays ${again.episode?.number}, goes on with ${titles.next(0)}")
    again.open(titles.state.value.episodes.first { it.number == "3" }.key)
    until("the last one plays") { again.phase == Phase.Playing && again.position > 500 }
    check(again.neighbour(1) == null)
    again.next()
    check(again.episode?.number == "3")
    kotlinx.coroutines.runBlocking { again.add(words) }
    until("a file of one's own is on") { again.subtitle is SubtitlePick.Added }
    again.sleepIn(-1)
    state.back()
    state.watch(media, titles.state.value.episodes.first { it.number == "3" }.key)
    until("it is still on the next time") { state.watching?.subtitle is SubtitlePick.Added && state.watching?.phase == Phase.Playing }
    state.back()
    server.stop(0)
    println("the player works from the list to the next episode")
}

internal fun until(what: String, seconds: Int = 20, test: () -> Boolean) {
    repeat(seconds * 20) { if (test()) return println("ok: $what"); Thread.sleep(50) }
    error("never happened: $what")
}

internal fun ffmpeg(vararg words: String) {
    val job = ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", *words).inheritIO().start()
    check(job.waitFor() == 0) { "no video was made" }
}

/** Both reported mismatches, through the same parser and title state that supply the episode page. */
internal fun checkMatches(state: AppState) {
    val star = MadeUpSource("http://127.0.0.1", "Star Beat!: Hoshi no Kodou")
    @Suppress("UNCHECKED_CAST")
    val installed = Extensions::class.java.getDeclaredField("animeFound").apply { isAccessible = true }.get(Extensions) as MutableStateFlow<List<AnimeExtension.Installed>>
    installed.value = listOf(AnimeExtension.Installed("Made up", "made.up", "16.1", 1, 16.0, "en", false, false, false, null, listOf(star), null))
    fun title(id: Int, name: String, status: String) = Media(anime = Anime(totalEpisodes = 11), id = id, name = name,
        nameRomaji = name, userPreferredName = name, isAdult = false, status = status)
    val oshi = state.episodesOf(title(ID + 1, "OSHI NO KO", "FINISHED"))
    oshi.follow("test")
    until("the unrelated result is rejected") { oshi.from.search == ani.dantotsu.media.SourceSearch.NOTHING }
    check(star.searches.get() > 0 && oshi.from.match == null && oshi.state.value.episodes.none { it.playable })
    val before = star.searches.get()
    star.result = "Banished From the Heroes' Party"
    // Even an exact name must not make an upcoming season playable.
    val future = state.episodesOf(title(ID + 2, "Banished From the Heroes' Party", "NOT_YET_RELEASED"))
    future.follow("test")
    check(future.from.sources.isNotEmpty() && future.from.search == ani.dantotsu.media.SourceSearch.NONE)
    check(future.from.match == null && future.state.value.episodes.isEmpty() && star.searches.get() == before)
    println("ok: unrelated result and unreleased title")
}
