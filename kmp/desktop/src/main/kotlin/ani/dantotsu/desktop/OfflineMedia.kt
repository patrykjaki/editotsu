package ani.dantotsu.desktop

import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.desktop.player.Watching
import ani.dantotsu.desktop.reader.isPicture
import ani.dantotsu.download.video.findBestVideoForDownload
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.Media
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.EpisodeStreams
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.fetchPage
import ani.dantotsu.media.novel.*
import ani.dantotsu.media.novel.novelreader.NovelPlace
import ani.dantotsu.parsers.*
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private val SourceChoice.credit get() = listOfNotNull(sources.getOrNull(source), languages.getOrNull(language)).joinToString(" • ")

/** Reconstructs a transfer from a persisted [QueueRecipe] after an app restart. */
internal fun transferForRecipe(recipe: QueueRecipe): Transfer = when (recipe) {
    is QueueRecipe.DirectMedia -> { folder, progress ->
        saveMedia(folder.resolve("0"), FileUrl(recipe.video.url, recipe.video.headers), progress, ogg = recipe.ogg)
        saveExternalTracks(folder, recipe.subtitles, recipe.audio, progress)
        1
    }
    is QueueRecipe.MangaChapter -> { folder, progress ->
        saveMangaFromRecipe(recipe, folder, progress)
    }
    is QueueRecipe.NovelChapter -> { folder, progress ->
        saveNovelFromRecipe(recipe, folder, progress)
    }
}

internal fun Downloads.manga(list: ChapterList, chapter: MangaChapter) {
    val from = list.now.from
    val sourceName = from.sources.getOrNull(from.source).orEmpty()
    val info = CopyInfo(
        Medium.Manga, list.media.id, list.media.userPreferredName,
        listOfNotNull(from.credit, chapter.scanlator).joinToString(" • "),
        chapter.number, chapter.displayName(), chapter.count.toDouble(), list.media.isAdult,
    )
    val recipe = if (sourceName.isNotBlank()) QueueRecipe.MangaChapter(
        sourceName = sourceName,
        langIndex = from.language,
        chapterLink = chapter.link,
        chapterUrl = chapter.sChapter.url,
        chapterName = chapter.sChapter.name,
        scanlator = chapter.scanlator,
    ) else null
    val transfer: Transfer = { folder, progress ->
        fun checkSource() = check(list.titles.from.credit == from.credit)
        checkSource()
        val copy = chapter.copy()
        check(list.titles.loadPages(copy))
        val pages = copy.images()
        pages.forEachIndexed { index, image ->
            currentCoroutineContext().ensureActive()
            checkSource()
            progress("Page ${index + 1} of ${pages.size}", index.toFloat() / pages.size)
            val data = checkNotNull(list.titles.loadPage(image) { it.takeIf(::isPicture) })
            checkSource()
            folder.resolve("$index").writeBytes(data)
        }
        pages.size
    }
    if (recipe != null) enqueue(info, DownloadArt(list.media), recipe, transfer)
    else enqueue(info, DownloadArt(list.media), transfer)
}

private suspend fun saveMangaFromRecipe(recipe: QueueRecipe.MangaChapter, folder: File, progress: Progress): Int {
    if (Extensions.manga.value.isEmpty()) withTimeoutOrNull(15_000) { Extensions.manga.first { it.isNotEmpty() } }
    val index = MangaSources.names.indexOfFirst { it == recipe.sourceName }
    check(index >= 0) { "Manga source ${recipe.sourceName} not available" }
    val parser = MangaSources[index]
    (parser as? DynamicMangaParser)?.sourceLanguage = recipe.langIndex
    val sChapter = SChapter.create().apply {
        url = recipe.chapterUrl
        name = recipe.chapterName
        scanlator = recipe.scanlator
    }
    val pages = parser.loadImages(recipe.chapterLink, sChapter)
    require(pages.isNotEmpty())
    val httpSource = (parser as? DynamicMangaParser)?.let { it.extension.sources.getOrNull(it.sourceLanguage) as? HttpSource }
    pages.forEachIndexed { i, image ->
        currentCoroutineContext().ensureActive()
        progress("Page ${i + 1} of ${pages.size}", i.toFloat() / pages.size)
        val data = loadMangaPage(image, httpSource)
        folder.resolve("$i").writeBytes(checkNotNull(data?.takeIf(::isPicture)))
    }
    return pages.size
}

