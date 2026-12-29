package ani.dantotsu.media.novel

import ani.dantotsu.FileUrl
import ani.dantotsu.parsers.novel.LnReaderNovelParser
import ani.dantotsu.settings.saving.PrefManager

object NovelReaderSession {
    var chapters: List<FileUrl> = emptyList()
    var currentIndex: Int = 0
    var parser: LnReaderNovelParser? = null
    var mediaId: Int? = null

    fun isActive(): Boolean = chapters.isNotEmpty() && parser != null

    fun clear() {
        chapters = emptyList()
        currentIndex = 0
        parser = null
        mediaId = null
    }

    fun nameOf(index: Int): String =
        chapters.getOrNull(index)?.headers?.get("X-Chapter-Name") ?: "Chapter ${index + 1}"

    /** "Continue" on the title page offers this chapter. */
    fun rememberRead(index: Int) {
        PrefManager.setCustomVal("${mediaId ?: return}_last_read_volume", nameOf(index))
    }

    fun hasNext(): Boolean = currentIndex < chapters.size - 1
    fun hasPrev(): Boolean = currentIndex > 0

    fun currentChapter(): FileUrl? = chapters.getOrNull(currentIndex)
    fun nextChapter(): FileUrl? = if (hasNext()) chapters.getOrNull(++currentIndex) else null
    fun prevChapter(): FileUrl? = if (hasPrev()) chapters.getOrNull(--currentIndex) else null
}
