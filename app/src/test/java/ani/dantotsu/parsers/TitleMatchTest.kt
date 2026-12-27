package ani.dantotsu.parsers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatchTest {
    @Test
    fun `exact title ignoring case scores 100`() {
        assertEquals(100, titleMatchScore("Attack on Titan", "attack on titan "))
    }

    @Test
    fun `word order does not matter`() {
        assertEquals(100, titleMatchScore("Kimetsu no Yaiba Demon Slayer", "Demon Slayer Kimetsu no Yaiba"))
    }

    @Test
    fun `a later season does not score as the exact title`() {
        val exact = titleMatchScore("Attack on Titan", "Attack on Titan")
        val season2 = titleMatchScore("Attack on Titan Season 2", "Attack on Titan")
        assertTrue("season 2 scored $season2", season2 < 85)
        assertTrue(exact > season2)
    }

    @Test
    fun `exact title sorts ahead of its sequel`() {
        val results = listOf("Attack on Titan Season 2", "Attack on Titan", "Attack on Titan: Junior High")
        assertEquals("Attack on Titan", results.maxBy { titleMatchScore(it, "Attack on Titan") })
    }

    @Test
    fun `a longer word is another title`() {
        val results = listOf("Berserking", "Berserk Gaiden", "Tensei Berserker")
        assertEquals("Berserk Gaiden", results.maxBy { titleMatchScore(it, "Berserk") })
    }

    @Test
    fun `one letter more is only a spelling`() {
        assertTrue(titleMatchScore("Haikyuu!!", "Haikyu!!") > 85)
    }

    @Test
    fun `a first season listed by its short name is not mistaken for an arc, and arcs keep theirs`() {
        val listed = listOf(
            "Demon Slayer the Movie: Mugen Train", "Demon Slayer: Infinity Castle", "Demon Slayer",
            "Demon Slayer: Hashira Training Arc", "Demon Slayer: Swordsmith Village Arc",
            "Demon Slayer: Mugen Train Arc", "Demon Slayer: Entertainment District Arc",
        )
        mapOf(
            "Demon Slayer: Kimetsu no Yaiba" to "Demon Slayer",
            "Demon Slayer: Kimetsu no Yaiba Mugen Train Arc" to "Demon Slayer: Mugen Train Arc",
            "Demon Slayer: Kimetsu no Yaiba Entertainment District Arc" to "Demon Slayer: Entertainment District Arc",
            "Demon Slayer: Kimetsu no Yaiba Swordsmith Village Arc" to "Demon Slayer: Swordsmith Village Arc",
            "Demon Slayer: Kimetsu no Yaiba Hashira Training Arc" to "Demon Slayer: Hashira Training Arc",
            "Demon Slayer: Kimetsu no Yaiba Infinity Castle" to "Demon Slayer: Infinity Castle",
            "Demon Slayer -Kimetsu no Yaiba- The Movie: Mugen Train" to "Demon Slayer the Movie: Mugen Train",
        ).forEach { (title, expected) ->
            assertEquals(title, expected, listed.maxBy { titleMatchScore(it, title) })
        }
    }

    @Test
    fun `a shared season alone is not the same show`() {
        val titles = listOf("OSHI NO KO Season 3", "[Oshi no Ko] 3rd Season", "[MOJA GWIAZDA] Sezon 3")
        val listed = listOf("My Star Season 3", "Kirby 3D", "Stitch: Season 3", "My Star: Season 2")
        assertEquals("My Star Season 3", sameShowOrFirst("RIN-NE 3rd Season", listed, titles))
        assertEquals("another season is no better", "RIN-NE 3rd Season", sameShowOrFirst("RIN-NE 3rd Season", listed.reversed(), titles))
        assertEquals("[Oshi no Ko] 3rd Season", sameShowOrFirst("[Oshi no Ko] 3rd Season", listed, titles))
    }

    @Test
    fun `short, translated and longer names of the same show are kept`() {
        mapOf(
            "Bleach" to "Bleach: Thousand-Year Blood War",
            "Ataque a los Titanes" to "Attack on Titan",
            "Haikyuu!! 3rd Season" to "Haikyu!! 3rd Season",
            "Re:ZERO -Starting Life in Another World- Season 3" to "Re:Zero Season 3",
        ).forEach { (closest, title) ->
            assertEquals(closest, sameShowOrFirst(closest, listOf("Something Else"), listOf(title)))
        }
    }

    @Test
    fun `a short name alone still sends the search on to the other titles`() {
        assertTrue(titleMatchScore("Bleach", "Bleach: Thousand-Year Blood War") < 80)
    }

    @Test
    fun `a local folder is found by any of the title's names`() {
        val names = listOf("Frieren: Beyond Journey's End", "Sousou no Frieren", "Frieren at the Funeral")
        assertEquals("Sousou no Frieren", folderNamedLike(names, listOf("One Piece", "Sousou no Frieren")))
        assertEquals("frieren beyond journeys end", folderNamedLike(names, listOf("frieren beyond journeys end", "Sousou no Frieren")))
        assertNull(folderNamedLike(names, listOf("One Piece", "Frieren", "")))
    }

    @Test
    fun `another season's folder is not taken`() {
        assertNull(folderNamedLike(listOf("Oshi no Ko"), listOf("Oshi no Ko 2")))
        assertNull(folderNamedLike(listOf("Oshi no Ko 2"), listOf("Oshi no Ko")))
    }
}