private suspend fun loadMangaPage(image: MangaImage, source: HttpSource?): ByteArray? {
    val link = image.url
    if (link.url.isEmpty()) return null
    val page = image.page
    if (page != null && source != null) return fetchPage(page, source) { it }
    val request = Request.Builder().url(link.url).apply { link.headers.forEach { (k, v) -> addHeader(k, v) } }.build()
    return runCatching { Injekt.get<NetworkHelper>().client.newCall(request).awaitSuccess().use { it.body.bytes() } }.getOrNull()
}

internal fun Downloads.novel(list: NovelList, chapter: ShowResponse) {
    val index = list.title.order.indexOf(chapter)
    if (index < 0 || list.title.from.credit != list.now.from.credit) return snackString("Choose the chapter again.")
    val book = OnlineNovel(list.title)
    val info = CopyInfo(Medium.Novel, list.media.id, book.name, list.now.from.credit, book.place(index).first, chapter.name, index.toDouble(), list.media.isAdult)
    val sourceName = list.now.from.sources.getOrNull(list.now.from.source).orEmpty()
    val transfer: Transfer = { folder, progress ->
        saveNovel(folder, book.html(index), progress) { book.picture(index, it) }
    }
    if (sourceName.isNotBlank()) enqueue(info, DownloadArt(list.media), QueueRecipe.NovelChapter(sourceName, chapter.link), transfer)
    else enqueue(info, DownloadArt(list.media), transfer)
}

private suspend fun saveNovelFromRecipe(recipe: QueueRecipe.NovelChapter, folder: File, progress: Progress): Int {
    if (Extensions.novels.value.isEmpty()) withTimeoutOrNull(15_000) { Extensions.novels.first { it.isNotEmpty() } }
    val index = NovelSources.names.indexOfFirst { it == recipe.sourceName }
    check(index >= 0) { "Novel source ${recipe.sourceName} not available" }
    val parser = NovelSources[index] as? LnReaderNovelParser ?: error("Novel source unavailable")
    val html = parser.chapterHtml(recipe.chapterLink) ?: error("No text")
    return saveNovel(folder, html, progress) { address ->
        if (address.startsWith("data:")) return@saveNovel runCatching { Base64.getMimeDecoder().decode(address.substringAfter("base64,")) }.getOrNull()
        val full = parser.resolveUrl(address).takeIf { it.startsWith("http") } ?: return@saveNovel null
        Injekt.get<NetworkHelper>().client.newCall(GET(full)).awaitSuccess().use { it.body.bytes() }
    }
}

