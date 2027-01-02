package ani.dantotsu.media.anime

import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.Selected
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.SourcedTitle
import ani.dantotsu.media.SourceSearch
import ani.dantotsu.media.anime.selector.EpisodeStreamCarryOver
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
import ani.dantotsu.media.anime.selector.SelectedFamilyStore
import ani.dantotsu.media.anime.selector.SelectedKeyStore
import ani.dantotsu.others.Jikan
import ani.dantotsu.others.Kitsu
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.animesource.model.SAnime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The episodes of one anime: from the chosen extension, with the titles, stories and pictures others know. Until an extension has
 * answered, or without one, they are the episodes that are known to be out. Follows the Android app's watch page.
 */
class WatchTitle(media: Media, scope: CoroutineScope) : SourcedTitle<Episode>(media, scope, AnimeSources) {
    /** One episode as a page shows it. [playable] when an extension has it. */
    data class Shown(
        val key: String, val number: String, val title: String, val story: String?, val picture: FileUrl?, val date: String?, val rating: String?,
        val filler: Boolean, val sub: Boolean, val dub: Boolean, val playable: Boolean,
    ) {
        val count = MediaNameAdapter.findEpisodeNumber(number) ?: number.toFloatOrNull() ?: 9999f
    }

    data class State(val from: SourceChoice = SourceChoice(), val episodes: List<Shown> = emptyList(), val asking: Boolean = true)

    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now
    override val from get() = now.value.from
    override fun change(by: (SourceChoice) -> SourceChoice) = now.update { it.copy(from = by(it.from)) }

    private val anime = checkNotNull(media.anime)
    private var listed: Map<String, Episode> = emptyMap()

    companion object {
        fun downloadId(folder: String) = ani.dantotsu.media.localMediaId(folder, true)
    }

    /** The episode itself, with the streams that were loaded into it. */
    val selectedServer get() = selected().server
    fun episode(key: String): Episode? = found?.get(key)

    /** The key of the one to go on with, by the [progress] on the list and by what was watched here. */
    fun next(progress: Int?): String? =
        if (media.isNotYetReleased()) null
        else ContinueEpisode.find(listed, progress, PrefManager.getCustomVal<String?>("${media.id}_current_ep", ""), PrefManager.getVal(PrefName.WatchPercentage)) { EpisodeProgress.share(media.id, it) }

    init {
        // Nobody knows anything about a file somebody brought.
        when {
            media.isUnlinkedPlayback() -> load()
            media.isNotYetReleased() -> now.update { it.copy(asking = false) }
            else -> scope.launch(Dispatchers.IO) { askOthers() }
        }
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

    override fun canAutoSearch() = !media.isNotYetReleased()

    override fun firstChoice() = super.firstChoice().apply { preferDub = PrefManager.getVal(PrefName.SettingsPreferDub) }

    override fun prepare(parser: BaseParser?, selected: Selected) {
        (parser as? DynamicAnimeParser)?.sourceLanguage = selected.langIndex
        (parser as? AnimeParser)?.selectDub = selected.preferDub
    }

    override fun dub(parser: BaseParser?, selected: Selected?) = selected?.preferDub.takeIf { (parser as? AnimeParser)?.isDubAvailableSeparately() == true }

    override fun load(again: Boolean) {
        if (!media.isUnlinkedPlayback()) return super.load(again)
        found = anime.episodes
        now.update { it.copy(from = it.from.copy(search = SourceSearch.FOUND), asking = false) }
        show()
    }

    override suspend fun ask(source: Int, kept: ((Map<String, Episode>) -> Unit)?) = AnimeSources.loadEpisodesFromMedia(source, media, kept)

    override suspend fun pick(source: Int, show: ShowResponse): MutableMap<String, Episode> {
        if (show.sAnime == null) show.sAnime = SAnime.create().apply { url = show.link; title = show.name; thumbnail_url = show.coverUrl.url }
        return AnimeSources.pickShow(source, media.id, show)
    }

    override suspend fun search(source: Int, words: String) = AnimeSources[source].search(words)

    override fun take(new: MutableMap<String, Episode>) {
        EpisodeStreamCarryOver.carryAll(found, new)
        anime.episodes = new.ifEmpty { null }?.toMutableMap()
    }

    override fun sourceChanged(before: Int, now: Int) {
        if (!RememberedSelectionPolicy.clearsMemoryOnSourceChange(before, now)) return
        SelectedKeyStore.save(media.id, null)
        SelectedFamilyStore.save(media.id, null)
    }

    fun chooseDub(dub: Boolean) {
        save(selected().apply { sourceIndex = from.source; preferDub = dub })
        load(again = true)
    }

    /** The ones that are out, as far as anybody tells. */
    private fun known(): Map<String, Episode> {
        if (media.isNotYetReleased()) return emptyMap()
        val out = anime.nextAiringEpisode ?: anime.totalEpisodes
        val numbers = listOfNotNull(anime.anifyEpisodes, anime.kitsuEpisodes, anime.fillerEpisodes).flatMap { it.keys }.mapNotNull { it.toIntOrNull() }.filter { it > 0 && (out == null || it <= out) }
        val last = numbers.maxOrNull() ?: 0
        return (1..maxOf(last, out ?: 0)).associate { "$it" to Episode("$it") }
    }

    @Synchronized
    override fun show() {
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
        now.update { it.copy(episodes = if (it.from.newestFirst) all.reversed() else all) }
    }
}

/** True when AniList or MAL says the title hasn't come out yet (raw enum or translated label). */
fun Media.isNotYetReleased(): Boolean {
    val raw = status?.trim() ?: return false
    if (raw.equals("NOT_YET_RELEASED", ignoreCase = true) || raw.equals("NOT YET RELEASED", ignoreCase = true)) return true
    val localized = currContext()?.getString(R.string.status_not_yet_released)?.trim()
    return localized != null && raw.equals(localized, ignoreCase = true)
}
