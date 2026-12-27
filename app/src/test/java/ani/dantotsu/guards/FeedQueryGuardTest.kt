package ani.dantotsu.guards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FeedQueryGuardTest {
    /** With every reply and like of every post, a popular profile's page was 7.7 MB and never loaded. */
    @Test
    fun `lists of activities do not carry their likes and replies`() {
        val lists = File("src/main/java/ani/dantotsu/connections/anilist/AnilistQueries.kt").readLines()
            .filter { "activities(" in it && "sort:ID_DESC" in it }
        assertEquals(3, lists.size)
        lists.forEach {
            assertFalse(it, it.contains("likes{"))
            assertFalse(it, it.contains("replies{"))
        }
    }

    /** All 2,310 followers of one profile meant 47 requests before the first name; AniList allows 30 a minute. */
    @Test
    fun `long lists show their first part before asking for the rest`() {
        val queries = File("src/main/java/ani/dantotsu/connections/anilist/AnilistQueries.kt").readText()
        val follow = queries.substringAfter("fun userFollowPage(").substringBefore("suspend fun")
        assertFalse(follow, "while" in follow)
        val studio = queries.substringAfter("fun getStudioDetails(").substringBefore("suspend fun")
        assertTrue(studio.indexOf("onMostPopular(studio") in 1 until studio.indexOf("delay("))
    }
}