internal suspend fun saveNovel(folder: File, html: String, progress: Progress, picture: suspend (String) -> ByteArray?): Int {
    val parts = BookText.of(html).parts
    require(parts.isNotEmpty())
    folder.resolve("0").writeText(html)
    val pictures = parts.filterIsInstance<BookPart.Picture>().map { it.address }.distinct()
    pictures.forEachIndexed { index, address ->
        currentCoroutineContext().ensureActive()
        progress("Illustration ${index + 1} of ${pictures.size}", index.toFloat() / pictures.size)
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

private fun Video.isDirectDownloadable(): Boolean =
    drm == null && format == VideoType.CONTAINER && (file.url.startsWith("http://") || file.url.startsWith("https://"))

private fun collectExternalTracks(
    extractor: VideoExtractor,
    video: Video,
    addedSubtitlePath: String? = null,
    addedSubtitleLang: String? = null,
): Pair<List<SubSpec>, List<AudioSpec>> {
    val subs = mutableListOf<SubSpec>()
    fun headers(url: String): Map<String, String> {
        val origin = java.net.URI(video.file.url)
        val track = runCatching { java.net.URI(url) }.getOrNull() ?: return emptyMap()
        return if (origin.scheme == track.scheme && origin.rawAuthority == track.rawAuthority) video.file.headers.toMap()
        else emptyMap()
    }
    val seenSubs = hashSetOf<String>()
    for (sub in extractor.subtitles) {
        val url = sub.file.url.trim()
        if (url.startsWith("http") && seenSubs.add(url)) {
            val headers = headers(url) + sub.file.headers
            subs += SubSpec(sub.language, LinkSpec(url, headers), sub.type)
        }
    }
    if (!addedSubtitlePath.isNullOrBlank() && seenSubs.add(addedSubtitlePath) && File(addedSubtitlePath).isFile) {
        val type = SubtitleType.fromUrl(addedSubtitlePath).takeIf { it != SubtitleType.UNKNOWN } ?: SubtitleType.SRT
        subs += SubSpec(addedSubtitleLang.orEmpty().ifBlank { "External" }, LinkSpec(addedSubtitlePath), type)
    }
    val audios = mutableListOf<AudioSpec>()
    val seenAudios = hashSetOf<String>()
    for (track in extractor.audioTracks) {
        val url = track.url.trim()
        if (url.startsWith("http") && seenAudios.add(url)) {
            audios += AudioSpec(track.lang, LinkSpec(url, headers(url)))
        }
    }
    return subs to audios
}

internal fun Downloads.video(watching: Watching) {
    val stream = watching.downloadableStream ?: return snackString("Choose a direct video file to download.")
    val video = stream.video
    if (!video.isDirectDownloadable()) return snackString("Only direct video files can be downloaded.")
    val media = watching.media
    val info = CopyInfo(
        Medium.Anime, media.id, media.userPreferredName, watching.source, watching.key,
        text(R.string.episode_n, watching.episode?.number ?: watching.key), watching.key.toDoubleOrNull() ?: Double.MAX_VALUE, media.isAdult,
    )
    val headers = video.file.headers.toMap()
    val (subs, audios) = collectExternalTracks(stream.extractor, video, watching.added?.path, watching.added?.language)
    val recipe = QueueRecipe.DirectMedia(LinkSpec(video.file.url, headers), ogg = false, subtitles = subs, audio = audios)
    enqueue(info, DownloadArt(media), recipe)
}

/** Downloads an episode directly from the episode list using preferred download resolutions. */
internal fun Downloads.episode(list: EpisodeList, episode: WatchTitle.Shown, scope: CoroutineScope) {
    if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return snackString("Turn off offline mode to download.")
    val sourceName = list.now.from.sources.getOrNull(list.now.from.source).orEmpty()
    val ep = list.titles.episode(episode.key) ?: return snackString("Episode not loaded yet.")
    if (hasSaved(Medium.Anime, list.media.id, sourceName, episode.key) || hasQueued(Medium.Anime, list.media.id, sourceName, episode.key)) {
        return snackString("Already in Downloads")
    }
    snackString(text(R.string.please_wait))
    scope.launch(Dispatchers.IO) {
        val chosen = pickEpisodeVideoForDownload(list.titles, ep, sourceName)
        if (chosen == null) {
            snackString("Only direct video files can be downloaded.")
            return@launch
        }
        val (extractor, video) = chosen
        val headers = video.file.headers.toMap()
        val (subs, audios) = collectExternalTracks(extractor, video)
        val info = CopyInfo(
            Medium.Anime, list.media.id, list.media.userPreferredName, sourceName, episode.key,
            text(R.string.episode_n, episode.number), episode.key.toDoubleOrNull() ?: episode.count.toDouble(), list.media.isAdult,
        )
        enqueue(info, DownloadArt(list.media), QueueRecipe.DirectMedia(LinkSpec(video.file.url, headers), ogg = false, subtitles = subs, audio = audios))
    }
}

internal suspend fun pickEpisodeVideoForDownload(
    titles: WatchTitle,
    episode: Episode,
    sourceName: String?,
): Pair<VideoExtractor, Video>? {
    val streams = EpisodeStreams(titles)
    val selectedServer = titles.selectedServer
    if (episode.extractors.isNullOrEmpty()) streams.load(episode)
    val extractors = episode.extractors.orEmpty()
    if (extractors.isEmpty()) return null
    val ordered = buildList {
        if (!selectedServer.isNullOrBlank()) extractors.find { it.server.name == selectedServer }?.let(::add)
        preferredPlayableFallback(extractors)?.let { if (it !in this) add(it) }
        extractors.forEach { if (it !in this) add(it) }
    }
    val preferred = if (PrefManager.getVal<Boolean>(PrefName.AutoSelectResolutionPriority)) {
        PrefManager.getPreferredDownloadResolutions(sourceName)
    } else emptyList()
    for (extractor in ordered) {
        val direct = extractor.videos.filter(Video::isDirectDownloadable)
        if (direct.isEmpty()) continue
        val picked = findBestVideoForDownload(direct, preferred) ?: continue
        return extractor to picked
    }
    return null
}

internal suspend fun saveExternalTracks(
    folder: File,
    subtitles: List<SubSpec>,
    audio: List<AudioSpec>,
    progress: Progress = { _, _ -> },
): SavedTracks {
    val savedSubs = mutableListOf<SavedSubtitle>()
    subtitles.forEachIndexed { index, sub ->
        currentCoroutineContext().ensureActive()
        val ext = subtitleExtension(sub.type, sub.link.url)
        val fileName = "sub-$index.$ext"
        val dest = folder.resolve(fileName)
        val ok = runCatching {
            saveTrackBytes(dest, sub.link)
        }.onFailure {
            if (it is CancellationException) throw it
            Logger.log("Couldn't save external subtitle")
            dest.delete()
        }.getOrDefault(false)
        if (ok) savedSubs += SavedSubtitle(fileName, sub.language, sub.type)
    }

    val savedAudio = mutableListOf<SavedAudio>()
    audio.forEachIndexed { index, track ->
        currentCoroutineContext().ensureActive()
        // The video itself is there already.
        progress("Audio ${index + 1} of ${audio.size}", 1f)
        val ext = audioExtension(track.link.url)
        val fileName = "audio-$index.$ext"
        val dest = folder.resolve(fileName)
        val ok = runCatching {
            saveTrackBytes(dest, track.link)
        }.onFailure {
            if (it is CancellationException) throw it
            Logger.log("Couldn't save external audio")
            dest.delete()
        }.getOrDefault(false)
        if (ok) savedAudio += SavedAudio(fileName, track.language)
    }

    return SavedTracks(savedSubs, savedAudio).also { it.write(folder) }
}

private suspend fun saveTrackBytes(dest: File, link: LinkSpec): Boolean {
    val url = link.url.trim()
    if (url.isEmpty()) return false
    if (!url.startsWith("http://") && !url.startsWith("https://")) {
        val local = File(url.removePrefix("file://"))
        if (!local.isFile || local.length() <= 0L) return false
        local.copyTo(dest, overwrite = true)
        return dest.length() > 0L
    }
    val request = Request.Builder().url(url).apply { link.headers.forEach { (k, v) -> header(k, v) } }.build()
    Injekt.get<NetworkHelper>().client.newCall(request).awaitSuccess().use { response ->
        if (response.code != 200) return false
        val body = response.body
        val length = body.contentLength()
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        dest.outputStream().use { out ->
            val input = body.byteStream()
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
        }
        return total > 0L && (length < 0L || total == length)
    }
}

private fun subtitleExtension(type: SubtitleType, url: String): String = when (type) {
    SubtitleType.VTT -> "vtt"
    SubtitleType.ASS -> "ass"
    SubtitleType.SRT -> "srt"
    SubtitleType.UNKNOWN -> {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        when {
            clean.endsWith(".ass") -> "ass"
            clean.endsWith(".ssa") -> "ssa"
            clean.endsWith(".srt") -> "srt"
            else -> "vtt"
        }
    }
}

private fun audioExtension(url: String): String {
    val clean = url.substringBefore('?').substringBefore('#').lowercase()
    return listOf("m4a", "aac", "ogg", "opus", "mp3", "mka", "webm", "flac", "mp4").firstOrNull { clean.endsWith(".$it") } ?: "mka"
}

internal suspend fun saveMedia(file: File, link: FileUrl, progress: Progress, ogg: Boolean = false) {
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
                if (total % 1048576 < count) {
                    if (length > 0) progress("${100 * total / length}%", total.toFloat() / length) else progress("${total / 1048576} MB", null)
                }
            }
        }
        require(total > 12 && (length < 0 || total == length))
    }
}

