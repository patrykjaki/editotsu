package ani.dantotsu.desktop

import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import java.io.File
import kotlin.system.exitProcess
import kotlin.system.measureTimeMillis

/** The home page of the last time comes back whole, only for its own account, and a broken file is as good as none: a folder to use */
fun main(vararg args: String) {
    val folder = File(args[0]).apply { mkdirs() }
    startApp(folder)
    val file = folder.resolve("home")
    val rows = List(8) { row ->
        HomeRow("Row $row", "key $row", List(50) {
            Media(
                anime = Anime(totalEpisodes = 12, nextAiringEpisode = it), id = row * 100 + it, name = "Title $it", nameRomaji = "Title $it",
                userPreferredName = "Title $it", isAdult = false, userProgress = it,
            )
        })
    }
    val same = { found: List<HomeRow>? ->
        found?.map { row -> Triple(row.heading, row.key, row.media.map { listOf(it.id, it.userPreferredName, it.userProgress, it.anime?.nextAiringEpisode) }) }
    }
    LastHome.save(rows, 7, file)
    var found: List<HomeRow>? = null
    val took = measureTimeMillis { found = LastHome.read(7, file) }
    check(same(found) == same(rows)) { "not what was saved" }
    check(LastHome.read(8, file) == null) { "shown to another account" }
    check(file.isFile) { "another account deletes it" }
    file.writeBytes(file.readBytes().copyOf(500))
    check(LastHome.read(7, file) == null && !file.exists()) { "half a file was kept" }
    check(LastHome.read(7, file) == null) { "found without a file" }
    LastHome.save(rows, 7, file)
    LastHome.forget(file)
    check(!file.exists()) { "not forgotten" }
    println("home: all right, ${rows.sumOf { it.media.size }} titles read in $took ms")
    exitProcess(0)
}
