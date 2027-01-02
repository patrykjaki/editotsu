package ani.dantotsu.media.anime

import ani.dantotsu.torrent.TorrentRelayLink
import ani.dantotsu.torrent.TorrentServerManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import ani.dantotsu.connections.subtitles.SubtitleText
import ani.dantotsu.currContext
import java.io.File
import ani.dantotsu.R
import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.sendProgress
import ani.dantotsu.connections.shouldSyncProgress
import ani.dantotsu.defaultHeaders
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.continueListWith
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.anime.player.AudioTrackChoice
import ani.dantotsu.media.anime.player.EpisodeResumeKeys
import ani.dantotsu.media.anime.player.MpvNetworkOptions
import ani.dantotsu.media.anime.player.PlaybackRequest
import ani.dantotsu.media.anime.player.PlaybackSpeedSelection
import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.ResumeStart
import ani.dantotsu.media.anime.player.SubtitleLanguageMatch
import ani.dantotsu.media.anime.player.playbackRequest
import ani.dantotsu.others.AniSkip
import ani.dantotsu.others.AniSkip.getType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlin.math.roundToLong

/** A part one may want to skip, in milliseconds. */
class Skip(val type: String, val from: Long, val to: Long) {
    val name: String = type.getType()
    val isTheme get() = type == "op" || type == "ed" || type == "mixed-op" || type == "mixed-ed"
}

/** Which subtitles to show: none, a file of the source's (by its place in the request), or a track of the video. */
sealed interface SubtitlePick {
    data object Off : SubtitlePick
    data class OfSource(val index: Int) : SubtitlePick
    data class InVideo(val id: Int) : SubtitlePick

    /** Found online, or a file of this computer. [path] is the app's own copy. */
    data class Added(val id: String, val title: String, val provider: String, val language: String, val path: String) : SubtitlePick
}

/** What is remembered about watching one episode. The Android app's player keeps the same things under the same names. */
class WatchedEpisode(private val titles: WatchTitle, val key: String) {
    private val media = titles.media
    val episode: Episode = checkNotNull(titles.episode(key)) { "no episode $key" }
    private val place = resumePositionKey(media.id, key)
    private val subtitleKey = legacySubLangKey(media.id, episode.number)
    private val audioKey = "${media.id}_audio_track"
    private val cursed: Boolean get() = PrefManager.getVal(PrefName.CursedSpeeds)
    private val wantedLanguage: String get() = SubtitleLanguageMatch.settingsLanguage(PrefManager.getVal<Int>(PrefName.SubLanguage))

    /** It is being watched: the title goes on from here, and stands first under "Continue watching". */
    fun begin() {
        PrefManager.setCustomVal("${media.id}_current_ep", key)
        if (media.isUnlinkedPlayback()) return
        val list = PrefManager.getNullableCustomVal("continueAnimeList", listOf<Int>(), List::class.java)?.filterIsInstance<Int>().orEmpty()
        PrefManager.setCustomVal("continueAnimeList", continueListWith(list, media.id))
    }

    /** Where it starts. One that was seen to its end starts over. */
    fun startAt(): Long {
        val saved = PrefManager.getCustomVal(place, 0L).takeIf { it > 0 }
            ?: EpisodeResumeKeys.compatibleAlias(key, titles.state.value.episodes.mapTo(HashSet()) { it.key })?.let { PrefManager.getCustomVal(resumePositionKey(media.id, it), 0L) } ?: 0L
        return ResumeStart.startPosition(saved, PrefManager.getCustomVal("${place}_max", Long.MAX_VALUE).takeIf { it != Long.MAX_VALUE })
    }

    /** Nothing while it still loads: that would forget the place. */
    fun keepPlace(position: Long, duration: Long) {
        if (position <= 0) return
        PrefManager.setCustomVal(place, position)
        if (duration > 0) PrefManager.setCustomVal("${place}_max", duration)
    }

    /** [address] is where the video is played from, which for a torrent is this computer. */
    fun request(stream: Stream, address: String, startAt: Long): PlaybackRequest = playbackRequest(
        video = stream.video.let { if (address == it.file.url) it else it.copy(file = it.file.copy(url = address)) }, defaultHeaders = defaultHeaders, subtitles = stream.extractor.subtitles, startPositionMs = startAt,
        title = episode.title, seriesTitle = media.userPreferredName, episodeNumber = episode.number, coverUrl = media.cover,
        fallbackSubLang = wantedLanguage, embedUrl = stream.extractor.server.embed.url, audioTracks = stream.extractor.audioTracks,
        mpvFileOptions = stream.extractor.mpvFileOptions,
    ).let { asked ->
        val link = TorrentRelayLink.parse(asked.uri) ?: return@let asked
        asked.copy(sourceLease = Injekt.get<TorrentServerManager>().adoptPrebufferLease(link.hash, link.index))
    }

