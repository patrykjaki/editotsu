package ani.dantotsu.others

import ani.dantotsu.Mapper
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KitsuLookupTest {

    @Serializable
    data class Body(val id: Int)

    @Test
    fun `a request body of plain maps can be written`() {
        assertEquals("""{"query":"query { a }","variables":{"ids":[1,2],"on":true,"none":null}}""", Mapper.writeValueAsString(mapOf("query" to "query { a }", "variables" to mapOf("ids" to listOf(1, 2), "on" to true, "none" to null))))
        assertEquals("""{"id":3}""", Mapper.writeValueAsString(Body(3)))
    }

    @Test
    fun `the search only counts when it found the show itself`() {
        val found = Kitsu.AnimeAttributes("K-On!", mapOf("en_jp" to "K-On!", "ja_jp" to "けいおん!"), listOf("Keion"))
        assertTrue(found.isCalled(listOf("K-ON!")))
        assertTrue(found.isCalled(listOf("Something", "けいおん！")))
        assertFalse(found.isCalled(listOf("Made Up Band")))
        assertFalse(Kitsu.AnimeAttributes().isCalled(listOf("")))
    }
}
