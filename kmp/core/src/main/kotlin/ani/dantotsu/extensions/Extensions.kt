package ani.dantotsu.extensions

import ani.dantotsu.currContext
import ani.dantotsu.parsers.novel.LnReaderExtensionManager
import ani.dantotsu.parsers.novel.LnReaderInstalledPlugin
import ani.dantotsu.util.Logger
import com.android.apksig.ApkVerifier
import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.MultiDexFileReader
import com.googlecode.dex2jar.tools.BaksmaliBaseDexExceptionHandler
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.extension.util.ExtensionLibs
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.MangaSource
import eu.kanade.tachiyomi.source.SourceFactory
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.dongliu.apk.parser.ApkFile
import org.w3c.dom.Element

/**
 * The extensions made for Android, on a computer. Each stays as the file it came as, in the app's own folder.
 * What is accepted follows the Android app's ExtensionLoader.
 */
object Extensions {
    private val animeFound = MutableStateFlow<List<AnimeExtension.Installed>>(emptyList())
    private val mangaFound = MutableStateFlow<List<MangaExtension.Installed>>(emptyList())
    val anime: StateFlow<List<AnimeExtension.Installed>> = animeFound
    val manga: StateFlow<List<MangaExtension.Installed>> = mangaFound

    /** Novels come from scripts, which have a place and a manager of their own. */
    val novelPlugins by lazy { LnReaderExtensionManager(checkNotNull(currContext())) }
    val novels: StateFlow<List<LnReaderInstalledPlugin>> get() = novelPlugins.installedPluginsFlow

    private lateinit var folder: File

    /** Loads what is in [folder]. One that can't be loaded is left out and doesn't keep the others from working. */
    @Synchronized
    fun start(folder: File) {
        this.folder = folder.apply { mkdirs() }
        folder.listFiles { file -> file.extension == "apk" }.orEmpty().sortedBy { it.name }.forEach { file ->
            try {
                show(load(file))
            } catch (e: Throwable) {
                Logger.log("Extension ${file.name} not loaded: $e")
            }
        }
    }

    /**
     * Takes [apk] in, or updates the one that is there. Returns its name. Throws with a reason when it can't be used, also when it
     * isn't the [expected] package.
     */
    @Synchronized
    fun add(apk: File, expected: String? = null): String {
        val signer = signer(apk) ?: throw IOException("The file has no valid signature")
        val name = ApkFile(apk).use { it.apkMeta.packageName }
        if (!packageName.matches(name)) throw IOException("The file has no valid name")
        if (expected != null && name != expected) throw IOException("The file is another extension")
        val place = File(folder, "$name.apk")
        if (place.exists() && signer(place) != signer) throw IOException("The installed version is from somebody else. Remove it first.")
        // Tried before it takes the old one's place.
        val fresh = File(folder, "$name.new")
        try {
            apk.copyTo(fresh, overwrite = true)
            val loaded = load(fresh)
            Files.move(fresh.toPath(), place.toPath(), StandardCopyOption.REPLACE_EXISTING)
            show(loaded)
            return loaded.name
        } finally {
            fresh.delete()
        }
    }

    @Synchronized
    fun remove(packageName: String) {
        animeFound.value = animeFound.value.filter { it.pkgName != packageName }
        mangaFound.value = mangaFound.value.filter { it.pkgName != packageName }
        File(folder, "$packageName.apk").delete()
        jars.listFiles { file -> file.name.startsWith("$packageName-") }.orEmpty().forEach { it.delete() }
    }

    private val packageName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val jars get() = File(folder, "translated")

    private class Loaded(val name: String, val anime: AnimeExtension.Installed? = null, val manga: MangaExtension.Installed? = null)

    private fun show(loaded: Loaded) {
        loaded.anime?.let { new -> animeFound.value = (animeFound.value.filter { it.pkgName != new.pkgName } + new).sortedBy { it.name.lowercase() } }
        loaded.manga?.let { new -> mangaFound.value = (mangaFound.value.filter { it.pkgName != new.pkgName } + new).sortedBy { it.name.lowercase() } }
    }

    /** Who signed it, checked against the whole file; null when that doesn't hold. */
    private fun signer(apk: File): Set<String>? {
        val result = ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(26).build().verify()
        if (!result.isVerified) return null
        return result.signerCertificates.map { MessageDigest.getInstance("SHA-256").digest(it.encoded).joinToString("") { byte -> "%02x".format(byte) } }
            .toSet().takeIf { it.isNotEmpty() }
    }

    private val animePrefixes = listOf("tachiyomi", "tachiyomix", "aniyomi", "aniyomix").map { "$it.animeextension" }
    private const val MANGA_PREFIX = "tachiyomi.extension"

    /** Goes up when the translation changes, so that what an older one made is made anew. */
    private const val TRANSLATION = 2

