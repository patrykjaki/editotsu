package ani.dantotsu.cloudstream

import ani.dantotsu.FileUrl
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.torrent.TorrentLinks
import ani.dantotsu.util.Logger
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.Episode
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoContainer
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.parsers.VideoType
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Adapts one Cloudstream provider (a MainAPI instance of a loaded plugin) to the app's parser
 * interface, so its sources show up next to the Aniyomi sources and use the same player.
 *
 * Nothing of the Aniyomi extension system is touched: this class only calls the Cloudstream
 * provider and converts its data.
 */
class CloudstreamAnimeParser(
    private val api: MainAPI,
    private val pluginName: String? = null,
) : AnimeParser() {

    override val name: String = api.name

    /** Keys the saved match; kept apart from the Aniyomi sources. */
    override val saveName: String = "cloudstream:${api.name}"

    override val hostUrl: String = api.mainUrl

    override val language: String =
        runCatching { LanguageMapper.getLanguageName(api.lang) }.getOrDefault(api.lang)

    override val iconUrl: String? = null

    /** Every server handed out, by its first link, with its episode's subtitles: the next episode may load while this one plays. */
    private val linksByUrl = ConcurrentHashMap<String, Pair<List<ExtractorLink>, List<SubtitleFile>>>()

    /** Whether the title loaded last has both; they are two lists of the same title. */
    @Volatile
    private var hasSubAndDub = false

    override fun isDubAvailableSeparately(sourceLang: Int?): Boolean = hasSubAndDub

    override val savesPerDub: Boolean get() = false

    override suspend fun search(query: String): List<ShowResponse> {
        // Newer plugins only have the paged search; it falls back to the older one by itself.
        val results = api.search(query, 1)?.items ?: return emptyList()
        return results.mapNotNull { result ->
            val link = result.url ?: return@mapNotNull null
            ShowResponse(
                name = result.name,
                link = link,
                coverUrl = result.posterUrl ?: defaultImage,
                extra = mutableMapOf("cloudstream" to (pluginName ?: api.name)),
            )
        }
    }

    override suspend fun loadEpisodes(
        animeLink: String,
        extra: Map<String, String>?,
        sAnime: SAnime,
    ): List<Episode> {
        hasSubAndDub = false
        val response = api.load(animeLink) ?: return emptyList()
        val episodes: List<com.lagradost.cloudstream3.Episode> = when (response) {
            // Most anime providers use this type. Its episodes are grouped by sub/dub, so the
            // map must be flattened; reading only TvSeriesLoadResponse gave one false episode.
            is AnimeLoadResponse -> {
                val sub = response.episodes[DubStatus.Subbed].orEmpty()
                val dub = response.episodes[DubStatus.Dubbed].orEmpty()
                hasSubAndDub = sub.isNotEmpty() && dub.isNotEmpty()
                (if (selectDub) dub.ifEmpty { sub } else sub.ifEmpty { dub })
                    .ifEmpty { response.episodes.values.flatten() }
            }
            is TvSeriesLoadResponse -> response.episodes
            else -> emptyList()
        }
        if (episodes.isEmpty()) {
            // A series without released episodes has nothing to play. Never invent one:
            // its link would be the series page and no server would come from it.
            if (response is AnimeLoadResponse || response is TvSeriesLoadResponse) {
                Logger.log("Cloudstream: ${api.name} has no episodes for $animeLink")
                return emptyList()
            }
            // A movie has no episode list: the title itself is the playable entry.
            val url = when (response) {
                is MovieLoadResponse -> response.dataUrl
                is LiveStreamLoadResponse -> response.dataUrl
                else -> response.url
            }
            if (url.isNullOrBlank()) {
                Logger.log("Cloudstream: ${api.name} has no playable link for $animeLink")
                return emptyList()
            }
            val sEpisode = SEpisode.create().apply {
                this.url = url
                name = response.name.orEmpty().ifBlank { "1" }
                episode_number = 1f
            }
            return listOf(Episode(number = "1", link = url, title = response.name, sEpisode = sEpisode))
        }
        Logger.log("Cloudstream: ${api.name} returned ${episodes.size} episodes for $animeLink")
        // Seasons count from 1 again; the app keeps one episode per number, so those count through.
        // Episodes without a number, like specials, come after the others.
        val counted = episodes.mapNotNull { it.episode }
        val countThrough = counted.size != counted.distinct().size
        var last = counted.maxOrNull() ?: 0
        return episodes.mapIndexed { index, episode ->
            val count = if (countThrough) index + 1 else episode.episode ?: ++last
            val number = count.toString()
            val sEpisode = SEpisode.create().apply {
                url = episode.data
                name = episode.name.orEmpty().ifBlank { number }
                episode_number = count.toFloat()
                summary = episode.description
                preview_url = episode.posterUrl
            }
            Episode(
                number = number,
                link = episode.data,
                title = episode.name,
                thumbnail = episode.posterUrl ?: "",
                description = episode.description,
                sEpisode = sEpisode,
            )
        }
    }

    override suspend fun loadVideoServers(
        episodeLink: String,
        extra: Map<String, String>?,
        sEpisode: SEpisode,
    ): List<VideoServer> {
        // Plugins ask several servers at once and call back from each.
        val links = CopyOnWriteArrayList<ExtractorLink>()
        val subtitles = CopyOnWriteArrayList<SubtitleFile>()
        val started = try {
            loadLinks(episodeLink, links, subtitles)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Logger.log("Cloudstream: ${api.name} loadLinks threw for $episodeLink: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
        if (links.isEmpty()) {
            Logger.log("Cloudstream: ${api.name} returned no video servers for $episodeLink (started=$started)")
            return emptyList()
        }
        Logger.log("Cloudstream: ${api.name} returned ${links.size} video servers and ${subtitles.size} subtitles")
        return servers(links).map { (name, qualities) ->
            val first = qualities.first()
            linksByUrl[first.url] = qualities to subtitles
            VideoServer(name = name, embed = FileUrl(first.url, first.getAllHeaders()))
        }
    }

    /**
     * Plugins send each quality of a server as a link of its own with the same name, and the app tells
     * servers apart by name. So those become one server, best quality first; a second link of the same
     * quality is another server.
     */
    private fun servers(links: List<ExtractorLink>): List<Pair<String, List<ExtractorLink>>> =
        links.filter { it.url.isNotBlank() }
            .distinctBy { it.url }
            .groupBy { link -> link.name.ifBlank { link.source.ifBlank { name } }.let { if (link.isTorrent()) torrentRowName(it) else it } }
            .flatMap { (name, sameName) ->
                val servers = mutableListOf<MutableList<ExtractorLink>>()
                sameName.forEach { link ->
                    val server = servers.firstOrNull { server -> server.none { it.knownQuality() == link.knownQuality() } }
                    if (server != null) server += link else servers += mutableListOf(link)
                }
                servers.mapIndexed { index, server ->
                    (if (index == 0) name else "$name ${index + 1}") to server.sortedByDescending { it.knownQuality() ?: 0 }
                }
            }

    /**
     * One dead host can take a minute to give up, so with a server in hand the rest get a few
     * seconds after the last answer, and longer while no subtitles came. The plugin keeps working
     * after that: a late subtitle still reaches the servers that share [subtitles].
     */
    private suspend fun loadLinks(
        data: String,
        links: MutableList<ExtractorLink>,
        subtitles: MutableList<SubtitleFile>,
    ): Boolean {
        val answers = Channel<Unit>(Channel.CONFLATED)
        val loading = CoroutineScope(Dispatchers.IO).async {
            try {
                withTimeoutOrNull(GIVE_UP_MS) {
                    api.loadLinks(
                        data = data,
                        isCasting = false,
                        subtitleCallback = { subtitles += it; answers.trySend(Unit) },
                        callback = { links += it; answers.trySend(Unit) },
                    )
                } ?: false
            } finally {
                answers.close()
            }
        }
        try {
            while (true) {
                val answer = when {
                    links.isEmpty() -> answers.receiveCatching()
                    subtitles.isEmpty() -> withTimeoutOrNull(NO_SUBTITLES_YET_MS) { answers.receiveCatching() }
                    else -> withTimeoutOrNull(STRAGGLERS_MS) { answers.receiveCatching() }
                } ?: return true
                if (answer.isClosed) return loading.await()
            }
        } catch (e: CancellationException) {
            loading.cancel()
            throw e
        }
    }

    override suspend fun getVideoExtractor(server: VideoServer): VideoExtractor? {
        val (links, subtitles) = linksByUrl[server.embed.url] ?: return null
        val videos = links.map { link ->
            link.toVideo(Loader(link).file(link.url, link.getAllHeaders(), if (link.type == ExtractorLinkType.M3U8) "m3u8" else null))
        }
        return CloudstreamVideoExtractor(server, videos, subtitles, Loader(links.first()))
    }

    /**
     * Some plugins unscramble a link's videos and subtitles while they load; those play through
     * [CloudstreamRelay], the rest straight from the site.
     */
    private inner class Loader(link: ExtractorLink) {
        private val interceptor = runCatching { api.getVideoInterceptor(link) }.getOrNull()
        private val routes = HashMap<Map<String, String>, CloudstreamRelay.Route>()

        fun file(url: String, headers: Map<String, String>, ending: String?): FileUrl {
            val interceptor = interceptor ?: return FileUrl(url, headers)
            return FileUrl(routes.getOrPut(headers) { CloudstreamRelay.route(headers, interceptor) }.address(url, ending))
        }
    }

    private companion object {
        const val STRAGGLERS_MS = 3_000L
        const val NO_SUBTITLES_YET_MS = 8_000L
        const val GIVE_UP_MS = 90_000L
    }

    private class CloudstreamVideoExtractor(
        override val server: VideoServer,
        private val found: List<Video>,
        @Transient private val subtitleFiles: List<SubtitleFile>,
        // Holds the plugin, so it stays out of anything Android saves.
        @Transient private val loader: Loader,
    ) : VideoExtractor() {
        override suspend fun extract(): VideoContainer = VideoContainer(
            videos = found,
            subtitles = subtitleFiles.mapNotNull { subtitle ->
                val url = subtitle.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val type = SubtitleType.fromUrl(url).takeUnless { it == SubtitleType.UNKNOWN } ?: SubtitleType.VTT
                Subtitle(
                    language = subtitle.lang.ifBlank { "Unknown" },
                    file = loader.file(url, subtitle.headers.orEmpty(), type.name.lowercase()),
                    type = type,
                )
            },
        )
    }
}

private fun ExtractorLink.isTorrent(): Boolean =
    type == ExtractorLinkType.TORRENT || type == ExtractorLinkType.MAGNET || TorrentLinks.isTorrentSource(url)

/** "Unknown" is a number too. */
private fun ExtractorLink.knownQuality(): Int? = quality.takeIf { it > 0 && it != Qualities.Unknown.value }

private fun ExtractorLink.toVideo(file: FileUrl): Video = Video(
    quality = knownQuality(),
    format = when (type) {
        ExtractorLinkType.M3U8 -> VideoType.M3U8
        ExtractorLinkType.DASH -> VideoType.DASH
        else -> VideoType.CONTAINER
    },
    file = file,
    size = null,
)
