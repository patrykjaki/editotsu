package ani.dantotsu.download

import android.app.Application
import androidx.documentfile.provider.DocumentFile
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.parsers.OfflineAnimeParser
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.parsers.VideoExtractor
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** An episode or chapter on the device opens from its file, whatever source the title is on. */
object SavedCopy {
    private val downloads get() = Injekt.get<DownloadsManager>()

    /** Known as downloaded; its file is only looked up by [extractor]. */
    fun of(media: Media, episode: Episode): DownloadedType? =
        if (media.format == "LOCAL") null
        else downloads.animeDownloadedTypes.savedEpisode(episode.number) { media.compareName(it) }

    /** The saved episode as something the player starts, or null when its file is gone. */
    suspend fun extractor(media: Media, episode: Episode): VideoExtractor? {
        val saved = of(media, episode) ?: return null
        val folder = getSubDirectory(
            Injekt.get<Application>(), MediaType.ANIME, false, saved.titleName, saved.chapterName,
        )
        if (folder?.playableVideo() == null) return null
        val parser = OfflineAnimeParser()
        return parser.getVideoExtractor(parser.serverOf(saved.titleName, saved.chapterName)).load()
            .takeIf { it.videos.isNotEmpty() }
    }

    /** The saved pages of [chapter], or null when there are none. */
    suspend fun pages(media: Media, chapter: MangaChapter): List<MangaImage>? {
        if (media.format == "LOCAL") return null
        val saved = downloads.mangaDownloadedTypes
            .savedChapter(chapter.uniqueNumber()) { media.compareName(it) } ?: return null
        return OfflineMangaParser().loadImages("${saved.titleName}/${saved.chapterName}", chapter.sChapter)
            .takeIf { it.isNotEmpty() }
    }
}

/** The saved copy found for this episode, see [setSavedCopy]. */
val Episode.savedCopy: VideoExtractor? get() = extractors?.firstOrNull { it.server.offline }

/** Puts [copy] beside the loaded servers, or takes a deleted one away. */
fun Episode.setSavedCopy(copy: VideoExtractor?) {
    val streams = extractors.orEmpty().filterNot { it.server.offline }
    if (copy == null && streams.size == extractors.orEmpty().size) return
    extractors = (streams + listOfNotNull(copy)).toMutableList()
    if (streams.isEmpty()) allStreams = false
}

internal fun Collection<DownloadedType>.savedEpisode(number: String, isTitle: (String) -> Boolean): DownloadedType? =
    number.findValidName().let { name -> firstOrNull { it.chapterName == name && isTitle(it.titleName) } }

/** Two versions of a chapter share its number, so the version has to match too. */
internal fun Collection<DownloadedType>.savedChapter(uniqueNumber: String, isTitle: (String) -> Boolean): DownloadedType? =
    firstOrNull { it.uniqueName == uniqueNumber && isTitle(it.titleName) }

private val VIDEO_ENDINGS = listOf(".mp4", ".mkv", ".webm", ".ts")

/** The video in an episode's folder: a known ending first, else any file that isn't a subtitle. */
fun DocumentFile.playableVideo(): DocumentFile? {
    val files = listFiles().filter {
        val name = it.name.orEmpty()
        it.isFile && !name.contains("subtitle", ignoreCase = true) && !name.startsWith(".")
    }
    return files.firstOrNull { file ->
        VIDEO_ENDINGS.any { file.name.orEmpty().endsWith(it, ignoreCase = true) } || file.type?.startsWith("video/") == true
    } ?: files.firstOrNull()
}
