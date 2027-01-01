package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.sun.net.httpserver.HttpServer
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking

/** Goes through a made-up repository on this computer, from adding it to updating from it, and draws the page on the way. */
fun stores(state: AppState, look: Look, apk: File, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) = runBlocking {
    val name = Extensions.add(apk)
    val real = Extensions.anime.value.first { it.name == name }
    Extensions.remove(real.pkgName)
    check(Extensions.anime.value.isEmpty())

    fun line(name: String, packageName: String, lang: String, version: String, code: Long, adult: Int = 0) =
        """{"name":"Aniyomi: $name","pkg":"$packageName","apk":"$packageName.apk","lang":"$lang","code":$code,"version":"$version","nsfw":$adult}"""
    var newest = 0L
    fun list() = buildList {
        add(line(real.name, real.pkgName, "all", real.versionName + if (newest > 0) ".$newest" else "", real.versionCode + newest))
        listOf("Guitar Shows" to "en", "Tea Time" to "ja", "Light Music" to "en", "School Live" to "de", "A very long name for an extension that has to end somewhere on the line" to "pt-BR")
            .forEachIndexed { at, (name, lang) -> add(line(name, "made.up.number$at", lang, "14.$at", 1)) }
        add(line("Only for adults", "made.up.adult", "en", "14.1", 1, adult = 1))
        add(line("Too new", "made.up.toonew", "en", "99.1", 1))
    }.joinToString(",", "[", "]")
    val icon = ByteArrayOutputStream().also { to ->
        ImageIO.write(BufferedImage(96, 96, BufferedImage.TYPE_INT_RGB).apply { createGraphics().run { color = Color(210, 90, 130); fillRect(0, 0, 96, 96); color = Color.WHITE; fillOval(24, 24, 48, 48) } }, "png", to)
    }.toByteArray()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { call ->
            val path = call.requestURI.path
            val answer = when {
                path.endsWith("index.min.json") -> list().toByteArray()
                // Every address gives the same file, so all but one are another extension than they say.
                path.endsWith(".apk") -> apk.readBytes()
                path.endsWith("number0.png") || path.endsWith("number2.png") -> icon
                else -> null
            }
            call.sendResponseHeaders(if (answer == null) 404 else 200, answer?.size?.toLong() ?: -1)
            answer?.let(call.responseBody::write)
            call.close()
        }
        start()
    }
    val address = "http://127.0.0.1:${server.address.port}/index.min.json"
    val kept = listOf(PrefName.AnimeExtensionRepos, PrefName.MangaExtensionRepos).onEach { PrefManager.setVal(it, emptySet<String>()) }
    val adult = PrefManager.getVal<Boolean>(PrefName.NSFWExtension)
    try {
        state.settingsPart = Part.EXTENSIONS
        ExtensionStores.refresh().join()
        draw("stores-none", 1180, 760) { SettingsPage(state) }

        val link = "aniyomi://add-repo?url=" + java.net.URLEncoder.encode(address, Charsets.UTF_8)
        state.offeredRepository = checkNotNull(repositoryIn(link)).also { check(it.address == address && it.type == MediaType.ANIME) }
        check(repositoryIn("editotsu://anilist#nothing") == null && repositoryIn("aniyomi://add-repo?url=nonsense") == null && repositoryIn("aniyomi://add-repo?url=%zz") == null)
        check(repositoryIn("editotsu://add-repo?type=manga&url=somebody/something")?.type == MediaType.MANGA)
        draw("stores-question", 1180, 760) { SettingsPage(state) }
        state.offeredRepository = null

        // One that doesn't answer takes nothing away from the other.
        ExtensionStores.add("http://127.0.0.1:1/index.min.json", MediaType.ANIME)
        ExtensionStores.add(address, MediaType.ANIME)
        check(ExtensionStores.has(address, MediaType.ANIME) && !ExtensionStores.has(address, MediaType.MANGA))
        ExtensionStores.refresh().join()
        val offers = ExtensionStores.state.value.offers
        check(!ExtensionStores.state.value.asking && ExtensionStores.state.value.repositories.size == 2)
        check(offers.size == 7 && offers.none { it.name == "Too new" }) { offers.map { it.name } }
        PrefManager.setVal(PrefName.NSFWExtension, false)
        check(ExtensionStores.reading.shown(offers, "", "all", false).size == 6 && ExtensionStores.reading.shown(offers, "tea", "all", false).single().lang == "ja")
        draw("stores-available", 1180, 760) { SettingsPage(state) }

        draw("stores-repositories", 1180, 760) { Repositories(MediaType.ANIME, ExtensionStores.state.value.repositories, null, {}) {} }

        // Another extension than the repository says must not come in.
        val wrong = runCatching { ExtensionStores.install(offers.first { it.packageName == "made.up.number0" }) }.exceptionOrNull()
        check(wrong != null && Extensions.anime.value.isEmpty()) { "a file of another extension was taken" }
        println("refused: ${wrong.message}")

        ExtensionStores.install(offers.first { it.packageName == real.pkgName })
        check(Extensions.anime.value.single().pkgName == real.pkgName)
        check(ExtensionStores.updates(offers).isEmpty()) { "offers an update to the same version" }
        newest = 1
        ExtensionStores.refresh().join()
        check(ExtensionStores.updates(ExtensionStores.state.value.offers).keys == setOf(real.pkgName)) { "misses the update" }
        draw("stores-installed", 1180, 620) { SettingsPage(state) }
        check(ExtensionStores.update(setOf(real.pkgName)).isEmpty() && Extensions.anime.value.size == 1)
        check(ExtensionStores.state.value.working.isEmpty())

        state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
        Extensions.remove(real.pkgName)
        draw("stores-light", 1180, 760) { SettingsPage(state) }
        draw("stores-narrow", 390, 760) { CompositionLocalProvider(LocalPageStart provides 16.dp) { SettingsPage(state) } }
        state.change(look)

        ExtensionStores.remove(ExtensionStores.state.value.repositories.first { it.address == address })
        ExtensionStores.refresh().join()
        val left = ExtensionStores.state.value
        check(left.offers.isEmpty() && left.repositories.size == 1) { "${left.repositories.map { it.address }} ${left.offers.size}" }
        println("the made-up repository works from adding to removing")
    } finally {
        server.stop(0)
        kept.forEach { PrefManager.setVal(it, emptySet<String>()) }
        PrefManager.setVal(PrefName.NSFWExtension, adult)
    }
}
