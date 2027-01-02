package ani.dantotsu.media.anime

import ani.dantotsu.media.anime.selector.LastRelease
import ani.dantotsu.media.anime.selector.LastReleaseStore
import ani.dantotsu.FileUrl
import ani.dantotsu.media.anime.selector.FamilyPayload
import ani.dantotsu.media.anime.selector.PickerList
import ani.dantotsu.media.anime.selector.PickerListBuilder
import ani.dantotsu.media.anime.selector.PickerRow
import ani.dantotsu.media.anime.selector.PickerRowsBuilder
import ani.dantotsu.media.anime.selector.RecoveryCoordinator
import ani.dantotsu.media.anime.selector.RecoveryResult
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy.AutoplayEntry
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy.ExactSlotAction
import ani.dantotsu.media.anime.selector.RowFacets
import ani.dantotsu.media.anime.selector.RowRef
import ani.dantotsu.media.anime.selector.SelectedFamilyStore
import ani.dantotsu.media.anime.selector.SelectedKeyStore
import ani.dantotsu.media.anime.selector.ShowTitles
import ani.dantotsu.media.anime.selector.SourceLink
import ani.dantotsu.media.anime.selector.SourceRowViewModel
import ani.dantotsu.media.anime.selector.StableCandidateBuilder
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.hasExplicitServer
import ani.dantotsu.parsers.preferredPlayableFallback
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.withTimeoutOrNull

/** One thing that can be played: a video of an extractor. */
class Stream(val extractor: VideoExtractor, val index: Int) {
    val video: Video get() = extractor.videos[index]
}

/** The list one picks from, in the order and with the words of the Android app. */
class StreamList(
    private val extractors: List<VideoExtractor>,
    val list: PickerList,
    private val views: Map<RowRef, SourceRowViewModel>,
    val rows: List<PickerRow> = emptyList(),
) {
    val facets: Map<RowRef, RowFacets> = rows.associate { it.ref to it.facets }
    fun stream(at: RowRef): Stream? = extractors.getOrNull(at.extractor)?.takeIf { at.video in it.videos.indices }?.let { Stream(it, at.video) }
    fun view(at: RowRef): SourceRowViewModel? = views[at]
}

/** The source had a reason not to play this one, in its own words. */
class RefusedBySource(message: String) : Exception(message)

/**
 * Loads the streams of an episode and knows which of them starts by itself: the one chosen last time, or the same release group's.
 * Follows the Android app's picker (`SelectorDialogFragment`).
 */
class EpisodeStreams(private val titles: WatchTitle) {
    private val media = titles.media
    private val rows = PickerRowsBuilder().apply {
        showTitles = ShowTitles(media.userPreferredName, listOfNotNull(media.name, media.nameRomaji, media.nameMAL) + media.synonyms)
    }
    private val makeDefault: Boolean get() = PrefManager.getVal(PrefName.MakeDefault)

    /** Whether something was chosen before that [remembered] looks for. */
    fun remembers(): Boolean = entry() != AutoplayEntry.PICKER

    private fun entry(): AutoplayEntry = RememberedSelectionPolicy.autoplayEntry(
        forcePicker = false, isLocal = media.format == "LOCAL", makeDefault = makeDefault, selectedName = titles.selected().server,
        hasStoredKey = SelectedKeyStore.load(media.id) != null, hasStoredFamily = SelectedFamilyStore.load(media.id) != null, downloadedSource = false,
    ).entry

    /** What to start without asking, or null when somebody has to choose. */
    suspend fun remembered(episode: Episode): Stream? {
        val selected = titles.selected()
        val name = selected.server
        val isRelease = SelectedKeyStore.load(media.id) != null
        when (entry()) {
            AutoplayEntry.PICKER -> return null
            AutoplayEntry.RECOVER -> return recovered(episode)
            AutoplayEntry.NAMED -> Unit
        }
        if (isRelease && name != null && !hasExplicitServer(episode.extractors, name)) lastOf(episode, name)?.let { episode.extractors = (episode.extractors.orEmpty() + it).toMutableList() }
        if (!hasExplicitServer(episode.extractors, name)) {
            // A release is called something else in every episode, so all of them are needed to find the same group's.
            if (isRelease || name == null || !loadOne(episode, name)) return recovered(episode)
        }
        val match = episode.extractors?.find { it.server.name == name }
            ?: (if (isRelease) null else preferredPlayableFallback(episode.extractors) ?: episode.extractors?.firstOrNull())
        if (match == null || match.videos.isEmpty()) return recovered(episode)
        if (makeDefault && match.server.name == name) SelectedKeyStore.save(media.id, StableCandidateBuilder.exactKey(StableCandidateBuilder.providerOf(match.server), match.server))
        return Stream(match, selected.video.takeIf { it in match.videos.indices } ?: 0).also { mark(episode, it) }
    }

    private val sourceName get() = AnimeSources[titles.selected().sourceIndex].name

    /** The release this very episode was last played with: no need to ask the source for its whole list. */
    private suspend fun lastOf(episode: Episode, name: String): VideoExtractor? =
        runCatching { LastReleaseStore.default.find(sourceName, media.id, episode.number, name)?.toExtractor()?.load() }.getOrNull()

    /** [stream] plays. */
    fun remember(episode: Episode, stream: Stream) {
        LastRelease.of(stream.extractor.server, stream.video.file.url)?.let { LastReleaseStore.default.remember(sourceName, media.id, episode.number, it) }
    }

