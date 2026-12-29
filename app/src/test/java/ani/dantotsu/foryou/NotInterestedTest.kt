package ani.dantotsu.foryou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotInterestedTest {
    private fun title(id: Int) = NotInterestedTitle(id, "Title \"$id\"", isAnime = id % 2 == 0, addedSec = 1_790_000_000L + id)

    @Test
    fun `what is saved comes back the same, newest first`() {
        val saved = NotInterested().plus(title(1)).plus(title(2)).plus(title(1))
        assertEquals(listOf(1, 2), saved.titles.map { it.id })
        assertTrue("\"version\":1" in saved.encode())
        assertEquals(saved.titles, NotInterested.decode(saved.encode()).titles)
    }

    @Test
    fun `undo leaves nothing behind`() {
        val before = NotInterested().plus(title(1))
        assertEquals(before.titles, before.plus(title(2)).minus(setOf(2)).titles)
    }

    @Test
    fun `nothing saved, broken text and a later version are survived`() {
        assertTrue(NotInterested.decode(null).titles.isEmpty())
        assertTrue(NotInterested.decode("").titles.isEmpty())
        assertTrue(NotInterested.decode("{\"version\":1,\"titles\":[{").titles.isEmpty())
        assertTrue(NotInterested.decode("[]").titles.isEmpty())
        val later = """{"version":9,"new":true,"titles":[{"id":5,"title":"A","isAnime":true,"addedSec":3,"why":"x"}]}"""
        assertEquals(setOf(5), NotInterested.decode(later).ids)
    }

    @Test
    fun `it does not grow without end`() {
        val many = (1..NotInterested.LIMIT + 5).fold(NotInterested()) { all, id -> all.plus(title(id)) }
        assertEquals(NotInterested.LIMIT, many.titles.size)
        assertTrue(NotInterested.LIMIT + 5 in many.ids)
    }

    @Test
    fun `AniList is asked once a day, sooner after finishing something or on a pull`() {
        val minute = 60_000L
        val hour = 60 * minute
        fun due(age: Long?, changed: Boolean = false, pulled: Boolean = false) = RefreshRule.isDue(age, changed, pulled)
        assertTrue(due(null))
        assertTrue(due(-1))
        assertFalse(due(23 * hour))
        assertTrue(due(25 * hour))
        assertFalse(due(2 * minute, changed = true, pulled = true))
        assertTrue(due(6 * minute, changed = true))
        assertFalse(due(30 * minute, pulled = true))
        assertTrue(due(2 * hour, pulled = true))
    }
}
