package ani.dantotsu.media.manga

import ani.dantotsu.media.Media
import ani.dantotsu.media.Selected
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.SourcedTitle
import ani.dantotsu.media.anime.EpisodeProgress
import ani.dantotsu.media.manga.mangareader.readOnce
import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The chapters of one manga, from the chosen extension. Follows the Android app's read page. */
class ReadTitle(media: Media, scope: CoroutineScope) : SourcedTitle<MangaChapter>(media, scope, MangaSources) {
    /** [groups] are all who translated it; those in [hidden] are left out of [chapters]. */
    data class State(val from: SourceChoice = SourceChoice(), val chapters: List<MangaChapter> = emptyList(), val groups: List<String> = emptyList(), val hidden: Set<String> = emptySet())

    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now
    override val from get() = now.value.from
    override fun change(by: (SourceChoice) -> SourceChoice) = now.update { it.copy(from = by(it.from)) }

    /** From the first to the last, whatever way round they are shown. */
    private var listed: List<MangaChapter> = emptyList()

    /** The one to go on with, by the [progress] on the list and by what was read here. */
    fun next(progress: Int?): MangaChapter? = ContinueChapter.find(
        listed, progress, PrefManager.getNullableCustomVal("${media.id}_current_chp", null, String::class.java),
        PrefManager.getNullableCustomVal("${media.id}_current_chp_num", null, String::class.java),
    ) { EpisodeProgress.share(media.id, it) }

    /** The chapters one reads when [chapter] is among them: each one once, where several groups have it. */
    fun order(chapter: MangaChapter): List<MangaChapter> = listed.readOnce(chapter)

    fun hide(groups: Set<String>) {
        save(selected().apply { sourceIndex = from.source; scanlators = groups.toList() })
        show()
    }

    override fun prepare(parser: BaseParser?, selected: Selected) {
        (parser as? DynamicMangaParser)?.sourceLanguage = selected.langIndex
    }

    override suspend fun ask(source: Int, kept: ((Map<String, MangaChapter>) -> Unit)?) = MangaSources.loadChaptersFromMedia(source, media, kept)

    override suspend fun pick(source: Int, show: ShowResponse): MutableMap<String, MangaChapter> {
        if (show.sManga == null) show.sManga = SManga.create().apply { url = show.link; title = show.name; thumbnail_url = show.coverUrl.url }
        return MangaSources.pickShow(source, media.id, show)
    }

    override suspend fun search(source: Int, words: String) = MangaSources[source].search(words)

    override fun take(new: MutableMap<String, MangaChapter>) {
        media.manga?.chapters = new
    }

    @Synchronized
    override fun show() {
        val all = found?.values.orEmpty().toList()
        val groups = all.mapNotNull { it.scanlator?.takeIf(String::isNotBlank) }.distinct()
        // Somebody who hid them all would see nothing at all.
        val hidden = selected().scanlators.orEmpty().toSet().takeUnless { it.containsAll(groups) } ?: emptySet()
        listed = all.filter { it.scanlator !in hidden }
        now.update { it.copy(chapters = if (it.from.newestFirst) listed.reversed() else listed, groups = groups, hidden = hidden) }
    }

    /** Asks for the pages of [chapter] where they aren't known yet. False when there are none. */
    suspend fun loadPages(chapter: MangaChapter): Boolean {
        if (chapter.images().isEmpty()) chapter.addImages(withContext(Dispatchers.IO) { MangaSources[from.source].loadImages(chapter.link, chapter.sChapter) })
        return chapter.images().isNotEmpty()
    }

    /** The file of a page, as its source sends it. Nothing when it can't be had. */
    suspend fun <T : Any> loadPage(image: MangaImage, decode: (ByteArray) -> T?): T? {
        val link = image.url
        if (link.url.isEmpty()) return null
        Injekt.get<MangaCache>().get(link.url)?.let { return fetchPage(it.page, it.source, decode) }
        val source = (MangaSources[from.source] as? DynamicMangaParser)?.let { it.extension.sources.getOrNull(it.sourceLanguage) as? HttpSource }
        val page = image.page
        if (page != null && source != null) return fetchPage(page, source, decode)
        return withContext(Dispatchers.IO) {
            val file = File(link.url.removePrefix("file://"))
            if (file.exists()) return@withContext decode(file.readBytes())
            val request = Request.Builder().url(link.url).apply { link.headers.forEach { (name, value) -> addHeader(name, value) } }.build()
            runCatching { Injekt.get<NetworkHelper>().client.newCall(request).execute().use { if (it.isSuccessful) decode(it.body.bytes()) else null } }.getOrNull()
        }
    }
}
