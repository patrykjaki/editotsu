package ani.dantotsu.cloudstream

import fi.iki.elonen.NanoHTTPD
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** A site that sends everything reversed, and a plugin that turns it back while it loads. */
class CloudstreamRelayTest {

    private val asked = CopyOnWriteArrayList<Map<String, String>>()
    private val addressesAsked = CopyOnWriteArrayList<String>()

    private val files = mapOf(
        "/a/master" to "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,URI=\"audio/ja\"\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow?x=1",
        "/a/low" to
            "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"/key\"\n#EXTINF:4,\n1.jpg\n#EXTINF:4,\nhttps://cdn.example/2.ts?t=2\n#EXT-X-ENDLIST",
        "/a/1.jpg" to "first part",
    )

    private val site = object : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            asked += session.headers.toMap()
            addressesAsked += session.uri + session.queryParameterString?.let { "?$it" }.orEmpty()
            val text = files[session.uri] ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "")
            return newFixedLengthResponse(Response.Status.OK, "application/octet-stream", text.reversed())
                // On a kept connection this server repeats the query of the request before.
                .apply { closeConnection(true) }
        }
    }.apply { start() }
    private val home = "http://127.0.0.1:${site.listeningPort}"

    private val plugin = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        response.newBuilder().body(response.body.string().reversed().toResponseBody(response.body.contentType())).build()
    }

    private val relay = CloudstreamRelay { OkHttpClient() }

    private fun get(url: String, range: String? = null): Pair<Int, String> = OkHttpClient().newCall(
        Request.Builder().url(url).apply { range?.let { header("Range", it) } }.build()
    ).execute().use { it.code to it.body.string() }

    private fun addresses(playlist: String) =
        Regex("""http://127\.0\.0\.1:\d+/[^"\s]+""").findAll(playlist).map { it.value }.toList()

    @After
    fun stop() {
        relay.stop()
        site.stop()
    }

    @Test
    fun `every part of a scrambled video comes through the plugin`() {
        val start = relay.open("$home/a/master", true, mapOf("Referer" to "r", "accept-encoding" to "br"), plugin)
        assertTrue(start.endsWith(".m3u8"))

        val (audio, video) = addresses(get(start).second)
        assertTrue(audio.endsWith(".m3u8") && video.endsWith(".m3u8"))

        val (key, first, second) = addresses(get(video).second)
        assertFalse("a key has no ending", key.substringAfterLast('/').contains('.'))
        assertTrue("a part under a made up name", first.endsWith(".ts"))
        assertTrue(second.endsWith(".ts"))
        assertEquals(200 to "first part", get(first, range = "bytes=0-"))

        assertEquals(listOf("/a/master", "/a/low?x=1", "/a/1.jpg"), addressesAsked)
        assertEquals("bytes=0-", asked.last()["range"])
        assertTrue(asked.all { it["referer"] == "r" && it["accept-encoding"] != "br" })
    }

    @Test
    fun `only addresses the app handed out are answered`() {
        val start = relay.open("$home/a/master", true, emptyMap(), plugin)
        val key = start.substringAfter("//").split('/')[1]
        assertEquals(404, get(start.replace(key, "guess")).first)
        assertEquals(404, get(start.substringBefore(key)).first)
        assertTrue(asked.isEmpty())
    }
}
