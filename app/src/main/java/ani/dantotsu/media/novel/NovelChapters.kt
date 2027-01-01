package ani.dantotsu.media.novel

import ani.dantotsu.parsers.NovelParser
import ani.dantotsu.parsers.ShowResponse

/** What the source has under [show]: its chapters, or the files of whole volumes. */
suspend fun NovelParser.chaptersOf(show: ShowResponse): List<ShowResponse> =
    loadBook(show.link, show.extra).links.mapIndexed { index, file ->
        ShowResponse(
            name = file.headers["X-Chapter-Name"] ?: "Chapter ${index + 1}",
            link = file.url,
            coverUrl = show.coverUrl,
            extra = mutableMapOf<String, String>().apply {
                file.headers["X-Release-Time"]?.let { put("releaseTime", it) }
                file.headers["X-Chapter-Number"]?.let { put("chapterNumber", it) }
                put("sourceName", name)
            },
        )
    }
