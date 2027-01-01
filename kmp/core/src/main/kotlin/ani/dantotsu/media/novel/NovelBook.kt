package ani.dantotsu.media.novel

import ani.dantotsu.media.novel.novelreader.NovelPlace
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import java.io.Closeable
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Something to read, in [files] that are read one after another. */
abstract class NovelBook : Closeable {
    /** A chapter begins in [file], at [place] when it isn't the beginning. [about] says when it came out. */
    data class Chapter(val name: String, val file: Int, val place: String? = null, val about: String? = null, val depth: Int = 0)

    abstract val name: String
    abstract val source: String?
    abstract val chapters: List<Chapter>
    abstract val files: Int
    abstract suspend fun text(file: Int): BookText
    abstract suspend fun picture(file: Int, address: String): ByteArray?

    /** Where a link of [file] leads in this book. */
    open fun target(file: Int, link: String): Pair<Int, String?>? = null

    /** Where a link leads on the web. */
    open fun web(link: String): String? = link.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    /** What the place in [file] is kept under, and what the file is called there. */
    abstract fun place(file: Int): Pair<String, String>

    /** [file] is being read: the title goes on from here. */
    open fun begun(file: Int) = Unit

    /** Whether [file] was already finished. */
    open fun read(file: Int): Boolean = false
    override fun close() = Unit
}

/** The chapters that a source has. */
class OnlineNovel(private val title: NovelTitle) : NovelBook() {
    private val all: List<ShowResponse> = title.order
    private val parser = NovelSources[title.from.source]
    override val name: String = title.media.userPreferredName
    override val source = title.from.sources.getOrNull(title.from.source)
    override val chapters = all.mapIndexed { index, one -> Chapter(one.name, index, about = one.releaseTime) }
    override val files = all.size

    suspend fun html(file: Int) = (parser as? LnReaderNovelParser)?.chapterHtml(all[file].link) ?: error("No text")

    override suspend fun text(file: Int): BookText {
        val html = html(file)
        return withContext(Dispatchers.Default) { BookText.titled(all[file].name, BookText.of(html)) }
    }

    override suspend fun picture(file: Int, address: String): ByteArray? = withContext(Dispatchers.IO) {
        if (address.startsWith("data:")) return@withContext runCatching { Base64.getMimeDecoder().decode(address.substringAfter("base64,")) }.getOrNull()
        val whole = (parser as? LnReaderNovelParser)?.resolveUrl(address)?.takeIf { it.startsWith("http") } ?: return@withContext null
        Injekt.get<NetworkHelper>().client.newCall(GET(whole)).awaitSuccess().use { it.body.bytes() }
    }

    override fun web(link: String) = super.web((parser as? LnReaderNovelParser)?.resolveUrl(link) ?: link)
    override fun place(file: Int) = NovelPlace.key(NovelPlace.identifier(all[file].link)) to NovelPlace.CHAPTER_FILE
    override fun begun(file: Int) = title.remember(all[file])
    override fun read(file: Int): Boolean = all.getOrNull(file)?.let { title.part(it) >= NovelRecord.READ } == true
}

/** A file of one's own. */
class OwnNovel(private val book: EpubBook) : NovelBook() {
    override val name = book.title
    override val source = book.authors.joinToString().ifEmpty { null }
    override val chapters = book.entries.map { Chapter(it.name, book.files.indexOf(it.file), it.place, depth = it.depth) }
    override val files = book.files.size
    override suspend fun text(file: Int) = withContext(Dispatchers.IO) { book.text(book.files[file]) }
    override suspend fun picture(file: Int, address: String) = withContext(Dispatchers.IO) { book.picture(book.files[file], address) }
    override fun target(file: Int, link: String) = book.target(book.files[file], link)?.let { (to, place) -> book.files.indexOf(to) to place }
    override fun place(file: Int) = NovelPlace.key(book.identifier) to book.files[file]
    override fun close() = book.close()

    /** The file one was in. */
    fun lastFile(): Int = NovelRecord.place(NovelPlace.key(book.identifier))?.let { book.files.indexOf(it.file) }?.coerceAtLeast(0) ?: 0
}

/** When a chapter came out, as its source says it. */
val ShowResponse.releaseTime: String? get() = extra?.get("releaseTime")?.ifBlank { null }
