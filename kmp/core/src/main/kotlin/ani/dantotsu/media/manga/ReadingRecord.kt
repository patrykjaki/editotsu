package ani.dantotsu.media.manga

import ani.dantotsu.R
import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.sendProgress
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.continueListWith
import ani.dantotsu.media.manga.mangareader.ChapterProgressSync
import ani.dantotsu.media.manga.mangareader.chapterProgressSync
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/** What is remembered about reading one manga. The Android app's reader keeps the same things under the same names. */
class ReadingRecord(private val media: Media) {
    /** "12" for "Chapter 12". */
    private fun plain(chapter: MangaChapter): String? = MediaNameAdapter.findChapterNumber(chapter.number)?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() }

    /** It is being read: the title goes on from here, and stands first under "Continue reading". */
    fun begin(chapter: MangaChapter) {
        PrefManager.setCustomVal("${media.id}_current_chp", chapter.number)
        plain(chapter)?.let { PrefManager.setCustomVal("${media.id}_current_chp_num", it) }
        val list = PrefManager.getNullableCustomVal("continueMangaList", listOf<Int>(), List::class.java)?.filterIsInstance<Int>().orEmpty()
        PrefManager.setCustomVal("continueMangaList", continueListWith(list, media.id))
    }

    /** The page one was on. A chapter that was read to its end starts over. */
    fun startAt(chapter: MangaChapter, pages: Int): Int {
        val saved = PrefManager.getCustomVal("${media.id}_${chapter.number}", 1L).toInt()
        return if (saved >= pages) 1 else saved.coerceAtLeast(1)
    }

    fun keep(chapter: MangaChapter, page: Int, pages: Int) {
        for (name in listOfNotNull(chapter.number, plain(chapter))) {
            PrefManager.setCustomVal("${media.id}_$name", page.toLong())
            PrefManager.setCustomVal("${media.id}_${name}_max", pages.toLong())
        }
    }

    /** What is to be done about the lists once a chapter was read. */
    fun sync(): ChapterProgressSync {
        val updateForAdult = PrefManager.getVal<Boolean>(PrefName.UpdateForHReader)
        val askIndividual = PrefManager.getVal<Boolean>(PrefName.AskIndividualReader)
        return chapterProgressSync(
            loggedIn = PendingProgressRules.tracksProgress(
                PrefManager.getVal(PrefName.RescueMode),
                MAL.token != null,
                Anilist.token != null || Anilist.userid != null,
            ),
            askIndividually = askIndividual && PrefManager.getCustomVal("${media.id}_progressDialog", true) && (!media.isAdult || updateForAdult),
            incognito = PrefManager.getVal(PrefName.Incognito),
            saveProgress = !askIndividual || PrefManager.getCustomVal("${media.id}_save_progress", true),
            isAdult = media.isAdult,
            updateForAdult = updateForAdult,
        )
    }

    fun answerTracking(yes: Boolean) {
        PrefManager.setCustomVal("${media.id}_progressDialog", false)
        PrefManager.setCustomVal("${media.id}_save_progress", yes)
        if (!yes) toast(R.string.reset_auto_update)
    }

    /** Whether the title goes on the list although its first chapter was only begun. */
    fun countsFromZero(chapter: MangaChapter): Boolean =
        MediaNameAdapter.findChapterNumber(chapter.number) == 1f &&
            !PrefManager.getVal<Boolean>(PrefName.AskIndividualReader) &&
            PrefManager.getVal<Boolean>(PrefName.ChapterZeroReader)

    /** Tells the lists that [chapter] was read, or [begun] only, or keeps it for later when they can't be reached. */
    suspend fun tell(chapter: MangaChapter, begun: Boolean = false, tell: (String) -> Unit) {
        tell(if (begun) 0 else MediaNameAdapter.findChapterNumber(chapter.number)?.toInt() ?: return, tell)
    }

    suspend fun tell(number: Int, tell: (String) -> Unit) =
        sendProgress(media, number, PrefManager.getVal(PrefName.RescueMode)) { _, words, progress -> tell(currContext()?.getString(words, progress).orEmpty()) }

    /** How this title is read: as it was set for it, else as the settings say. */
    fun settings(): CurrentReaderSettings = read("${media.id}_current_settings") ?: (read("reader_settings") ?: CurrentReaderSettings()).also {
        if (PrefManager.getVal(PrefName.AutoDetectWebtoon) && media.countryOfOrigin != "JP") CurrentReaderSettings.applyWebtoon(it)
    }

    fun keep(settings: CurrentReaderSettings) {
        val folder = currContext()?.filesDir ?: return
        runCatching { ObjectOutputStream(File(folder, "${media.id}_current_settings").outputStream()).use { it.writeObject(settings) } }.onFailure { Logger.log("reader settings: ${it::class.simpleName}") }
    }

    private fun read(name: String): CurrentReaderSettings? = currContext()?.filesDir?.let { File(it, name) }?.takeIf(File::exists)?.let { file ->
        runCatching { ObjectInputStream(file.inputStream()).use { it.readObject() as? CurrentReaderSettings } }.getOrNull()
    }
}
