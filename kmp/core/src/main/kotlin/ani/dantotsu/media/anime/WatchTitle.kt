package ani.dantotsu.media.anime

import ani.dantotsu.FileUrl
import ani.dantotsu.media.DefaultLanguage
import ani.dantotsu.media.EpisodeOrder
import ani.dantotsu.media.Media
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.Selected
import ani.dantotsu.media.SelectedSource
import ani.dantotsu.media.anime.selector.EpisodeStreamCarryOver
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
import ani.dantotsu.media.anime.selector.SelectedFamilyStore
import ani.dantotsu.media.anime.selector.SelectedKeyStore
import ani.dantotsu.others.Jikan
import ani.dantotsu.others.Kitsu
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.SAnime
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The episodes of one anime: from the chosen extension, with the titles, stories and pictures others know. Until an extension has
 * answered, or without one, they are the episodes that are known to be out. Follows the Android app's watch page.
 */
class WatchTitle(val media: Media, private val scope: CoroutineScope) {
    /** One episode as a page shows it. [playable] when an extension has it. */
    data class Shown(
        val key: String, val number: String, val title: String, val story: String?, val picture: FileUrl?, val date: String?, val rating: String?,
        val filler: Boolean, val sub: Boolean, val dub: Boolean, val playable: Boolean,
    ) {
        val count = MediaNameAdapter.findEpisodeNumber(number) ?: number.toFloatOrNull() ?: 9999f
    }

    enum class Search { NONE, RUNNING, FOUND, NOTHING, FAILED }

    /** [match] is what the source calls the title. [dub] is null where a source doesn't keep dubbed episodes apart. */
    data class State(
        val sources: List<String> = emptyList(), val source: Int = 0, val languages: List<String> = emptyList(), val language: Int = 0,
        val dub: Boolean? = null, val search: Search = Search.NONE, val match: String? = null, val newestFirst: Boolean = false,
        val episodes: List<Shown> = emptyList(), val asking: Boolean = true,
    )

    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now

    private val anime = checkNotNull(media.anime)
    private var loading: Job? = null
    private var found: Map<String, Episode>? = null
    private var listed: Map<String, Episode> = emptyMap()

    /** The episode itself, with the streams that were loaded into it. */
    fun episode(key: String): Episode? = found?.get(key)

    /** The key of the one to go on with, by the [progress] on the list and by what was watched here. */
    fun next(progress: Int?): String? =
        ContinueEpisode.find(listed, progress, PrefManager.getCustomVal<String?>("${media.id}_current_ep", ""), PrefManager.getVal(PrefName.WatchPercentage)) { EpisodeProgress.share(media.id, it) }

    init {
        // Nobody knows anything about a file somebody brought.
        if (media.isUnlinkedPlayback()) load() else scope.launch(Dispatchers.IO) { askOthers() }
    }

    private suspend fun askOthers() {
        media.idMAL?.let { Jikan.getCachedEpisodes(it) }?.let { anime.fillerEpisodes = it }
        kotlinx.coroutines.coroutineScope {
            launch { quietly { EpisodeMetadata.aniZip(media) }?.let { anime.anifyEpisodes = it; show() } }
            launch { quietly { Kitsu.getKitsuEpisodesDetails(media) }?.let { anime.kitsuEpisodes = it; show() } }
            launch {
                val id = media.idMAL ?: return@launch
                quietly { Jikan.getEpisodes(id) { if (it.isNotEmpty()) { anime.fillerEpisodes = it; show() } } }
            }
        }
        now.update { it.copy(asking = false) }
    }

    private suspend fun <T> quietly(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.log(e)
        null
    }

    internal fun selected(): Selected = PrefManager.getNullableCustomVal("Selected-${media.id}", null, Selected::class.java)
        ?: Selected(langIndex = DefaultLanguage.of(AnimeSources[0]), preferDub = PrefManager.getVal(PrefName.SettingsPreferDub))

    internal fun save(selected: Selected) {
        media.selected = selected
        PrefManager.setCustomVal("Selected-${media.id}", selected)
        SelectedSource.nameFor(selected.sourceIndex, AnimeSources.names, listReady = true)?.let { PrefManager.setCustomVal("${SelectedSource.KEY}${media.id}", it) }
    }

    private var loadedWith: Any? = null

    /** Asks the source the first time, and again when [extensions] came or went. */
    fun follow(extensions: Any) {
        if (loadedWith == extensions) return
        loadedWith = extensions
        load()
    }

