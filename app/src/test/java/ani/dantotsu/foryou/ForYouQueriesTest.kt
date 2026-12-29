package ani.dantotsu.foryou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForYouQueriesTest {
    /** AniList counts each aliased field at the top of a query as a request. */
    private fun requests(query: String): Int {
        var depth = 0
        return query.count { c ->
            if (c == '{' || c == '(') depth++
            if (c == '}' || c == ')') depth--
            c == '(' && depth == 2
        }
    }

    @Test
    fun `new recommendations cost five requests, another page two`() {
        assertEquals(2, requests(ForYouQueries.taste(7)))
        assertEquals(3, requests(ForYouQueries.candidates(listOf(1, 2, 3))))
        assertEquals(2, requests(ForYouQueries.more(2)))
    }

    @Test
    fun `an empty list asks nothing about titles`() {
        val query = ForYouQueries.candidates(emptyList())
        assertFalse("id_in" in query)
        assertEquals(2, requests(query))
    }

    @Test
    fun `every query closes what it opens`() {
        listOf(ForYouQueries.taste(7), ForYouQueries.more(3), ForYouQueries.candidates(listOf(1)), ForYouQueries.candidates(emptyList())).forEach { q ->
            assertEquals(q.count { it == '{' }, q.count { it == '}' })
            assertEquals(q.count { it == '(' }, q.count { it == ')' })
        }
        assertTrue("page: 3," in ForYouQueries.more(3))
    }
}
