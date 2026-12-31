package ani.dantotsu.extensions

import ani.dantotsu.parsers.AnimeSources
import eu.kanade.tachiyomi.animesource.model.SAnime
import java.io.File
import kotlin.system.exitProcess
import kotlin.time.measureTimedValue
import kotlinx.coroutines.runBlocking

/** Adds an extension and goes the app's own way from a search to its videos. Prints how much it found, not where. */
fun main(args: Array<String>): Unit = runBlocking {
    val folder = File(System.getProperty("java.io.tmpdir"), "editotsu-extension-try")
    AndroidLayer.start(folder)
    Extensions.start(File(folder, "extensions"))
    val (name, loading) = measureTimedValue { Extensions.add(File(args[0])) }
    println("$name: ${Extensions.anime.value.sumOf { it.sources.size }} anime, ${Extensions.manga.value.sumOf { it.sources.size }} manga source(s), loaded in $loading")
    val parser = AnimeSources[AnimeSources.names.indexOf(name)]
    val (shows, searching) = measureTimedValue { parser.search(args[1]) }
    println("search: ${shows.size} in $searching: ${shows.take(3).map { it.name }}")
    val show = shows.first()
    val (episodes, listing) = measureTimedValue { parser.loadEpisodes(show.link, show.extra, show.sAnime ?: SAnime.create()) }
    println("episodes: ${episodes.size} in $listing: ${episodes.take(3).map { it.number }}")
    val episode = episodes.first()
    val (servers, asking) = measureTimedValue { parser.loadVideoServers(episode.link, episode.extra, episode.sEpisode!!) }
    println("videos: ${servers.size} in $asking")
    exitProcess(0)
}
