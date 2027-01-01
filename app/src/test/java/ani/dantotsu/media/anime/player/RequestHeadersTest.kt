package ani.dantotsu.media.anime.player

import org.junit.Assert.assertEquals
import org.junit.Test

class RequestHeadersTest {
    private val app = mapOf("User-Agent" to "app", "Accept" to "*/*")

    @Test
    fun `a source's user agent wins in any spelling`() {
        val headers = headersFor(mapOf("user-agent" to "source", "referer" to "here"), app)
        assertEquals(mapOf("Accept" to "*/*", "user-agent" to "source", "referer" to "here"), headers)
        assertEquals("source", MpvNetworkOptions.extractUserAgent(headers))
    }

    @Test
    fun `without one the app's is sent`() {
        assertEquals("app", MpvNetworkOptions.extractUserAgent(headersFor(mapOf("referer" to "here"), app)))
    }
}
