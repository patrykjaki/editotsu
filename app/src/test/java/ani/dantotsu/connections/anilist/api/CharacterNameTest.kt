package ani.dantotsu.connections.anilist.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class CharacterNameTest {
    private fun name(full: String?, preferred: String?) =
        CharacterName(null, null, null, full, null, null, null, preferred)

    @Test
    fun `the name in the user's language comes first, the full one fills in`() {
        assertEquals("牧瀬紅莉栖", name("Kurisu Makise", "牧瀬紅莉栖").shown)
        assertEquals("Kurisu Makise", name("Kurisu Makise", " ").shown)
        assertNull(name(null, null).shown)
    }

    @Test
    fun `lists and the character's page read the same name`() {
        val queries = File("src/main/java/ani/dantotsu/connections/anilist/AnilistQueries.kt").readText()
        assertFalse("name?.full" in queries)
    }
}
