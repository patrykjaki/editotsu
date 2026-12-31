package ani.dantotsu.extensions

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.system.exitProcess
import kotlin.time.measureTimedValue

/** Loads an extension, searches, and goes all the way to its videos. Prints how much it found, not where. */
fun main(args: Array<String>): Unit = runBlocking {
    val folder = File(System.getProperty("java.io.tmpdir"), "editotsu-extension-try")
    val (extension, loading) = measureTimedValue { AnimeExtension.load(File(args[0]), File(folder, "jars")) }
    println("${extension.name} ${extension.version}: ${extension.sources.size} source(s), loaded in $loading")
    val source = extension.sources.filterIsInstance<AnimeCatalogueSource>().first()
    val (page, searching) = measureTimedValue { source.getSearchAnime(1, args[1], AnimeFilterList()) }
    println("search: ${page.animes.size} in $searching: ${page.animes.take(3).map { it.title }}")
    val anime = page.animes.first()
    val (episodes, listing) = measureTimedValue { source.getEpisodeList(anime) }
    println("episodes: ${episodes.size} in $listing: ${episodes.take(3).map { it.name }}")
    val (hosters, asking) = measureTimedValue { source.getHosterList(episodes.last()) }
    println("video lists: ${hosters.size} in $asking, videos: ${hosters.sumOf { it.videoList.orEmpty().size }}")
    exitProcess(0)
}
