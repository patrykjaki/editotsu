package ani.dantotsu.extensions

import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.getAppString
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.network.AndroidCookieJar
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import kotlin.system.exitProcess

/** Asks AniList through the app's own code, signed out. */
fun main(): Unit = runBlocking {
    AndroidLayer.start(File(System.getProperty("java.io.tmpdir"), "editotsu-core-try"))
    println("text: ${getAppString(R.string.app_name)}, setting: ${PrefManager.getVal<Int>(PrefName.DohProvider)}")
    Anilist.query.loadAnimeList(onList = false).forEach { (row, media) -> println("anime $row: ${media.size} ${media.firstOrNull()?.userPreferredName}") }
    Anilist.query.loadMangaList(onList = false).forEach { (row, media) -> println("manga $row: ${media.size} ${media.firstOrNull()?.userPreferredName}") }
    val site = "https://example.com/".toHttpUrl()
    val jar = AndroidCookieJar()
    jar.saveFromResponse(site, listOf(checkNotNull(Cookie.parse(site, "seen=yes; Max-Age=600"))))
    println("cookies: ${jar.get(site).map { "${it.name}=${it.value}" }}")
    val now = System.currentTimeMillis() / 1000
    println("calendar: ${Anilist.query.recentlyUpdated(now, now + 86_400)?.size}")
    val found = Anilist.query.searchAniManga("ANIME", page = 1, perPage = 10, search = "Sousou no Frieren", sort = Anilist.sortBy[0])
    println("search: ${found?.results?.size} ${found?.results?.firstOrNull()?.userPreferredName}")
    val media = found?.results?.firstOrNull()?.let { Anilist.query.mediaDetails(it) }
    println("details: ${media?.genres}, ${media?.relations?.size} related, ${media?.recommendations?.size} recommended, ${media?.characters?.size} characters")
    println("genres: ${Anilist.query.getGenresAndTags()} ${Anilist.genres?.size}")
    exitProcess(0)
}
