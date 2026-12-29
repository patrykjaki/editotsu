package ani.dantotsu.parsers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Updating an extension moves it in the list while a title is open. */
class SourceListsTest {
    private var names = listOf("A", "B", "Local", "Downloaded")
    private val lists = SourceLists<List<String>> { names }

    @Test
    fun `a list stays with its source when the positions change`() {
        lists[lists.start(0)] = listOf("episode of A")
        names = listOf("B", "A", "Local", "Downloaded")
        assertFalse(0 in lists)
        assertEquals(listOf("episode of A"), lists[1])
        assertEquals(1, lists.follow(0))
        assertEquals(1, lists.follow(1))
    }

    @Test
    fun `a load that ends after the change is kept for the source it began with`() {
        val key = lists.start(0)
        names = listOf("B", "A", "Local", "Downloaded")
        lists[key] = listOf("episode of A")
        assertEquals(null, lists[0])
        assertTrue(1 in lists)
    }

    @Test
    fun `another choice and a source that is gone are left alone`() {
        lists.start(0)
        assertEquals(1, lists.follow(1))
        names = listOf("B", "Local", "Downloaded")
        assertEquals(0, lists.follow(0))
    }

    @Test
    fun `two sources of one name do not share a list`() {
        names = listOf("A", "A")
        lists[lists.start(0)] = listOf("first")
        assertFalse(1 in lists)
        lists.remove(0)
        assertFalse(0 in lists)
    }
}
