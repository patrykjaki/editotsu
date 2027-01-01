package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import ani.dantotsu.desktop.player.Phase
import ani.dantotsu.desktop.player.PlayerPage
import ani.dantotsu.desktop.player.Torrents
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.torrent.TorrentLibrary
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import ani.dantotsu.torrent.TorrentServerManager
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.address
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.ip_filter
import org.libtorrent4j.swig.settings_pack

private const val TITLE = 999_000_222
private const val PIECE = 256 * 1024

private class Shared(private val magnets: List<Pair<String, String>>) : AnimeHttpSource() {
    override val baseUrl = "http://127.0.0.1"
    override val name = "Made up shares"
    override val lang = "en"
    override val supportsLatest = false
    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList) = AnimesPage(listOf(SAnime.create().apply { url = "/band"; title = "Made Up Band" }), false)
    override suspend fun getAnimeDetails(anime: SAnime) = anime
    override suspend fun getEpisodeList(anime: SAnime) = (1..2).map { SEpisode.create().apply { url = "/$it"; name = "Episode $it"; episode_number = it.toFloat() } }
    override suspend fun getVideoList(episode: SEpisode) = magnets.map { (name, magnet) -> Video(videoUrl = magnet, videoTitle = name, resolution = 1080) }
}

/** The .torrent of [folder]. */
private fun torrentOf(folder: File): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    fun write(it: Any): Unit = when (it) {
        is Int, is Long -> out.write("i${it}e".toByteArray())
        is String -> write(it.toByteArray())
        is ByteArray -> { out.write("${it.size}:".toByteArray()); out.write(it) }
        is List<*> -> { out.write('l'.code); it.forEach { write(it!!) }; out.write('e'.code) }
        is Map<*, *> -> { out.write('d'.code); it.entries.sortedBy { it.key as String }.forEach { write(it.key!!); write(it.value!!) }; out.write('e'.code) }
        else -> error("$it")
    }
    val files = folder.listFiles()!!.sorted()
    val all = files.map { it.readBytes() }.reduce(ByteArray::plus)
    val sums = (0 until all.size step PIECE).map { from -> java.security.MessageDigest.getInstance("SHA-1").digest(all.copyOfRange(from, minOf(all.size, from + PIECE))) }.reduce(ByteArray::plus)
    write(mapOf("info" to mapOf("name" to folder.name, "piece length" to PIECE, "pieces" to sums, "files" to files.map { mapOf("length" to it.length(), "path" to listOf(it.name)) })))
    return out.toByteArray()
}

/** Starts the app's engine so that it reaches nothing but this computer, before it knows of any torrent: nobody out there hears of the made-up video. */
private fun startFencedIn() {
    val manager = Torrents.engine
    check(manager.getActiveTorrentHashes().isEmpty())
    manager.start()
    val session = (TorrentServerManager::class.java.getDeclaredField("sessionManager\$delegate").apply { isAccessible = true }.get(manager) as Lazy<*>).value as SessionManager
    val wrong = error_code()
    fun at(words: String) = address.from_string(words, wrong).also { check(wrong.value() == 0) { wrong.message() } }
    // It holds for the trackers too.
    session.swig().set_ip_filter(ip_filter().apply {
        add_rule(at("0.0.0.0"), at("126.255.255.255"), 1)
        add_rule(at("128.0.0.0"), at("255.255.255.255"), 1)
        add_rule(at("::2"), at("ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff"), 1)
    })
    session.stopDht()
    session.applySettings(SettingsPack().apply {
        listOf(settings_pack.bool_types.enable_dht, settings_pack.bool_types.enable_lsd, settings_pack.bool_types.enable_upnp, settings_pack.bool_types.enable_natpmp).forEach { setBoolean(it.swigValue(), false) }
    })
    val stands = session.swig().get_ip_filter()
    check(stands.access(at("8.8.8.8")) == 1L && stands.access(at("2001:4860::1")) == 1L && stands.access(at("127.0.0.1")) == 0L) { "the fence doesn't stand" }
    println("ok: the engine reaches only this computer")
}

