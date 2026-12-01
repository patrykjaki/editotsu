package ani.dantotsu.media

import ani.dantotsu.media.GenreTagGroups.Entry
import ani.dantotsu.media.GenreTagGroups.Kind
import ani.dantotsu.media.GenreTagGroups.Mark
import ani.dantotsu.media.GenreTagGroups.SelectedEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreTagGroupsTest {

    @Test
    fun `a tap sets the mode, the same tap clears it, the other mode switches it`() {
        assertEquals(Mark.INCLUDE, Mark.NONE.tapped(Mark.INCLUDE))
        assertEquals(Mark.NONE, Mark.INCLUDE.tapped(Mark.INCLUDE))
        assertEquals(Mark.EXCLUDE, Mark.INCLUDE.tapped(Mark.EXCLUDE))
        assertEquals(Mark.INCLUDE, Mark.EXCLUDE.tapped(Mark.INCLUDE))
    }

    @Test
    fun `a name sits in at most one list`() {
        val inc = mutableListOf("Action")
        val exc = mutableListOf<String>()
        GenreTagGroups.set("Action", Mark.EXCLUDE, inc, exc)
        assertEquals(emptyList<String>(), inc)
        assertEquals(listOf("Action"), exc)
        assertEquals(Mark.EXCLUDE, GenreTagGroups.markOf("Action", inc, exc))
        GenreTagGroups.set("Action", Mark.NONE, inc, exc)
        assertEquals(emptyList<String>(), inc + exc)
        assertEquals(Mark.NONE, GenreTagGroups.markOf("Action", inc, exc))
    }

    @Test
    fun `genres first, then categories in order, unknown tags last`() {
        val groups = GenreTagGroups.groups(
            genres = listOf("Romance", "Action"),
            tags = listOf("Time Travel", "Female Protagonist", "Isekai", "Mystery Tag"),
            categories = mapOf(
                "Time Travel" to "Theme-Fantasy",
                "Isekai" to "Theme-Fantasy",
                "Female Protagonist" to "Cast-Main Cast",
            ),
            genresTitle = "Genres",
            otherTitle = "Tags",
        )
        assertEquals(listOf("Genres", "Cast / Main Cast", "Theme / Fantasy", "Tags"), groups.map { it.title })
        assertEquals(listOf("Action", "Romance"), groups[0].entries.map { it.name })
        assertEquals(Kind.GENRE, groups[0].entries[0].kind)
        assertEquals(listOf("Isekai", "Time Travel"), groups[2].entries.map { it.name })
        assertEquals(Kind.TAG, groups[2].entries[0].kind)
        assertEquals(listOf("Mystery Tag"), groups[3].entries.map { it.name })
    }

    @Test
    fun `no categories yet puts every tag under one group`() {
        val groups = GenreTagGroups.groups(listOf("Action"), listOf("b", "A"), emptyMap(), "Genres", "Tags")
        assertEquals(listOf("Genres", "Tags"), groups.map { it.title })
        assertEquals(listOf("A", "b"), groups[1].entries.map { it.name })
    }

    @Test
    fun `search finds names, those that start with it first, then matching categories`() {
        val groups = GenreTagGroups.groups(
            listOf("Action", "Comedy"), listOf("Time Travel", "Travel", "Swordplay"),
            mapOf("Time Travel" to "Theme-Fantasy", "Travel" to "Setting-Scene", "Swordplay" to "Theme-Action"),
            "Genres", "Tags",
        )
        assertEquals(listOf("Travel", "Time Travel"), GenreTagGroups.search(groups, " travel ").single().entries.map { it.name })
        // the genre matches by name, "Theme / Action" by its title
        assertEquals(
            listOf("" to listOf("Action"), "Theme / Action" to listOf("Swordplay")),
            GenreTagGroups.search(groups, "action").map { g -> g.title to g.entries.map { it.name } },
        )
        assertEquals(emptyList<GenreTagGroups.Group>(), GenreTagGroups.search(groups, "  "))
        assertEquals(emptyList<GenreTagGroups.Group>(), GenreTagGroups.search(groups, "zzz"))
    }

    @Test
    fun `chip summary`() {
        assertNull(GenreTagGroups.summary(emptyList(), emptyList()))
        assertEquals("Action", GenreTagGroups.summary(listOf("Action"), emptyList()))
        assertEquals("Action +2", GenreTagGroups.summary(listOf("Action", "Isekai"), listOf("Romance")))
        assertEquals("\u2212Romance", GenreTagGroups.summary(emptyList(), listOf("Romance")))
        assertEquals("\u2212Romance +1", GenreTagGroups.summary(emptyList(), listOf("Romance", "Gore")))
    }

    @Test
    fun `categories survive the preference round trip`() {
        val map = mapOf("Isekai" to "Theme-Fantasy", "Female Protagonist" to "Cast-Main Cast")
        assertEquals(map, GenreTagGroups.decodeCategories(GenreTagGroups.encodeCategories(map)))
        assertEquals(emptyMap<String, String>(), GenreTagGroups.decodeCategories(setOf("broken", "\tx", "y\t")))
    }

    @Test
    fun `a closed category shows its marked tags and then the first few`() {
        val tags = ('a'..'t').map { "Tag $it" }
        val groups = GenreTagGroups.groups(tags, tags, tags.associateWith { "Theme-Other" }, "Genres", "Tags")
        assertEquals("Theme", groups[1].section)
        assertEquals(tags, GenreTagGroups.preview(groups[0]) { false }.map { it.name })

        assertEquals(tags.take(8), GenreTagGroups.preview(groups[1]) { false }.map { it.name })
        assertEquals(
            listOf("Tag t") + tags.take(7),
            GenreTagGroups.preview(groups[1]) { it.name == "Tag t" }.map { it.name },
        )
        // nothing worth folding
        val short = GenreTagGroups.Group("Theme / Short", groups[1].entries.take(10))
        assertEquals(10, GenreTagGroups.preview(short) { false }.size)
    }

    @Test
    fun `selected lists pinned entries in order and counts selections per group`() {
        val groups = GenreTagGroups.groups(
            genres = listOf("Action", "Comedy"),
            tags = listOf("Isekai", "Swordplay"),
            categories = mapOf("Isekai" to "Theme-Fantasy", "Swordplay" to "Theme-Action"),
            genresTitle = "Genres",
            otherTitle = "Tags",
        )
        val incGenres = listOf("Action")
        val excGenres = listOf("Comedy")
        val incTags = listOf("Isekai")
        val excTags = listOf("Swordplay")

        assertEquals(
            listOf(
                SelectedEntry(Entry("Action", Kind.GENRE), Mark.INCLUDE),
                SelectedEntry(Entry("Comedy", Kind.GENRE), Mark.EXCLUDE),
                SelectedEntry(Entry("Isekai", Kind.TAG), Mark.INCLUDE),
                SelectedEntry(Entry("Swordplay", Kind.TAG), Mark.EXCLUDE),
            ),
            GenreTagGroups.selected(incGenres, excGenres, incTags, excTags),
        )
        assertEquals(2, GenreTagGroups.selectedCountInGroup(groups[0], incGenres, excGenres, incTags, excTags))
        assertEquals(1, GenreTagGroups.selectedCountInGroup(groups[1], incGenres, excGenres, incTags, excTags))
        assertEquals(1, GenreTagGroups.selectedCountInGroup(groups[2], incGenres, excGenres, incTags, excTags))
    }
}