private class SavedVideo(folder: File, file: File, tracks: SavedTracks) : VideoExtractor() {
    override val server = VideoServer("Downloads", FileUrl(""), offline = true)
    init {
        videos = listOf(Video(null, VideoType.CONTAINER, FileUrl(file.absolutePath)))
        subtitles = tracks.subtitles.mapNotNull { sub ->
            folder.resolve(sub.file).takeIf { it.isFile && it.length() > 0 }?.let { Subtitle(sub.language, FileUrl(it.absolutePath), sub.type) }
        }
        audioTracks = tracks.audio.mapNotNull { track ->
            folder.resolve(track.file).takeIf { it.isFile && it.length() > 0 }?.let { Track(it.absolutePath, track.language) }
        }
    }
    override suspend fun extract() = VideoContainer(videos, subtitles, audioTracks)
}

internal fun Saved.episode() = Episode(info.key, link = part(0).absolutePath, extractors = mutableListOf(SavedVideo(folder, part(0), tracks)))

internal fun Saved.chapter() = MangaChapter(info.key, folder.absolutePath, sChapter = SChapter.create()).also { chapter ->
    chapter.addImages(List(count) { MangaImage(FileUrl(part(it).absolutePath)) })
}

/** Pure planner for smart downloads so eligibility and duplicate guards are unit-checkable. */
internal object SmartDownloadPlanner {
    fun nextKey(
        orderedKeys: List<String>,
        currentKey: String,
        downloadedKeys: Set<String>,
        queuedKeys: Set<String>,
        enabled: Boolean,
        offlineMode: Boolean,
        currentIsDownloaded: Boolean,
    ): String? {
        if (!enabled || offlineMode || !currentIsDownloaded) return null
        val at = orderedKeys.indexOf(currentKey)
        if (at < 0 || at + 1 >= orderedKeys.size) return null
        val next = orderedKeys[at + 1]
        if (next in downloadedKeys || next in queuedKeys) return null
        return next
    }
}

