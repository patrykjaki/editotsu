package ani.dantotsu.desktop

import ani.dantotsu.R
import ani.dantotsu.FileUrl
import ani.dantotsu.desktop.player.Watching
import ani.dantotsu.desktop.reader.isPicture
import ani.dantotsu.media.Media
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.novel.*
import ani.dantotsu.media.novel.novelreader.NovelPlace
import ani.dantotsu.parsers.*
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.SChapter
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private val SourceChoice.credit get() = listOfNotNull(sources.getOrNull(source), languages.getOrNull(language)).joinToString(" • ")

internal fun Downloads.manga(list: ChapterList, chapter: MangaChapter) {
    val from = list.now.from
    val info = CopyInfo(Medium.Manga, list.media.id, list.media.userPreferredName,
        listOfNotNull(from.credit, chapter.scanlator).joinToString(" • "), chapter.number, chapter.displayName(), chapter.count.toDouble(), list.media.isAdult)
    enqueue(info, DownloadArt(list.media)) { folder, progress ->
        fun checkSource() = check(list.titles.from.credit == from.credit)
        checkSource()
        val copy = chapter.copy()
        check(list.titles.loadPages(copy))
        val pages = copy.images()
        pages.forEachIndexed { index, image ->
            currentCoroutineContext().ensureActive()
            checkSource()
            progress("Page ${index + 1} of ${pages.size}")
            val data = checkNotNull(list.titles.loadPage(image) { it.takeIf(::isPicture) })
            checkSource()
            folder.resolve("$index").writeBytes(data)
        }
        pages.size
    }
}

internal fun Downloads.novel(list: NovelList, chapter: ShowResponse) {
    val index = list.title.order.indexOf(chapter)
    if (index < 0 || list.title.from.credit != list.now.from.credit) return snackString("Choose the chapter again.")
    val book = OnlineNovel(list.title)
    val info = CopyInfo(Medium.Novel, list.media.id, book.name, list.now.from.credit, book.place(index).first, chapter.name, index.toDouble(), list.media.isAdult)
    enqueue(info, DownloadArt(list.media)) { folder, progress ->
        saveNovel(folder, book.html(index), progress) { book.picture(index, it) }
    }
}

internal suspend fun saveNovel(folder: File, html: String, progress: (String) -> Unit, picture: suspend (String) -> ByteArray?): Int {
    val parts = BookText.of(html).parts
    require(parts.isNotEmpty())
    folder.resolve("0").writeText(html)
    val pictures = parts.filterIsInstance<BookPart.Picture>().map { it.address }.distinct()
    pictures.forEachIndexed { index, address ->
        currentCoroutineContext().ensureActive()
        progress("Illustration ${index + 1} of ${pictures.size}")
        folder.resolve("${index + 1}").writeBytes(checkNotNull(picture(address)?.takeIf(::isPicture)))
    }
    return pictures.size + 1
}

internal class SavedNovel(private val copies: List<Saved>) : NovelBook() {
    override val name = copies.first().info.title
    override val source = copies.first().info.source
    override val files = copies.size
    override val chapters = copies.mapIndexed { i, copy -> Chapter(copy.info.label, i) }
    override fun place(file: Int) = copies[file].info.key to NovelPlace.CHAPTER_FILE
    override fun read(file: Int) = (NovelRecord.place(place(file).first)?.part ?: 0.0) >= NovelRecord.READ
    override suspend fun text(file: Int): BookText {
        val copy = copies[file]
        val text = BookText.of(copy.part(0).readText())
        val addresses = text.parts.filterIsInstance<BookPart.Picture>().map { it.address }.distinct()
        val parts = text.parts.map { if (it is BookPart.Picture) it.copy(address = (addresses.indexOf(it.address) + 1).toString()) else it }
        return BookText.titled(copy.info.label, BookText(parts, text.places))
    }
    override suspend fun picture(file: Int, address: String) = address.toIntOrNull()?.takeIf { it in 1 until copies[file].count }?.let { copies[file].part(it).readBytes() }
}

internal fun Downloads.video(watching: Watching) {
    val video = watching.downloadableVideo ?: return snackString("Choose a direct video file to download.")
    if (video.drm != null || video.format != VideoType.CONTAINER || !video.file.url.startsWith("http"))
        return snackString("Only direct video files can be downloaded.")
    val media = watching.media
    val info = CopyInfo(Medium.Anime, media.id, media.userPreferredName, watching.source, watching.key,
        text(R.string.episode_n, watching.episode?.number ?: watching.key), watching.key.toDoubleOrNull() ?: Double.MAX_VALUE, media.isAdult)
    val link = video.file.copy(headers = video.file.headers.toMap())
    enqueue(info, DownloadArt(media)) { folder, progress ->
        saveMedia(folder.resolve("0"), link, progress)
        1
    }
}

internal suspend fun saveMedia(file: File, link: FileUrl, progress: (String) -> Unit, ogg: Boolean = false) {
    val request = Request.Builder().url(link.url).apply { link.headers.forEach { (key, value) -> header(key, value) } }.build()
    Injekt.get<NetworkHelper>().client.newCall(request).awaitSuccess().use { response ->
        require(response.code == 200)
        val body = response.body
        val length = body.contentLength()
        // Accept ISO BMFF and Matroska/WebM. A successful response may instead be a playlist or an error page.
        val header = body.source().peek().readByteArray(12)
        if (ogg) require(String(header, 0, 4, Charsets.US_ASCII) == "OggS")
        else require(String(header, 4, 4, Charsets.US_ASCII) == "ftyp" || header.take(4) == listOf<Byte>(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()))
        var total = 0L
        val buffer = ByteArray(128 * 1024)
        file.outputStream().use { out ->
            val input = body.byteStream()
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
                total += count
                if (total % 1048576 < count) progress(if (length > 0) "${100 * total / length}%" else "${total / 1048576} MB")
            }
        }
        require(total > 12 && (length < 0 || total == length))
    }
}

private class SavedVideo(file: File) : VideoExtractor() {
    override val server = VideoServer("Downloads", FileUrl(""), offline = true)
    init { videos = listOf(Video(null, VideoType.CONTAINER, FileUrl(file.absolutePath))) }
    override suspend fun extract() = VideoContainer(videos, subtitles, audioTracks)
}

internal fun Saved.episode() = Episode(info.key, link = part(0).absolutePath, extractors = mutableListOf(SavedVideo(part(0))))

internal fun Saved.chapter() = MangaChapter(info.key, folder.absolutePath, sChapter = SChapter.create()).also { chapter ->
    chapter.addImages(List(count) { MangaImage(FileUrl(part(it).absolutePath)) })
}

internal fun AppState.openCopy(copy: Saved, group: List<Saved>) {
    val info = copy.info
    val anime = info.kind == Medium.Anime
    val id = if (anime) WatchTitle.downloadId("downloads/${info.mediaId}/${info.source}") else info.mediaId
    val media = Media(id = id, name = info.title, nameRomaji = info.title, userPreferredName = info.title, isAdult = info.adult,
        anime = if (anime) Anime(episodes = group.associateTo(linkedMapOf()) { it.info.key to it.episode() }) else null,
        manga = if (anime) null else Manga(), format = if (info.kind == Medium.Novel) "NOVEL" else "LOCAL")
    val index = group.indexOf(copy)
    when (info.kind) {
        Medium.Anime -> watch(media, info.key)
        Medium.Song -> error("Use the song queue for local songs")
        Medium.Manga -> group.map { it.chapter() }.let { read(media, it[index], it) }
        Medium.Novel -> read(media, SavedNovel(group), index)
    }
}
