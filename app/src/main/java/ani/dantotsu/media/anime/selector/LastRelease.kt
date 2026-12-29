package ani.dantotsu.media.anime.selector

import ani.dantotsu.FileUrl
import ani.dantotsu.parsers.ListCache
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.parsers.VideoServerPassthrough
import eu.kanade.tachiyomi.animesource.model.Video
import java.io.Serializable

/**
 * The torrent release an episode was last played with. Continuing that episode starts it at once
 * instead of asking the source for its whole list again, which can take many seconds.
 */
data class LastRelease(val name: String, val title: String, val magnet: String, val sourceData: String) : Serializable {

    fun toExtractor(): VideoExtractor =
        VideoServerPassthrough(VideoServer(name, FileUrl(magnet), video = Video(videoUrl = magnet, videoTitle = title, internalData = sourceData)))

    companion object {
        private const val serialVersionUID = 1L

        /** Null for anything but a plain magnet: web links expire, and a source that wants to be asked first is asked. */
        fun of(server: VideoServer, playedUrl: String): LastRelease? {
            val video = server.video ?: return null
            if (!playedUrl.startsWith("magnet:", ignoreCase = true)) return null
            if (SourceLink.wanted(video.internalData, playedUrl)) return null
            return LastRelease(server.name, video.videoTitle, playedUrl, video.internalData)
        }
    }
}

/** [LastRelease]s per source and title, a few episodes back. Calls read or write a file: not for the main thread. */
class LastReleaseStore(private val cache: ListCache<LastRelease>) {

    /** The stored release of [episode], if it is still the one called [name]. */
    fun find(source: String, mediaId: Int, episode: String, name: String?): LastRelease? =
        cache.load(source, mediaId)?.get(episode)?.takeIf { it.name == name }

    @Synchronized
    fun remember(source: String, mediaId: Int, episode: String, release: LastRelease) {
        val kept = LinkedHashMap(cache.load(source, mediaId).orEmpty())
        kept.remove(episode)
        kept[episode] = release
        while (kept.size > EPISODES) kept.remove(kept.keys.first())
        cache.save(source, mediaId, kept)
    }

    /** Nobody shares it any more: the next play asks the source again. */
    @Synchronized
    fun forget(source: String, mediaId: Int, episode: String) {
        val kept = cache.load(source, mediaId) ?: return
        if (kept.remove(episode) == null) return
        if (kept.isEmpty()) cache.clear(source, mediaId) else cache.save(source, mediaId, kept)
    }

    @Synchronized
    fun forgetAll(source: String, mediaId: Int) = cache.clear(source, mediaId)

    companion object {
        const val EPISODES = 5

        val default = LastReleaseStore(ListCache {
            ani.dantotsu.App.context?.cacheDir?.let { java.io.File(it, "last_releases") }
        })
    }
}
