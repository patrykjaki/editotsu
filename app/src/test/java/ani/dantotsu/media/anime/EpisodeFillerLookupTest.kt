package ani.dantotsu.media.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeFillerLookupTest {

    @Test
    fun getEpisodeMatchesPaddedFloatAndPrefixedNumbers() {
        val jikanMap = mapOf(
            "9" to Episode(number = "9", filler = true),
            "10.5" to Episode(number = "10.5", filler = true),
        )

        assertTrue(jikanMap.getEpisode("9")!!.filler)
        assertTrue(jikanMap.getEpisode("09")!!.filler)
        assertTrue(jikanMap.getEpisode("009")!!.filler)
        assertTrue(jikanMap.getEpisode("9.0")!!.filler)
        assertTrue(jikanMap.getEpisode("Episode 9")!!.filler)
        assertTrue(jikanMap.getEpisode("10.5")!!.filler)
        assertNull(jikanMap.getEpisode("11"))
    }

    @Test
    fun normalizeEpisodeLookupKeyHandlesCommonFormats() {
        assertEquals("1", normalizeEpisodeLookupKey("01"))
        assertEquals("12", normalizeEpisodeLookupKey("12.0"))
        assertEquals("12.5", normalizeEpisodeLookupKey("12.5"))
        assertEquals("291", normalizeEpisodeLookupKey("Episode 291"))
        assertNull(normalizeEpisodeLookupKey("   "))
    }
}
