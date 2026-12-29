package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import rx.Observable
import tachiyomi.core.util.lang.awaitSingle
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

interface CatalogueSource : Source {

    /**
     * An ISO 639-1 compliant language code (two letters in lower case).
     */
    override val lang: String

    /**
     * Whether the source has support for latest updates.
     */
    override val supportsLatest: Boolean

    @Suppress("DEPRECATION")
    override suspend fun getPopularManga(page: Int): MangasPage =
        older { fetchPopularManga(page) }

    @Suppress("DEPRECATION")
    override suspend fun getLatestUpdates(page: Int): MangasPage =
        older { fetchLatestUpdates(page) }

    @Suppress("DEPRECATION")
    override suspend fun getSearchManga(
        page: Int,
        query: String,
        filters: FilterList,
    ): MangasPage = older { fetchSearchManga(page, query, filters) }

    @Suppress("DEPRECATION")
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = coroutineScope {
        // The default getMangaDetails and getChapterList come back here. Only then are the oldest calls left.
        val asked = currentCoroutineContext()[Asked]
        val details = if (fetchDetails) async {
            runCatching {
                if (asked?.details == true) fetchMangaDetails(manga).awaitSingle()
                else withContext(Asked(details = true, chapters = asked?.chapters == true)) { getMangaDetails(manga) }
            }
        } else null
        val list = if (fetchChapters) async {
            runCatching {
                if (asked?.chapters == true) fetchChapterList(manga).awaitSingle()
                else withContext(Asked(details = asked?.details == true, chapters = true)) { getChapterList(manga) }
            }
        } else null
        val newManga = details?.await() ?: Result.success(manga)
        val newChapters = list?.await() ?: Result.success(chapters)
        // One that failed throws when it is read, so the other one is not lost.
        if (newManga.isSuccess && newChapters.isSuccess) SMangaUpdate(newManga.getOrThrow(), newChapters.getOrThrow())
        else SMangaUpdate({ newManga.getOrThrow() }, { newChapters.getOrThrow() })
    }

    @Suppress("DEPRECATION")
    override suspend fun getPageList(chapter: SChapter): List<Page> =
        older { fetchPageList(chapter) }

    /**
     * Returns the list of filters for the source.
     */
    override fun getFilterList(): FilterList = FilterList()

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getPopularManga"),
    )
    fun fetchPopularManga(page: Int): Observable<MangasPage> =
        throw IllegalStateException("Not used")

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getSearchManga"),
    )
    fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
        throw IllegalStateException("Not used")

    @Deprecated(
        "Use the non-RxJava API instead",
        ReplaceWith("getLatestUpdates"),
    )
    fun fetchLatestUpdates(page: Int): Observable<MangasPage> =
        throw IllegalStateException("Not used")
}

/** What [CatalogueSource.getMangaUpdate] has already asked the source for by its own call. */
private class Asked(val details: Boolean, val chapters: Boolean) : AbstractCoroutineContextElement(Asked) {
    companion object Key : CoroutineContext.Key<Asked>
}

/** Only a call the source doesn't have is unsupported; a network or Cloudflare error keeps its own name. */
private suspend fun <T> older(call: () -> Observable<T>): T = try {
    call().awaitSingle()
} catch (e: IllegalStateException) {
    if (e.message == "Not used") throw UnsupportedOperationException() else throw e
} catch (e: LinkageError) {
    throw UnsupportedOperationException(e.toString(), e)
}
