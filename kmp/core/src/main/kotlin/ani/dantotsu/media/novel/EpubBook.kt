package ani.dantotsu.media.novel

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

/** An EPUB file. [files] are read one after another; [entries] is the table of contents, which can lead into the middle of one. */
class EpubBook private constructor(
    private val zip: ZipFile, val title: String, val authors: List<String>, val identifier: String, val files: List<String>, val entries: List<Entry>, private val cover: String?,
) : Closeable {
    data class Entry(val name: String, val file: String, val place: String?, val depth: Int = 0) {
        val address get() = if (place == null) file else "$file#$place"
    }

    fun text(file: String): BookText = BookText.of(read(file)?.toString(Charsets.UTF_8) ?: throw IOException("The book has no $file"))

    /** A picture that [file] names as [address]. */
    fun picture(file: String, address: String): ByteArray? = read(resolve(file, address))

    fun cover(): ByteArray? = cover?.let(::read)

    /** Where a link in [file] leads: another file of the book, and a place in it. Null when it leads out of the book. */
    fun target(file: String, link: String): Pair<String, String?>? {
        if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(link)) return null
        val to = if (link.startsWith("#")) file else resolve(file, link)
        return (to to link.substringAfter('#', "").ifEmpty { null }).takeIf { it.first in files }
    }

    private fun read(name: String): ByteArray? = entry(zip, name)?.let { one ->
        if (one.size > LARGEST) throw IOException("The book is not valid")
        zip.getInputStream(one).use { it.readNBytes(LARGEST.toInt()) }
    }

    override fun close() = zip.close()

    companion object {
        /** No part of a real book is larger. */
        private const val LARGEST = 64L * 1024 * 1024

        private fun entry(zip: ZipFile, name: String) = zip.getEntry(name) ?: zip.entries().asSequence().find { it.name.equals(name, ignoreCase = true) }

        /** [address] as a file of the book, seen from [from]. */
        internal fun resolve(from: String, address: String): String {
            val plain = address.substringBefore('#').substringBefore('?')
            val named = runCatching { URLDecoder.decode(plain.replace("+", "%2B"), Charsets.UTF_8) }.getOrDefault(plain)
            val steps = ArrayDeque((if (named.startsWith("/")) "" else from.substringBeforeLast('/', "")).split('/').filter(String::isNotEmpty))
            named.split('/').forEach { step -> when (step) { "", "." -> Unit; ".." -> steps.removeLastOrNull(); else -> steps += step } }
            return steps.joinToString("/")
        }

        fun open(file: File): EpubBook {
            val zip = ZipFile(file)
            try {
                fun page(name: String): Document? = entry(zip, name)?.let { one -> zip.getInputStream(one).use { Jsoup.parse(it, null, "", Parser.xmlParser()) } }
                // Names can carry another prefix than usual.
                fun Document.all(name: String) = getAllElements().filter { it.tagName().substringAfter(':').equals(name, ignoreCase = true) }
                val root = page("META-INF/container.xml")?.all("rootfile")?.firstOrNull()?.attr("full-path")?.ifEmpty { null } ?: throw IOException("Not an EPUB file")
                val about = page(root) ?: throw IOException("The book is not valid")
                class Item(val file: String, val type: String, val properties: List<String>)
                val items = about.all("item").associate { it.attr("id") to Item(resolve(root, it.attr("href")), it.attr("media-type"), it.attr("properties").split(' ')) }
                val files = about.all("itemref").mapNotNull { items[it.attr("idref")]?.file }.distinct()
                if (files.isEmpty()) throw IOException("The book is empty")
                val title = about.all("title").firstOrNull()?.text()?.ifBlank { null } ?: file.nameWithoutExtension
                val unique = about.all("package").firstOrNull()?.attr("unique-identifier")
                val identifier = about.all("identifier").let { all -> all.find { it.id() == unique } ?: all.firstOrNull() }?.text()?.ifBlank { null } ?: title
                val nav = items.values.find { "nav" in it.properties }?.file
                val ncx = (items[about.all("spine").firstOrNull()?.attr("toc")] ?: items.values.find { it.type == "application/x-dtbncx+xml" })?.file
                fun entry(name: String, from: String, address: String, depth: Int) =
                    Entry(name.trim(), resolve(from, address), address.substringAfter('#', "").ifEmpty { null }, depth).takeIf { it.name.isNotEmpty() && it.file in files }
                val entries = nav?.let { from ->
                    page(from)?.let { it.all("nav").find { one -> "toc" in one.attr("epub:type") } ?: it.all("nav").firstOrNull() }?.getElementsByTag("a")
                        ?.mapNotNull { link -> entry(link.text(), from, link.attr("href"), link.parents().count { it.normalName() == "ol" } - 1) }
                }?.ifEmpty { null } ?: ncx?.let { from ->
                    page(from)?.all("navPoint")?.mapNotNull { point ->
                        val to = point.children().find { it.tagName().substringAfter(':').equals("content", true) }?.attr("src") ?: return@mapNotNull null
                        entry(point.children().find { it.tagName().substringAfter(':').equals("navLabel", true) }?.text().orEmpty(), from, to, point.parents().count { it.tagName().substringAfter(':').equals("navPoint", true) })
                    }
                }?.ifEmpty { null } ?: files.mapIndexed { at, one -> Entry("Section ${at + 1}", one, null) }
                val cover = items.values.find { "cover-image" in it.properties } ?: about.all("meta").find { it.attr("name") == "cover" }?.let { items[it.attr("content")] }
                return EpubBook(zip, title, about.all("creator").map { it.text() }.filter(String::isNotBlank), identifier, files, entries, cover?.file)
            } catch (e: Throwable) {
                zip.close()
                throw e
            }
        }
    }
}
