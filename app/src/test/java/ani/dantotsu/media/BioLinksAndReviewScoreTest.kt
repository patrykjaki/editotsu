package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BioLinksAndReviewScoreTest {

    @Test
    fun leadingLinkLineBecomesPills() {
        val body = "[Twitter](https://x.example/a) | [Instagram](https://ig.example/a)\n\nChica Umino is a pen name."
        val (pills, rest) = AnilistBioParser.extractLeadingLinks(body)
        assertEquals(listOf("Twitter", "Instagram"), pills.map { it.label })
        assertEquals("https://ig.example/a", pills[1].url)
        assertEquals("Chica Umino is a pen name.", rest)
    }

    @Test
    fun proseWithLinksIsLeftAlone() {
        val body = "She drew [Honey and Clover](https://anilist.co/manga/1) in 2000.\n\nMore."
        val (pills, rest) = AnilistBioParser.extractLeadingLinks(body)
        assertTrue(pills.isEmpty())
        assertEquals(body, rest)
    }

    @Test
    fun linkOnlyBodyLeavesNoProse() {
        val (pills, rest) = AnilistBioParser.extractLeadingLinks("[Website](https://a.example)")
        assertEquals(1, pills.size)
        assertEquals("", rest)
    }

    @Test
    fun reviewScoreDropsTrailingZero() {
        assertEquals("10", formatReviewScore(100))
        assertEquals("8.5", formatReviewScore(85))
        assertEquals("0", formatReviewScore(0))
    }
}