    private fun load(apk: File): Loaded = ApkFile(apk).use { parsed ->
        val meta = parsed.apkMeta
        val about = metaData(parsed.manifestXml)
        val animeClasses = animePrefixes.firstNotNullOfOrNull { about["$it.class"] }
        val classes = animeClasses ?: about["$MANGA_PREFIX.class"] ?: throw IOException("Not an anime or manga extension")
        val version = meta.versionName.orEmpty()
        val parts = version.split('.')
        val stated = if (animeClasses != null) listOf("aniyomix.extensionLib", "tachiyomix.extensionLib", "tachiyomi.animeextensionLib", "aniyomi.animeextensionLib")
        else listOf("tachiyomix.extensionLib", "tachiyomi.extensionLib", "mihon.extensionLib")
        val major = parts[0].toDoubleOrNull()
        val lib = stated.firstNotNullOfOrNull { about[it]?.toDoubleOrNull()?.takeIf { number -> number != 0.0 } }
            ?: (if (animeClasses != null && major != null && major >= 10) major else parts.take(2).joinToString(".").toDoubleOrNull())
        val known = if (animeClasses != null) lib != null && lib.toInt() in ExtensionLibs.ANIME_LIB_VERSION_MIN..ExtensionLibs.ANIME_LIB_VERSION_MAX else lib != null && lib in ExtensionLibs.MANGA_LIB_VERSION_MIN..ExtensionLibs.MANGA_LIB_VERSION_MAX + 0.09
        if (lib == null || !known) throw IOException("Made for version ${lib ?: version} of the interface, which isn't supported")

        val jar = File(jars, "${meta.packageName}-${meta.versionCode}-${sum(apk)}-$TRANSLATION.jar")
        if (!jar.exists()) {
            jars.listFiles { file -> file.name.startsWith("${meta.packageName}-") }.orEmpty().forEach { it.delete() }
            translate(apk, jar)
        }
        val loader = ExtensionClassLoader(jar, Extensions::class.java.classLoader)
        val made = classes.split(';').map(String::trim).map { name ->
            Class.forName(if (name.startsWith('.')) meta.packageName + name else name, false, loader).getDeclaredConstructor().newInstance()
        }
        val code = meta.versionCode ?: 0L
        if (animeClasses != null) {
            val sources = made.flatMap { if (it is AnimeSourceFactory) it.createSources() else listOf(it as AnimeSource) }
            val name = about["aniyomix.name"] ?: meta.label.substringAfter("Aniyomi: ")
            Loaded(name, anime = AnimeExtension.Installed(
                name, meta.packageName, version, code, lib, language(sources.filterIsInstance<AnimeCatalogueSource>().map { it.lang }),
                isNsfw = (about["aniyomix.contentWarning"]?.toIntOrNull() ?: 0) > 0 || animePrefixes.any { about["$it.nsfw"] == "1" },
                hasReadme = false, hasChangelog = false, pkgFactory = null, sources = sources, icon = null,
            ))
        } else {
            val sources = made.flatMap { if (it is SourceFactory) it.createSources() else listOf(it as MangaSource) }
            val name = about["tachiyomix.name"] ?: meta.label.substringAfter("Tachiyomi: ")
            Loaded(name, manga = MangaExtension.Installed(
                name, meta.packageName, version, code, lib, language(sources.filterIsInstance<CatalogueSource>().map { it.lang }),
                isNsfw = about["$MANGA_PREFIX.nsfw"] == "1",
                hasReadme = false, hasChangelog = false, pkgFactory = null, sources = sources, icon = null,
            ))
        }
    }

    /** Why an extension couldn't be added, in one line: Java adds pages of code to some of its reasons. */
    fun reason(problem: Throwable): String =
        problem.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim() ?: problem.javaClass.simpleName

    private fun language(all: List<String>) = all.distinct().let { if (it.size > 1) "all" else it.firstOrNull().orEmpty() }

    private fun sum(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).take(8).joinToString("") { "%02x".format(it) }

    private fun metaData(manifest: String): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val nodes = factory.newDocumentBuilder().parse(manifest.byteInputStream()).getElementsByTagName("meta-data")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("android:name") to it.getAttribute("android:value") }
    }

    /** Android's code to Java's. Written next to its place first, so a half one is never taken for a whole one. */
    private fun translate(apk: File, jar: File) {
        jar.parentFile.mkdirs()
        val half = File(jar.path + ".half").also { it.delete() }
        val problems = BaksmaliBaseDexExceptionHandler()
        Dex2jar.from(MultiDexFileReader.open(apk.readBytes())).withExceptionHandler(problems)
            .reUseReg(false).topoLogicalSort().skipDebug(true).optimizeSynchronized(false).printIR(false)
            .noCode(false).skipExceptions(false).dontSanitizeNames(true).computeFrames(true)
            .to(half.toPath())
        if (problems.hasException()) {
            half.delete()
            throw IOException("Couldn't translate ${apk.name}")
        }
        AndroidNames.putInto(half.toPath())
        Files.move(half.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