    /** What mpv is told for this one file. */
    fun options(request: PlaybackRequest): String = listOf(
        MpvNetworkOptions.buildPerFilePerformanceOptions(request.sourceClass, request.headers, request.startPositionMs, PrefManager.getVal(PrefName.PlayerBufferSize)),
        request.extraMpvOptions,
    ).filter { it.isNotBlank() }.joinToString(",")

    /** The one chosen before, else the one in the language of the settings, first from the source's own files. */
    fun subtitle(request: PlaybackRequest, tracks: List<PlayerTrack>): SubtitlePick {
        added()?.let { return it }
        val saved = PrefManager.getNullableCustomVal(subtitleKey, null, String::class.java)
        if (saved == "None") return SubtitlePick.Off
        SubtitleLanguageMatch.parseEmbeddedKey(saved)?.let { key ->
            SubtitleLanguageMatch.restoreEmbedded(tracks.map { SubtitleLanguageMatch.EmbeddedRef(it.id, it.language, it.name) }, key)?.let { return SubtitlePick.InVideo(it) }
        }
        val files = request.externalSubtitles
        val file = files.indexOfFirst { it.language == saved }.takeIf { it >= 0 } ?: SubtitleLanguageMatch.pick(files.withIndex().toList(), wantedLanguage) { it.value.language }?.index
        if (file != null) return SubtitlePick.OfSource(file)
        return SubtitleLanguageMatch.bestEmbedded(tracks, saved.takeIf(SubtitleLanguageMatch::isLanguageChoice), wantedLanguage)?.let { SubtitlePick.InVideo(it.id) } ?: SubtitlePick.Off
    }

    /** The one that was added to this episode, if its file is still there. */
    private fun added(): SubtitlePick.Added? = EpisodeSubtitleStore.getSavedSubtitle(media.id, episode.number)?.let { saved ->
        saved.filePath?.takeIf { File(it).length() > 0 }?.let { SubtitlePick.Added(saved.id, saved.displayName, saved.provider, saved.language, it) }
    }

    /** Keeps [text] with the episode. Nothing when it couldn't be written, or when [isWanted] no longer holds. */
    fun addSubtitle(id: String, title: String, provider: String, language: String, text: SubtitleText, isWanted: () -> Boolean): SubtitlePick.Added? {
        val folder = currContext()?.filesDir ?: return null
        val file = File.createTempFile("added", ".${text.extension}")
        try {
            file.writeText(text.text)
            val kept = EpisodeSubtitleStore.saveSubtitleIfCurrent(folder, media.id, episode.number, EpisodeSubtitleStore.SavedEpisodeSubtitle(id, title, provider, language), file, isWanted)
            return if (kept) added() else null
        } finally {
            file.delete()
        }
    }

    fun keepSubtitle(pick: SubtitlePick, request: PlaybackRequest, tracks: List<PlayerTrack>) {
        if (pick is SubtitlePick.Added) return
        currContext()?.let { EpisodeSubtitleStore.clearSavedSubtitle(it, media.id, episode.number) }
        val words = when (pick) {
            SubtitlePick.Off -> "None"
            is SubtitlePick.OfSource -> request.externalSubtitles[pick.index].language
            is SubtitlePick.InVideo -> tracks.find { it.id == pick.id }?.let { SubtitleLanguageMatch.embeddedKey(it.id, it.language, it.name) }
            is SubtitlePick.Added -> null
        } ?: return
        PrefManager.setCustomVal(subtitleKey, words)
    }

    /** The sound to change to, or null when the right one plays. */
    fun audio(tracks: List<PlayerTrack>): PlayerTrack? = AudioTrackChoice.restore(tracks, PrefManager.getNullableCustomVal(audioKey, null, String::class.java))
    fun keepAudio(track: PlayerTrack) = PrefManager.setCustomVal(audioKey, AudioTrackChoice.encode(track))

    val speeds: List<Float> get() = PlaybackSpeedSelection.values(cursed)
    fun speed(): Float = speeds.let { it.getOrNull(PrefManager.getCustomVal(PlaybackSpeedSelection.key(media.id, cursed), PrefManager.getVal(PrefName.DefaultSpeed))) ?: 1f }
    fun keepSpeed(speed: Float) = PrefManager.setCustomVal(PlaybackSpeedSelection.key(media.id, cursed), speeds.indexOf(speed))