    /** Asks the chosen source. */
    fun load(again: Boolean = false) {
        if (media.isUnlinkedPlayback()) {
            found = anime.episodes
            now.update { it.copy(search = Search.FOUND, asking = false) }
            return show()
        }
        val names = AnimeSources.names
        val order = EpisodeOrder.of(media.id, selected().recyclerReversed)
        loading?.cancel()
        if (names.isEmpty()) {
            found = null
            now.update { State(newestFirst = order, asking = it.asking) }
            return show()
        }
        val saved = PrefManager.getNullableCustomVal("${SelectedSource.KEY}${media.id}", null, String::class.java)
        val selected = selected().apply { sourceIndex = SelectedSource.resolve(saved, sourceIndex, names).takeIf { it in names.indices } ?: 0 }
        // The first choice is made for the title here; nothing is written before somebody chooses.
        if (SelectedSource.isUnnamed(saved) && selected.langIndex == 0) selected.langIndex = DefaultLanguage.of(AnimeSources[selected.sourceIndex])
        media.selected = selected
        val parser = AnimeSources[selected.sourceIndex]
        (parser as? DynamicAnimeParser)?.sourceLanguage = selected.langIndex
        parser.selectDub = selected.preferDub
        found = null
        now.update { it.copy(
            sources = names, source = selected.sourceIndex, languages = languages(parser), language = selected.langIndex, dub = selected.preferDub.takeIf { parser.isDubAvailableSeparately() },
            search = Search.RUNNING, match = null, newestFirst = order,
        ) }
        show()
        loading = scope.launch(Dispatchers.IO) {
            val source = selected.sourceIndex
            val episodes = AnimeSources.loadEpisodesFromMedia(source, media, if (again) null else { kept -> found = kept; show() })
            arrived(source, episodes)
        }
    }

    private suspend fun arrived(source: Int, episodes: MutableMap<String, Episode>) {
        val parser = AnimeSources[source]
        EpisodeStreamCarryOver.carryAll(found, episodes)
        found = episodes.ifEmpty { null }
        anime.episodes = found?.toMutableMap()
        now.update { it.copy(
            search = if (episodes.isNotEmpty()) Search.FOUND else if (parser.searchFailed) Search.FAILED else Search.NOTHING,
            match = parser.loadSavedShowResponse(media.id)?.name,
            dub = media.selected?.preferDub.takeIf { parser.isDubAvailableSeparately() },
        ) }
        show()
    }

    fun chooseSource(index: Int) {
        val selected = selected()
        val before = now.value.source
        if (before != index) selected.langIndex = DefaultLanguage.of(AnimeSources[index])
        selected.sourceIndex = index
        selected.server = null
        save(selected)
        if (RememberedSelectionPolicy.clearsMemoryOnSourceChange(before, index)) {
            SelectedKeyStore.save(media.id, null)
            SelectedFamilyStore.save(media.id, null)
        }
        load()
    }

    fun chooseLanguage(index: Int) {
        save(selected().apply { sourceIndex = now.value.source; langIndex = index })
        load(again = true)
    }

    fun chooseDub(dub: Boolean) {
        save(selected().apply { sourceIndex = now.value.source; preferDub = dub })
        load(again = true)
    }

    fun turnAround() {
        EpisodeOrder.choose(media.id, !now.value.newestFirst)
        now.update { it.copy(newestFirst = !it.newestFirst) }
        show()
    }

    /** What the source finds for [words]. Throws when it can't be reached. */
    suspend fun search(words: String): List<ShowResponse> = AnimeSources[now.value.source].search(words)

    /** [show] is the right title. */
    fun correct(show: ShowResponse) {
        loading?.cancel()
        val source = now.value.source
        if (show.sAnime == null) show.sAnime = SAnime.create().apply { url = show.link; title = show.name; thumbnail_url = show.coverUrl.url }
        found = null
        now.update { it.copy(search = Search.RUNNING, match = show.name) }
        show()
        loading = scope.launch(Dispatchers.IO) { arrived(source, AnimeSources.pickShow(source, media.id, show)) }
    }

    private fun languages(parser: Any): List<String> = (parser as? DynamicAnimeParser)?.extension?.sources?.map { source ->
        val code = source.lang
        if (code.isBlank() || code == "all" || code == "multi") "Multi" else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }
    }.orEmpty()

    /** The ones that are out, as far as anybody tells. */
    private fun known(): Map<String, Episode> {
        val out = anime.nextAiringEpisode ?: anime.totalEpisodes
        val numbers = listOfNotNull(anime.anifyEpisodes, anime.kitsuEpisodes, anime.fillerEpisodes).flatMap { it.keys }.mapNotNull { it.toIntOrNull() }.filter { it > 0 && (out == null || it <= out) }
        val last = numbers.maxOrNull() ?: 0
        return (1..maxOf(last, out.takeIf { media.status != "NOT_YET_RELEASED" } ?: 0)).associate { "$it" to Episode("$it") }
    }

    @Synchronized
    private fun show() {
        val real = found
        val episodes = real ?: known()
        EpisodeMetadata.addTo(episodes, anime, kitsuWins = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource) == 0)
        val all = episodes.map { (key, it) ->
            Shown(
                key, it.number, it.title?.let(MediaNameAdapter::removeEpisodeNumber)?.takeIf(String::isNotBlank) ?: EpisodeTitles.fallback(key, it), it.desc?.takeIf(String::isNotBlank),
                it.thumb?.takeIf { picture -> picture.url.isNotBlank() }, it.date, it.rating?.takeIf { rating -> (rating.toFloatOrNull() ?: 0f) > 0f }, it.filler, it.hasSub, it.hasDub, playable = real != null,
            )
        }
        listed = episodes
        now.update { it.copy(episodes = if (it.newestFirst) all.reversed() else all) }
    }
}