/** Triggers smart-download of the next anime episode while watching a downloaded copy. */
internal fun AppState.smartDownloadNextAnime(
    mediaId: Int,
    title: String,
    sourceName: String,
    currentKey: String,
    adult: Boolean,
    scope: CoroutineScope,
) {
    if (!PrefManager.getVal<Boolean>(PrefName.SmartDownloadAnime) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return
    if (sourceName.isBlank()) return
    scope.launch(Dispatchers.IO) {
        try {
            val sourceIndex = AnimeSources.names.indexOfFirst { it == sourceName }
            if (sourceIndex < 0) return@launch
            val media = (details[mediaId] as? Load.Done)?.value ?: Media(
                anime = Anime(), id = mediaId, name = title, nameRomaji = title, userPreferredName = title, isAdult = adult,
            )
            val watchTitle = episodesOf(media)
            if (watchTitle.from.sources.isEmpty()) watchTitle.load()
            if (watchTitle.from.source != sourceIndex) return@launch
            val stateNow = withTimeoutOrNull(15_000) {
                watchTitle.state.first { it.episodes.any(WatchTitle.Shown::playable) }
            } ?: return@launch
            val ordered = stateNow.episodes.let { if (stateNow.from.newestFirst) it.reversed() else it }
            val savedKeys = downloads.library.value.saved.filter { it.info.kind == Medium.Anime && it.info.mediaId == mediaId && it.info.source == sourceName }.mapTo(HashSet()) { it.info.key }
            val queuedKeys = downloads.library.value.queue.filter { it.info.kind == Medium.Anime && it.info.mediaId == mediaId && it.info.source == sourceName }.mapTo(HashSet()) { it.info.key }
            val nextKey = SmartDownloadPlanner.nextKey(
                orderedKeys = ordered.map { it.key },
                currentKey = currentKey,
                downloadedKeys = savedKeys,
                queuedKeys = queuedKeys,
                enabled = PrefManager.getVal(PrefName.SmartDownloadAnime),
                offlineMode = PrefManager.getVal(PrefName.OfflineMode),
                currentIsDownloaded = currentKey in savedKeys,
            ) ?: return@launch
            val nextShown = ordered.find { it.key == nextKey } ?: return@launch
            val nextEpisode = watchTitle.episode(nextKey) ?: return@launch
            val chosen = pickEpisodeVideoForDownload(watchTitle, nextEpisode, sourceName) ?: return@launch
            val (extractor, video) = chosen
            val headers = video.file.headers.toMap()
            val (subs, audios) = collectExternalTracks(extractor, video)
            val info = CopyInfo(
                Medium.Anime, mediaId, media.userPreferredName, sourceName, nextKey,
                text(R.string.episode_n, nextShown.number), nextKey.toDoubleOrNull() ?: nextShown.count.toDouble(), adult,
            )
            downloads.enqueue(info, DownloadArt(media), QueueRecipe.DirectMedia(LinkSpec(video.file.url, headers), ogg = false, subtitles = subs, audio = audios))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("SmartDownloadAnime error")
        }
    }
}

/** Triggers smart-download of the next manga chapter while reading a downloaded copy. */
internal fun AppState.smartDownloadNextManga(
    mediaId: Int,
    title: String,
    fullSourceCredit: String,
    currentKey: String,
    adult: Boolean,
    scope: CoroutineScope,
) {
    if (!PrefManager.getVal<Boolean>(PrefName.SmartDownloadManga) || PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return
    val baseSource = fullSourceCredit.substringBefore(" • ").trim()
    if (baseSource.isBlank()) return
    scope.launch(Dispatchers.IO) {
        try {
            val sourceIndex = MangaSources.names.indexOfFirst { it == baseSource }
            if (sourceIndex < 0) return@launch
            val media = (details[mediaId] as? Load.Done)?.value ?: Media(
                manga = Manga(), id = mediaId, name = title, nameRomaji = title, userPreferredName = title, isAdult = adult,
            )
            val readTitle = chaptersOf(media)
            if (readTitle.from.sources.isEmpty()) readTitle.load()
            if (readTitle.from.source != sourceIndex) return@launch
            val stateNow = withTimeoutOrNull(15_000) {
                readTitle.state.first { it.chapters.isNotEmpty() }
            } ?: return@launch
            val ordered = stateNow.chapters.let { if (stateNow.from.newestFirst) it.reversed() else it }
            val savedKeys = downloads.library.value.saved.filter { it.info.kind == Medium.Manga && it.info.mediaId == mediaId }.mapTo(HashSet()) { it.info.key }
            val queuedKeys = downloads.library.value.queue.filter { it.info.kind == Medium.Manga && it.info.mediaId == mediaId }.mapTo(HashSet()) { it.info.key }
            val nextKey = SmartDownloadPlanner.nextKey(
                orderedKeys = ordered.map { it.number },
                currentKey = currentKey,
                downloadedKeys = savedKeys,
                queuedKeys = queuedKeys,
                enabled = PrefManager.getVal(PrefName.SmartDownloadManga),
                offlineMode = PrefManager.getVal(PrefName.OfflineMode),
                currentIsDownloaded = currentKey in savedKeys,
            ) ?: return@launch
            val nextChapter = ordered.find { it.number == nextKey } ?: return@launch
            val credit = listOfNotNull(stateNow.from.credit, nextChapter.scanlator).joinToString(" • ")
            val info = CopyInfo(
                Medium.Manga, mediaId, media.userPreferredName, credit,
                nextChapter.number, nextChapter.displayName(), nextChapter.count.toDouble(), adult,
            )
            val recipe = QueueRecipe.MangaChapter(
                sourceName = baseSource,
                langIndex = stateNow.from.language,
                chapterLink = nextChapter.link,
                chapterUrl = nextChapter.sChapter.url,
                chapterName = nextChapter.sChapter.name,
                scanlator = nextChapter.scanlator,
            )
            downloads.enqueue(info, DownloadArt(media), recipe)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("SmartDownloadManga error")
        }
    }
}

internal fun AppState.openCopy(copy: Saved, group: List<Saved>) {
    val info = copy.info
    val anime = info.kind == Medium.Anime
    val id = if (anime) WatchTitle.downloadId("downloads/${info.mediaId}/${info.source}") else info.mediaId
    val media = Media(
        id = id, name = info.title, nameRomaji = info.title, userPreferredName = info.title, isAdult = info.adult,
        anime = if (anime) Anime(episodes = group.associateTo(linkedMapOf()) { it.info.key to it.episode() }) else null,
        manga = if (anime) null else Manga(), format = if (info.kind == Medium.Novel) "NOVEL" else "LOCAL",
    )
    val index = group.indexOf(copy)
    smartNext(info)
    when (info.kind) {
        Medium.Anime -> watch(media, info.key)
        Medium.Song -> error("Use the song queue for local songs")
        Medium.Manga -> group.map { it.chapter() }.let { read(media, it[index], it) }
        Medium.Novel -> read(media, SavedNovel(group), index)
    }
}