    suspend fun skips(stream: Stream, duration: Long): List<Skip> {
        if (!PrefManager.getVal<Boolean>(PrefName.TimeStampsEnabled)) return emptyList()
        val own = stream.extractor.server.video?.timestamps.orEmpty().map { it.toAniSkipStamp() }
        val number = MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt() ?: episode.number.toFloatOrNull()?.toInt()
        val found: List<AniSkip.Stamp> = own.ifEmpty {
            if (number == null) return emptyList()
            loadSkipTimes(media, media.idMAL, number, duration / 1000, PrefManager.getVal(PrefName.UseProxyForTimeStamps), episode) { _, _, _ -> null }.orEmpty()
        }
        return found.map { Skip(it.skipType, (it.interval.startTime * 1000).roundToLong(), (it.interval.endTime * 1000).roundToLong()) }
    }

    private val isFirstEpisode: Boolean
        get() {
            val state = titles.state.value
            val asc = if (state.from.newestFirst) state.episodes.reversed() else state.episodes
            return asc.firstOrNull()?.let { it.key == key }
                ?: (MediaNameAdapter.findEpisodeNumber(episode.number) == 1f)
        }

    private val tracksProgress: Boolean
        get() = PendingProgressRules.tracksProgress(
            PrefManager.getVal(PrefName.RescueMode),
            MAL.token != null,
            Anilist.token != null || Anilist.userid != null,
        )

    /** Whether the title goes on the list when episode 1 is only begun. */
    fun countsFromZero(): Boolean =
        isFirstEpisode && !PrefManager.getVal<Boolean>(PrefName.AskIndividualPlayer) && PrefManager.getVal<Boolean>(PrefName.ChapterZeroPlayer)

    /** Whether the lists should hear that this one was seen (or begun for episode 1). */
    fun syncs(ended: Boolean): Boolean = shouldSyncProgress(
        media,
        incognito = PrefManager.getVal(PrefName.Incognito),
        loggedIn = tracksProgress,
        episodeEnd = ended,
        episode0 = countsFromZero(),
        saveProgress = !PrefManager.getVal<Boolean>(PrefName.AskIndividualPlayer) || PrefManager.getCustomVal("${media.id}_save_progress", true),
        updateForH = PrefManager.getVal(PrefName.UpdateForHPlayer),
    )

    /** The question whether this title goes on the list by itself has no answer yet. */
    val asksToTrack: Boolean
        get() = PrefManager.getVal<Boolean>(PrefName.AskIndividualPlayer) &&
            !PrefManager.getVal<Boolean>(PrefName.Incognito) &&
            tracksProgress &&
            !media.isUnlinkedPlayback() &&
            (!media.isAdult || PrefManager.getVal<Boolean>(PrefName.UpdateForHPlayer)) &&
            PrefManager.getCustomVal("${media.id}_progressDialog", true)

    fun answerTracking(yes: Boolean) {
        PrefManager.setCustomVal("${media.id}_progressDialog", false)
        PrefManager.setCustomVal("${media.id}_save_progress", yes)
        if (!yes) ani.dantotsu.toast(R.string.reset_auto_update)
    }

    /** Tells the lists, or keeps it for later when they can't be reached. [tell] gets what to say about it. */
    suspend fun seen(begun: Boolean = false, tell: (String) -> Unit) {
        val number = if (begun) 0 else MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt() ?: episode.number.toFloatOrNull()?.toInt() ?: return
        sendProgress(media, number, PrefManager.getVal(PrefName.RescueMode)) { words, _, progress -> tell(ani.dantotsu.currContext()?.getString(words, progress).orEmpty()) }
    }

    companion object {
        /** How much of an episode has to be seen. */
        val enough: Float get() = PrefManager.getVal(PrefName.WatchPercentage)
        val seekSeconds: Int get() = PrefManager.getVal(PrefName.SeekTime)
        val skipSeconds: Int get() = PrefManager.getVal(PrefName.SkipTime)
        val goesOn: Boolean get() = PrefManager.getVal(PrefName.AutoPlay)
        val skipsFiller: Boolean get() = PrefManager.getVal(PrefName.AutoSkipFiller)
        fun skips(part: Skip): Boolean = if (part.isTheme) PrefManager.getVal(PrefName.AutoSkipOPED) else part.type == "recap" && PrefManager.getVal(PrefName.AutoSkipRecap)
    }
}