    private suspend fun recovered(episode: Episode): Stream? {
        val key = SelectedKeyStore.load(media.id)
        val family = SelectedFamilyStore.load(media.id)
        if (key == null && family == null) return null
        load(episode)
        val extractors = episode.extractors.orEmpty()
        val found = RecoveryCoordinator.resolve(key, family, selectedName = null, servers = extractors.map { it.server }) as? RecoveryResult.Resolved ?: return null
        val extractor = extractors.find { it.server.name == found.server.name } ?: return null
        val keep = RememberedSelectionPolicy.autoRecoveryPersistence(makeDefault, found.exactKey)
        if (keep.persistLegacyServer) titles.save(titles.selected().apply { server = found.server.name; video = 0 })
        keepKey(keep.exactAction, found.exactKey)
        return Stream(extractor, 0).also { mark(episode, it) }
    }

    /** Loads all of them. [more] is called from any thread each time some arrive. */
    suspend fun load(episode: Episode, ahead: Boolean = false, more: () -> Unit = {}) {
        val link = episode.link ?: return
        if (episode.allStreams && !episode.extractors.isNullOrEmpty()) return
        val before = episode.extractors
        val arrived = mutableListOf<VideoExtractor>()
        val parser = AnimeSources[titles.selected().sourceIndex]
        if (ahead && !parser.allowsPreloading) return
        parser.loadByVideoServers(link, episode.extra, episode.sEpisode ?: return) { extractor ->
            if (extractor.videos.isEmpty()) return@loadByVideoServers
            synchronized(arrived) {
                arrived += extractor
                episode.extractors = arrived.toMutableList()
            }
            more()
        }
        if (arrived.isNotEmpty()) episode.allStreams = true else episode.extractors = before
    }

    private suspend fun loadOne(episode: Episode, name: String, ahead: Boolean = false): Boolean {
        val parser = AnimeSources[titles.selected().sourceIndex]
        if (ahead && !parser.allowsPreloading) return false
        val extractor = parser.loadSingleVideoServer(name, episode.link ?: return false, episode.extra, episode.sEpisode ?: return false, !ahead) ?: return false
        episode.extractors = (episode.extractors.orEmpty() + extractor).toMutableList()
        episode.allStreams = false
        return true
    }

    /** So that the next episode starts at once. */
    suspend fun loadAhead(episode: Episode) {
        val name = titles.selected().server
        if (name == null) load(episode, ahead = true) else if (!hasExplicitServer(episode.extractors, name)) loadOne(episode, name, ahead = true)
    }

    fun list(episode: Episode): StreamList {
        val extractors = episode.extractors.orEmpty().toList()
        val family = SelectedFamilyStore.load(media.id)
        val built = rows.buildWithViews(extractors, SelectedKeyStore.load(media.id), family, AnimeSources[titles.selected().sourceIndex].name)
        return StreamList(extractors, PickerListBuilder.build(built.rows, family != null), built.views, built.rows)
    }

    /** Somebody picked [stream]: the next episodes follow it. */
    fun choose(episode: Episode, stream: Stream) {
        mark(episode, stream)
        if (!makeDefault) return
        val server = stream.extractor.server
        titles.save(titles.selected().apply { this.server = server.name; video = stream.index })
        val key = StableCandidateBuilder.exactKey(StableCandidateBuilder.providerOf(server), server)
        keepKey(RememberedSelectionPolicy.exactSlotAction(makeDefault, key), key)
        val family = StableCandidateBuilder.familyCandidate(server)
        if (family != null && RememberedSelectionPolicy.familySlotAction(makeDefault, family) == RememberedSelectionPolicy.FamilySlotAction.REPLACE) {
            SelectedFamilyStore.save(media.id, FamilyPayload(family.providerPkg, family.groupKey, soft = family.soft))
        }
    }

    /** Nobody shares what was chosen, so it doesn't start by itself the next time. */
    fun forgetRelease(episode: Episode) {
        LastReleaseStore.default.forget(sourceName, media.id, episode.number)
        episode.selectedExtractor = null
        forget()
    }

    /** "Let me pick": nothing starts by itself until something is chosen. */
    fun forget() {
        titles.save(titles.selected().apply { server = null })
        SelectedKeyStore.save(media.id, null)
    }

    /** A source can have a direct link for a torrent of its own. */
    suspend fun withDirectLink(stream: Stream) {
        val asked = stream.extractor.server.video ?: return
        val parser = AnimeSources[titles.selected().sourceIndex] as? DynamicAnimeParser
        val source = parser?.extension?.sources?.getOrNull(parser.sourceLanguage) as? AnimeHttpSource ?: return
        if (!SourceLink.wanted(asked.internalData, stream.video.file.url)) return
        val answer = withTimeoutOrNull(SourceLink.TIMEOUT_MS) { runCatching { source.resolveVideo(asked)?.videoUrl } } ?: return
        SourceLink.refusal(answer.exceptionOrNull())?.let { throw RefusedBySource(it) }
        val link = answer.getOrNull()?.takeIf(SourceLink::usable) ?: return
        val old = stream.video
        stream.extractor.videos = stream.extractor.videos.toMutableList().also { it[stream.index] = old.copy(file = FileUrl(link, old.file.headers)) }
    }

    private fun mark(episode: Episode, stream: Stream) {
        episode.selectedExtractor = stream.extractor.server.name
        episode.selectedVideo = stream.index
    }

    private fun keepKey(action: ExactSlotAction, key: String?) = when (action) {
        ExactSlotAction.WRITE -> SelectedKeyStore.save(media.id, key)
        ExactSlotAction.CLEAR -> SelectedKeyStore.save(media.id, null)
        ExactSlotAction.NO_CHANGE -> Unit
    }
}
