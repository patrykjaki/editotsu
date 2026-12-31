package eu.kanade.tachiyomi.source

import ani.dantotsu.download.savedMediaGson
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.parsers.DynamicMangaParser
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.interceptor.CloudflareBypassException
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import rx.Observable
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable

/**
 * Manga sources are compiled against tachiyomix 1.7 and call these by exact name and type. One that is
 * missing makes every search of an updated source come back empty.
 */
class MangaSourceFormatTest {

    @Before
    fun setUp() {
        Injekt.addSingletonFactory { MangaCache() }
    }

    private fun has(type: Class<*>, vararg names: String) {
        val known = type.methods.map { it.name }.toSet()
        assertEquals(type.simpleName, emptyList<String>(), names.filter { it !in known })
    }

    private fun properties(vararg names: String) =
        names.flatMap { listOf("get$it", "set$it") }.toTypedArray()

    @Test
    fun `everything a 1_7 source fills in exists`() {
        has(
            SManga::class.java,
            *properties(
                "AltTitles", "Banner", "ContentRating", "ExternalLinks", "ExtraInfo", "Genres", "Language",
                "Memo", "OriginalLanguage", "Rating", "ReadingMode", "Stats", "Trackers", "Update_strategy",
            ),
        )
        has(
            SChapter::class.java,
            *properties(
                "ContentAccess", "HasMusic", "Language", "Memo", "Note", "Number", "Scanlators", "Stats",
                "Thumbnail", "Volume",
            ),
        )
        has(Page::class.java, "getIndex", "getUrl", *properties("ImageUrl", "MusicKey", "Uri"))
        assertEquals(
            listOf(
                "AniList", "Bangumi", "Comick", "Hikka", "Kitsu", "MangaBaka", "MangaUpdates", "MyAnimeList",
                "Shikimori", "AnimePlanet", "NovelUpdates",
            ),
            SManga.Tracker.entries.map { it.name },
        )
        assertEquals(listOf("Everyone", "Teen", "Mature", "Adults"), SManga.ContentRating.entries.map { it.name })
        assertEquals(listOf("RightToLeft", "LeftToRight", "LongStrip"), SManga.ReadingMode.entries.map { it.name })
    }

    @Test
    fun `old and new ways to make pages and updates both exist`() {
        val text = String::class.java
        val int = Int::class.javaPrimitiveType
        Page::class.java.getConstructor(int, text, text, android.net.Uri::class.java)
        Page::class.java.getConstructor(int, text, text, text)
        Page::class.java.getConstructor(text, text, text)
        val lazy = Function1::class.java
        SMangaUpdate::class.java.getConstructor(lazy, lazy, lazy)
        SMangaUpdate::class.java.getConstructor(SManga::class.java, List::class.java)
        val getters = SMangaUpdate::class.java.methods.filter { it.name == "getManga" }.map { it.returnType }
        assertEquals(setOf(lazy, SManga::class.java), getters.toSet())
    }

    @Test
    fun `chapter numbers read the same both ways`() {
        val chapter = SChapterImpl()
        assertEquals("nan", chapter.number)
        assertEquals(-1f, chapter.chapter_number)
        chapter.number = "12a"
        assertEquals("12a", chapter.number)
        assertEquals(12.1f, chapter.chapter_number)
        chapter.number = "12B"
        assertEquals(12.2f, chapter.chapter_number)
        chapter.number = "12z"
        assertEquals(12f, chapter.chapter_number)
        chapter.chapter_number = 7f
        assertEquals("7", chapter.number)
        chapter.number = "nan"
        assertEquals(-1f, chapter.chapter_number)
    }

    private fun fullChapter() = SChapter.create().apply {
        url = "/c/1"
        name = "Chapter 1"
        number = "1"
        scanlators = listOf("Group")
        contentAccess = SChapter.ContentAccess.Locked
        stats = SChapter.Stats(views = 5)
        thumbnail = SChapter.Thumbnail("https://example.org/a.jpg")
    }

