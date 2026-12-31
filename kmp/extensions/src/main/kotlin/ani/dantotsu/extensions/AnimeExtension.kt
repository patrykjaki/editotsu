package ani.dantotsu.extensions

import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.MultiDexFileReader
import com.googlecode.dex2jar.tools.BaksmaliBaseDexExceptionHandler
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import net.dongliu.apk.parser.ApkFile
import org.w3c.dom.Element
import suwayomi.tachidesk.manga.impl.util.BytecodeEditor
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.xml.parsers.DocumentBuilderFactory

/** An anime extension made for Android, loaded on a computer. */
class AnimeExtension(val packageName: String, val name: String, val version: String, val sources: List<AnimeSource>) {
    companion object {
        /** The oldest and newest interface the Android app takes, see its ExtensionLoader. */
        private val versions = 12..16
        private val prefixes = listOf("tachiyomi", "tachiyomix", "aniyomi", "aniyomix").map { "$it.animeextension" }

        /** [jars] keeps the translated code, so an extension is only translated once per version. */
        fun load(apk: File, jars: File): AnimeExtension {
            AndroidLayer.start(jars.parentFile)
            return ApkFile(apk).use { parsed ->
                val meta = parsed.apkMeta
                val about = metaData(parsed.manifestXml)
                val main = meta.versionName.substringBefore('.').toIntOrNull()
                if (main !in versions) throw IOException("Made for version $main of the interface, $versions are known")
                val classes = prefixes.firstNotNullOfOrNull { about["$it.class"] } ?: throw IOException("Not an anime extension")

                val jar = File(jars, "${meta.packageName}-${meta.versionCode}-${apk.lastModified()}.jar")
                if (!jar.exists()) translate(apk, jar)
                val loader = ExtensionClassLoader(jar, AnimeExtension::class.java.classLoader)
                val sources = classes.split(';').map(String::trim).flatMap { name ->
                    val full = if (name.startsWith('.')) meta.packageName + name else name
                    when (val made = Class.forName(full, false, loader).getDeclaredConstructor().newInstance()) {
                        is AnimeSource -> listOf(made)
                        is AnimeSourceFactory -> made.createSources()
                        else -> throw IOException("$full is not a source")
                    }
                }
                AnimeExtension(meta.packageName, about["aniyomix.name"] ?: meta.label.substringAfter(": "), meta.versionName, sources)
            }
        }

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
            BytecodeEditor.fixAndroidClasses(half.toPath())
            Files.move(half.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
