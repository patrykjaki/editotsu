package ani.dantotsu.cloudstream

import ani.dantotsu.media.anime.player.HlsPlaylist
import ani.dantotsu.okHttpClient
import ani.dantotsu.util.Logger
import fi.iki.elonen.NanoHTTPD
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8
import java.util.UUID

/**
 * Plays videos that a plugin unscrambles while they load (`getVideoInterceptor`). The player can't run
 * the plugin's code itself, so it opens an address on this phone and every part is fetched here,
 * through that code. Only this phone can reach it, and only with the random key in the address.
 */
class CloudstreamRelay(private val client: () -> OkHttpClient) : NanoHTTPD("127.0.0.1", 0) {

    private class Source(val client: OkHttpClient, val headers: Map<String, String>)

    /** Addresses for everything that loads with the same headers through the same plugin code. */
    inner class Route internal constructor(private val key: String) {
        /** [fallbackEnding] says what [url] is when its own ending doesn't. */
        fun address(url: String, fallbackEnding: String?): String = address(key, url, fallbackEnding)
    }

    /** The last few videos; an episode opened long before is asked for again anyway. */
    private val sources = object : LinkedHashMap<String, Source>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Source>) = size > KEEP
    }

    fun open(url: String, playlist: Boolean, headers: Map<String, String>, interceptor: Interceptor): String =
        route(headers, interceptor).address(url, if (playlist) "m3u8" else null)

    fun route(headers: Map<String, String>, interceptor: Interceptor): Route {
        synchronized(this) { if (!isAlive) start(SOCKET_READ_TIMEOUT, true) }
        val key = UUID.randomUUID().toString()
        val source = Source(
            client().newBuilder().addInterceptor(interceptor).build(),
            // OkHttp unpacks only what it asked for itself.
            headers.filterKeys { !it.equals("Accept-Encoding", ignoreCase = true) },
        )
        synchronized(sources) { sources[key] = source }
        return Route(key)
    }

    private fun address(key: String, url: String, fallbackEnding: String?): String {
        val own = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        val ending = own.takeIf { it in ENDINGS } ?: fallbackEnding
        return "http://127.0.0.1:$listeningPort/$key/${url.encodeUtf8().base64Url()}" + ending?.let { ".$it" }.orEmpty()
    }

    override fun serve(session: IHTTPSession): Response {
        val parts = session.uri.trim('/').split('/')
        val key = parts.first()
        val source = synchronized(sources) { sources[key] }
        val url = parts.getOrNull(1)?.substringBefore('.')?.decodeBase64()?.utf8()
        if (source == null || url == null) return plain(Response.Status.NOT_FOUND, "Not found")
        return try {
            val request = Request.Builder().url(url).apply {
                source.headers.forEach { (name, value) -> header(name, value) }
                session.headers["range"]?.let { header("Range", it) }
            }.build()
            val upstream = source.client.newCall(request).execute()
            try {
                answer(key, upstream)
            } catch (e: Exception) {
                upstream.close()
                throw e
            }
        } catch (e: Exception) {
            Logger.log("Cloudstream relay: ${e.javaClass.simpleName}")
            plain(Response.Status.INTERNAL_ERROR, "Failed")
        }
    }

    private fun answer(key: String, upstream: okhttp3.Response): Response {
        val status = Response.Status.lookup(upstream.code) ?: Response.Status.INTERNAL_ERROR
        // These servers hide what they send, so the content decides and not its type.
        if (upstream.isSuccessful && upstream.peekBody(PLAYLIST_START.length + 3L).string().removePrefix(BOM).startsWith(PLAYLIST_START)) {
            val playlist = upstream.use { it.body.string() }.removePrefix(BOM)
            val segments = if ("#EXT-X-MAP" in playlist) "mp4" else "ts"
            val rewritten = HlsPlaylist.rewrite(playlist, upstream.request.url.toString()) { url, target ->
                address(
                    key, url,
                    when (target) {
                        HlsPlaylist.Target.PLAYLIST -> "m3u8"
                        HlsPlaylist.Target.SEGMENT -> segments
                        HlsPlaylist.Target.OTHER -> null
                    },
                )
            }
            return newFixedLengthResponse(Response.Status.OK, "application/vnd.apple.mpegurl", rewritten)
        }
        val body = upstream.body
        val type = upstream.header("Content-Type") ?: "application/octet-stream"
        val length = body.contentLength()
        val response =
            if (length >= 0) newFixedLengthResponse(status, type, body.byteStream(), length)
            else newChunkedResponse(status, type, body.byteStream())
        listOf("Content-Range", "Accept-Ranges").forEach { name -> upstream.header(name)?.let { response.addHeader(name, it) } }
        return response
    }

    private fun plain(status: Response.Status, text: String) = newFixedLengthResponse(status, MIME_PLAINTEXT, text)

    companion object {
        private const val KEEP = 64
        private const val PLAYLIST_START = "#EXTM3U"
        private const val BOM = "\uFEFF"

        /** Endings the player accepts as they are; anything else gets the one that fits its place. */
        private val ENDINGS = setOf(
            "m3u8", "ts", "m2ts", "mp4", "m4s", "m4v", "m4a", "cmfv", "cmfa", "fmp4", "aac", "ac3", "ec3", "mp3", "vtt", "webvtt", "mkv", "webm", "mpd",
        )

        private val shared by lazy { CloudstreamRelay { okHttpClient } }

        fun route(headers: Map<String, String>, interceptor: Interceptor): Route = shared.route(headers, interceptor)
    }
}
