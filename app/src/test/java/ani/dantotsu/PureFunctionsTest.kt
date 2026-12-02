package ani.dantotsu

import ani.dantotsu.parsers.ShowResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PureFunctionsTest {

    private fun shows(vararg names: String) = names.map { ShowResponse(it, "link/$it", FileUrl("")) }

    @Test
    fun `the closest title comes first whatever its case`() {
        val sorted = shows("Naruto Shippuden", "NARUTO", "Boruto").sortByTitle("naruto")
        assertEquals("NARUTO", sorted.first().name)
        assertEquals(setOf("Naruto Shippuden", "NARUTO", "Boruto"), sorted.map { it.name }.toSet())
    }

    @Test
    fun `equally close titles keep the source's order`() {
        assertEquals(listOf("cat", "bat", "rat"), shows("cat", "bat", "rat").sortByTitle("hat").map { it.name })
    }

    @Test
    fun `titles that share nothing with the search are dropped and at most 25 remain`() {
        assertEquals(
            listOf("One Piece"),
            shows("A title that is nothing like the one searched for", "One Piece").sortByTitle("one piece").map { it.name },
        )
        val many = shows(*Array(40) { "One Piece $it" })
        assertEquals(25, many.sortByTitle("One Piece").size)
        assertTrue(emptyList<ShowResponse>().sortByTitle("x").isEmpty())
    }

    @Test
    fun `sorting a copy leaves the original list alone`() {
        val original = shows("b", "a")
        original.sortByTitle("a")
        assertEquals(listOf("b", "a"), original.map { it.name })
    }

    @Test
    fun `distance counts single edits and does not depend on direction`() {
        assertEquals(0, levenshtein("same", "same"))
        assertEquals(4, levenshtein("", "four"))
        assertEquals(4, levenshtein("four", ""))
        assertEquals(3, levenshtein("kitten", "sitting"))
        assertEquals(levenshtein("kitten", "sitting"), levenshtein("sitting", "kitten"))
    }

    @Test
    fun `youtube links of the usual shapes give the video id`() {
        val id = "dQw4w9WgXcQ"
        listOf(
            "https://youtu.be/$id",
            "https://youtu.be/$id?t=5",
            "https://www.youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?v=$id&t=3",
            "https://www.youtube.com/watch?list=ab&v=$id",
            "https://www.youtube.com/embed/$id",
        ).forEach { assertEquals(it, id, getYoutubeId(it)) }
    }

    @Test
    fun `links that are not one video give no id`() {
        listOf("", "https://anilist.co/anime/1", "https://www.youtube.com/", "https://www.youtube.com/playlist?list=PL0123456789abc")
            .forEach { assertEquals(it, "", getYoutubeId(it)) }
    }

    @Test
    fun `AniList's stand-in portraits are recognised, real ones are not`() {
        val cdn = "https://s4.anilist.co/file/anilistcdn"
        assertTrue(isAnilistDefaultPersonImage("$cdn/character/large/default.jpg"))
        assertTrue(isAnilistDefaultPersonImage("$cdn/staff/medium/default.jpg?1"))
        assertFalse(isAnilistDefaultPersonImage("$cdn/character/large/b1-abc.png"))
        assertFalse(isAnilistDefaultPersonImage("https://example.org/default.jpg"))
        assertFalse(isAnilistDefaultPersonImage(null))
        assertFalse(isAnilistDefaultPersonImage(" "))
    }

    @Test
    fun `text between two markers, or nothing when either is missing`() {
        assertEquals("b", "a[b]c".findBetween("[", "]"))
        assertNull("a[b".findBetween("[", "]"))
        assertNull("ab]".findBetween("[", "]"))
        assertNull("a[]".findBetween("[", "]"))
    }
}