    @Test
    fun `a chapter with everything set can still be saved and read back`() {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use { it.writeObject(fullChapter() as Serializable) }
        val read = ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).readObject() as SChapter
        assertEquals("1", read.number)
        assertEquals(SChapter.ContentAccess.Open, read.contentAccess)
        assertEquals(SChapter.Stats(), read.stats)

        val json = savedMediaGson.fromJson(savedMediaGson.toJson(fullChapter()), SChapterImpl::class.java)
        assertEquals("/c/1", json.url)
        assertEquals("Group", json.scanlator)
        assertEquals(SChapter.ContentAccess.Open, json.contentAccess)
    }

    @Test
    fun `a chapter saved by an older version keeps its number`() {
        val old = """{"url":"/c/5","name":"Five","chapter_number":5.5,"date_upload":3,"scanlators":["A"],"locked":false}"""
        val read = savedMediaGson.fromJson(old, SChapterImpl::class.java)
        assertEquals(5.5f, read.chapter_number)
        assertEquals("5.5", read.number)
        assertEquals("A", read.scanlator)
    }

    private class FakeSource(
        private val search: () -> MangasPage = { MangasPage(emptyList(), false) },
        private val update: () -> SMangaUpdate = { error("no update") },
    ) : CatalogueSource {
        override val id = 1L
        override val name = "Fake"
        override val lang = "en"
        override val supportsLatest = false
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) = search()
        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ) = update()
    }

    private fun parser(source: MangaSource) = DynamicMangaParser(
        MangaExtension.Installed(
            name = "Fake", pkgName = "fake.pkg", versionName = "1.6.1",
            versionCode = 1L, libVersion = 1.6, lang = "en",
            isNsfw = false, hasReadme = false, hasChangelog = false,
            pkgFactory = null, sources = listOf(source), icon = null,
        ),
    )

    @Test
    fun `a source missing a call fails with an exception, not an error nobody catches`() {
        val broken = FakeSource(search = { throw NoSuchMethodError("setSomethingNew") })
        val failure = runCatching { runBlocking { parser(broken).search("q") } }.exceptionOrNull()
        assertTrue("$failure", failure is Exception)
    }

    @Test
    fun `chapters arrive even when the details fail`() {
        val source = FakeSource(
            update = { SMangaUpdate(manga = { error("details are down") }, chapters = { listOf(fullChapter()) }) },
        )
        val manga = SManga.create().apply { url = "/m" }
        val chapters = runBlocking { parser(source).loadChapters("/m", null, manga) }
        assertEquals(listOf("/c/1"), chapters.map { it.link })
    }

    @Test
    fun `an update with ready values works like the lazy one`() {
        val manga = SManga.create().apply { title = "T" }
        val update = SMangaUpdate(manga, listOf(fullChapter()))
        assertEquals("T", runBlocking { update.manga() }.title)
        assertNull(update.related)
    }

    @Test
    fun `a source that answers neither way fails instead of calling itself for ever`() {
        val silent = object : CatalogueSource {
            override val id = 1L
            override val name = "Silent"
            override val lang = "en"
            override val supportsLatest = false
        }
        val manga = SManga.create().apply { url = "/m" }
        val details = runCatching { runBlocking { silent.getMangaDetails(manga) } }.exceptionOrNull()
        val chapters = runCatching { runBlocking { silent.getChapterList(manga) } }.exceptionOrNull()
        assertTrue("$details", details is IllegalStateException)
        assertTrue("$chapters", chapters is IllegalStateException)
    }

    @Test
    fun `a source with only the older calls still answers`() {
        val older = object : CatalogueSource {
            override val id = 2L
            override val name = "Older"
            override val lang = "en"
            override val supportsLatest = false
            override suspend fun getMangaDetails(manga: SManga) = SManga.create().apply { title = "T" }
            override suspend fun getChapterList(manga: SManga) = listOf(fullChapter())
        }
        val manga = SManga.create().apply { url = "/m" }
        val update = runBlocking { older.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true) }
        assertEquals("T", runBlocking { update.manga() }.title)
        assertEquals(listOf("/c/1"), runBlocking { update.chapters() }.map { it.url })
    }

    /** Has only the oldest calls, and counts them. */
    private open class RxSource(private val detailsFail: Boolean = false) : CatalogueSource {
        override val id = 3L
        override val name = "Rx"
        override val lang = "en"
        override val supportsLatest = false
        var detailCalls = 0
        var chapterCalls = 0
        var searchCalls = 0
        var searchFailure: Throwable? = null

        @Deprecated("old")
        override fun fetchMangaDetails(manga: SManga): Observable<SManga> {
            detailCalls++
            return if (detailsFail) Observable.error(IOException("down"))
            else Observable.just(SManga.create().apply { title = "Rx" })
        }

        @Deprecated("old")
        override fun fetchChapterList(manga: SManga): Observable<List<SChapter>> {
            chapterCalls++
            return Observable.just(listOf(SChapter.create().apply { url = "/c/1"; name = "Chapter 1" }))
        }

        @Deprecated("old")
        override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> {
            searchCalls++
            return searchFailure?.let { Observable.error(it) } ?: Observable.just(MangasPage(emptyList(), false))
        }
    }

    private fun manga() = SManga.create().apply { url = "/m"; title = "M" }

    @Test
    fun `a source with only the oldest calls is asked once for each part`() {
        val source = RxSource()
        val chapters = runBlocking { parser(source).loadChapters("/m", null, manga()) }
        assertEquals(1, chapters.size)
        assertEquals(1 to 1, source.detailCalls to source.chapterCalls)
        assertEquals("Rx", runBlocking { source.getMangaDetails(manga()) }.title)
    }

    @Test
    fun `failed details of an old source cost neither the chapters nor more requests`() {
        val source = RxSource(detailsFail = true)
        val chapters = runBlocking { parser(source).loadChapters("/m", null, manga()) }
        assertEquals(1, chapters.size)
        assertEquals(1 to 1, source.detailCalls to source.chapterCalls)
    }

    @Test
    fun `a source's own newer calls win over the inherited old ones`() {
        val source = object : RxSource() {
            @Deprecated("old")
            override suspend fun getMangaDetails(manga: SManga) = SManga.create().apply { title = "New" }

            @Deprecated("old")
            override suspend fun getChapterList(manga: SManga) = listOf(fullChapter())
        }
        val update = runBlocking { source.getMangaUpdate(manga(), emptyList(), fetchDetails = true, fetchChapters = true) }
        assertEquals("New", runBlocking { update.manga() }.title)
        assertEquals(0 to 0, source.detailCalls to source.chapterCalls)
    }

    @Test
    fun `a search that could not reach the site is not sent twice`() {
        for (failure in listOf(IOException("down"), HttpException(429), CloudflareBypassException())) {
            val source = RxSource().apply { searchFailure = failure }
            val thrown = runCatching { runBlocking { source.getSearchManga(1, "q", FilterList()) } }.exceptionOrNull()
            assertEquals(failure.javaClass, thrown?.javaClass)
            source.searchCalls = 0
            if (failure !is CloudflareBypassException) {
                val shown = runCatching { runBlocking { parser(source).search("q") } }.exceptionOrNull()
                assertEquals("the page says that the search failed", failure.javaClass, shown?.javaClass)
            }
            assertTrue("$failure: ${source.searchCalls}", source.searchCalls <= 1)
        }
    }

    @Test
    fun `leaving the page cancels, a source out of its own time just fails`() {
        val slow = FakeSource(update = { throw CancellationException("own limit") })
        assertTrue(runBlocking { parser(slow).loadChapters("/m", null, manga()) }.isEmpty())

        var finished = false
        runBlocking {
            lateinit var page: Job
            page = launch(start = CoroutineStart.LAZY) {
                parser(FakeSource(update = { page.cancel(); error("closed") })).loadChapters("/m", null, manga())
                finished = true
            }
            page.join()
        }
        assertFalse(finished)
    }
}
