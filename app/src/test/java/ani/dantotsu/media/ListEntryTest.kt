package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListEntryTest {
    @Test
    fun `a cleared copy has no progress and leaves the original alone`() {
        val theirs = Media(
            id = 1, name = "A", nameRomaji = "A", userPreferredName = "A", isAdult = false,
            userStatus = "CURRENT", userProgress = 3, userScore = 80, userListId = 9,
        )
        val shown = theirs.copy().apply { clearListEntry() }
        assertNull(shown.userStatus)
        assertNull(shown.userProgress)
        assertNull(shown.userListId)
        assertEquals(0, shown.userScore)
        assertEquals("CURRENT", theirs.userStatus)
        assertEquals(3, theirs.userProgress)
    }
}