/** Plays a made-up video that a second engine on this computer shares. */
fun shares(to: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    check(TorrentLibrary.isThere) { "no engine" }
    val folder = to.resolve("made-up/batch").apply { mkdirs() }
    for (number in 1..2) ffmpeg("-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=30:duration=40", "-f", "lavfi", "-i", "sine=440:duration=40", "-c:v", "libx264", "-preset", "ultrafast", "-b:v", "8M", "-g", "30", "-c:a", "aac", folder.resolve("Made Up Band - 0$number.mkv").path)
    val made = to.resolve("made-up/batch.torrent").apply { writeBytes(torrentOf(folder)) }
    val info = TorrentInfo(made)
    val off = SettingsPack().apply {
        listOf(settings_pack.bool_types.enable_dht, settings_pack.bool_types.enable_lsd, settings_pack.bool_types.enable_upnp, settings_pack.bool_types.enable_natpmp).forEach { setBoolean(it.swigValue(), false) }
        setString(settings_pack.string_types.listen_interfaces.swigValue(), "127.0.0.1:18765")
    }
    val other = SessionManager().apply { start(SessionParams(off)); download(info, folder.parentFile) }
    val hash = info.infoHash().toHex()
    val files = (0 until info.numFiles()).associateBy { info.files().filePath(it).substringAfterLast('/') }
    fun magnet(number: Int) = "magnet:?xt=urn:btih:$hash&dn=Made+Up+Band&x.pe=127.0.0.1:18765&index=${files.getValue("Made Up Band - 0$number.mkv")}"

    @Suppress("UNCHECKED_CAST")
    val found = Extensions::class.java.getDeclaredField("animeFound").apply { isAccessible = true }.get(Extensions) as MutableStateFlow<List<AnimeExtension.Installed>>
    found.value = listOf(AnimeExtension.Installed("Made up shares", "made.up.shares", "16.1", 1, 16.0, "en", false, false, false, null, listOf(Shared(listOf("[Garage] Made Up Band - 01 (1080p) [300 MB] 12 seeders" to magnet(1), "[Studio] Made Up Band - 02 (1080p) [300 MB] 3 seeders" to magnet(2)))), null))

    fun until(what: String, seconds: Int = 20, test: () -> Boolean) {
        repeat(seconds * 20) { if (test()) return println("ok: $what"); Thread.sleep(50) }
        error("never happened: $what")
    }
    val media = Media(anime = Anime(totalEpisodes = 2), id = TITLE, name = "Made Up Band", nameRomaji = "Made Up Band", userPreferredName = "Made Up Band", isAdult = false)
    PrefManager.getAllCustomValsForMedia("").keys.filter { "$TITLE" in it }.forEach(PrefManager::removeCustomVal)
    PrefManager.setVal(PrefName.AskIndividualPlayer, false)
    PrefManager.setVal(PrefName.TorrentEnabled, false)
    PrefManager.setCustomVal("desktop_volume", 0f)
    val titles = state.episodesOf(media).apply { follow("test") }
    until("the source's episodes are there") { titles.state.value.episodes.count { it.playable } == 2 }
    val first = titles.state.value.episodes.first { it.number == "1" }.key
    state.watch(media, first)
    val watching = checkNotNull(state.watching)
    fun page(name: String) = draw(name, 1300, 760) { PlayerPage(state, watching, closes = false) }
    until("there is a list") { (watching.phase as? Phase.Choosing)?.more == false }
    val list = checkNotNull((watching.phase as Phase.Choosing).list)
    page("shares-list")
    watching.choose(checkNotNull(list.stream(list.list.entries.flatMap { it.refs }.first())))
    until("it asks before torrents go on") { watching.asksForTorrents != null }
    page("shares-asks")
    startFencedIn()
    val before = System.nanoTime()
    watching.answerTorrents(true)
    until("it plays", 45) { watching.phase == Phase.Playing && watching.position > 500 }
    println("ok: from yes to the picture in ${(System.nanoTime() - before) / 1_000_000} ms")
    until("more of it is loaded than mpv keeps, or all") { watching.loadedTo >= minOf(watching.duration - 500, 30_000) }
    val jumped = System.nanoTime()
    watching.seekTo(33_000)
    until("it jumps") { watching.position >= 33_000 && !watching.waits }
    println("ok: jumped in ${(System.nanoTime() - jumped) / 1_000_000} ms")
    page("shares-plays")
    state.back()
    check(state.watching == null)
    check(Torrents.engine.getActiveTorrentHashes().isNotEmpty()) { "gone at once" }
    state.watch(media, first)
    val again = checkNotNull(state.watching)
    until("the same one starts by itself") { again.phase == Phase.Playing && again.position > 30_000 }
    state.back()
    val own = ani.dantotsu.torrent.OwnTorrent.read(magnet(1), "Mine", media, titles.episode(first))
    check(own.files.size == 2 && own.suggested?.displayName == "Made Up Band - 01.mkv") { "the files: ${own.files}" }
    draw("shares-own", 1180, 760) { OwnTorrentSheet(state, AsksForOwnTorrent(given = made)) {} }
    val alone = own.playAlone(own.files.last())
    check(alone.media.id < 0)
    state.watch(alone.media, alone.episodeKey)
    val mine = checkNotNull(state.watching)
    until("a torrent of one's own plays") { mine.phase == Phase.Playing && mine.position > 500 }
    draw("shares-alone", 1300, 760) { PlayerPage(state, mine, closes = false) }
    state.back()
    state.watch(media, first, own.playAs(checkNotNull(titles.episode(first)), media, own.files.first()))
    val instead = checkNotNull(state.watching)
    until("it plays as an episode too") { instead.phase == Phase.Playing && instead.position > 500 }
    state.back()
    // The engine keeps what it loaded ahead for half a minute.
    until("nothing is left running", 35) { Torrents.engine.removeIdleTorrents(graceMs = 0); Torrents.engine.getActiveTorrentHashes().isEmpty() }
    Torrents.engine.stop()
    other.stop()
    println("torrents play")
}
