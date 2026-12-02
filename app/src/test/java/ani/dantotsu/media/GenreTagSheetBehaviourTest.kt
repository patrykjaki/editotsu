package ani.dantotsu.media

import ani.dantotsu.media.GenreTagGroups.Entry
import ani.dantotsu.media.GenreTagGroups.Group
import ani.dantotsu.media.GenreTagGroups.Kind
import ani.dantotsu.media.GenreTagGroups.Mark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a user sees and gets from the genres & tags sheet, beyond GenreTagGroupsTest. */
class GenreTagSheetBehaviourTest {

    private fun tagGroup(count: Int, title: String = "Theme / Other") =
        Group(title, List(count) { Entry("Tag ${it + 1}", Kind.TAG) })

    private fun names(groups: List<Group>) = groups.map { g -> g.title to g.entries.map { it.name } }

    @Test
    fun `a closed category never hides a tag the user marked`() {
        val group = tagGroup(30)
        val marked = group.entries.takeLast(12).toSet()

        val shown = GenreTagGroups.preview(group) { it in marked }

        assertTrue(shown.containsAll(marked))
        assertEquals("nothing is listed twice", shown.distinct(), shown)
    }

    @Test
    fun `a category opens on its own only when folding would hide at most two tags`() {
        assertEquals(10, GenreTagGroups.preview(tagGroup(10)) { false }.size)
        assertEquals(8, GenreTagGroups.preview(tagGroup(11)) { false }.size)
    }

    @Test
    fun `genres are never folded, however many there are`() {
        val genres = Group("Genres", List(40) { Entry("Genre $it", Kind.GENRE) })
        assertEquals(genres.entries, GenreTagGroups.preview(genres) { false })
    }

    @Test
    fun `marking a name twice keeps it once and leaves the other names alone`() {
        val inc = mutableListOf("Comedy")
        val exc = mutableListOf("Horror")

        repeat(2) { GenreTagGroups.set("Action", Mark.INCLUDE, inc, exc) }

        assertEquals(listOf("Comedy", "Action"), inc)
        assertEquals(listOf("Horror"), exc)
    }

    @Test
    fun `clearing a name that was never marked changes nothing`() {
        val inc = mutableListOf("Comedy")
        val exc = mutableListOf("Horror")

        GenreTagGroups.set("Action", Mark.NONE, inc, exc)

        assertEquals(listOf("Comedy"), inc)
        assertEquals(listOf("Horror"), exc)
    }

    @Test
    fun `a genre and a tag with the same name are marked and counted apart`() {
        val genres = Group("Genres", listOf(Entry("Mecha", Kind.GENRE)))
        val tags = Group("Theme", listOf(Entry("Mecha", Kind.TAG)))
        val none = emptyList<String>()

        assertEquals(1, GenreTagGroups.selectedCountInGroup(genres, listOf("Mecha"), none, none, none))
        assertEquals(0, GenreTagGroups.selectedCountInGroup(tags, listOf("Mecha"), none, none, none))
        assertEquals(0, GenreTagGroups.selectedCountInGroup(genres, none, none, none, listOf("Mecha")))
        assertEquals(1, GenreTagGroups.selectedCountInGroup(tags, none, none, none, listOf("Mecha")))

        val found = GenreTagGroups.search(listOf(genres, tags), "mecha").single().entries
        assertEquals("both can be picked from the search", setOf(Kind.GENRE, Kind.TAG), found.map { it.kind }.toSet())
    }

    @Test
    fun `a selection from another category does not add to this one's count`() {
        val none = emptyList<String>()
        assertEquals(0, GenreTagGroups.selectedCountInGroup(tagGroup(3), none, none, listOf("Isekai"), listOf("Gore")))
    }

    @Test
    fun `nothing selected means an empty pinned row`() {
        val none = emptyList<String>()
        assertTrue(GenreTagGroups.selected(none, none, none, none).isEmpty())
    }

    @Test
    fun `a tag the list service repeats is shown once`() {
        val groups = GenreTagGroups.groups(
            emptyList(), listOf("Isekai", "Isekai"), mapOf("Isekai" to "Theme-Fantasy"), "Genres", "Tags",
        )
        assertEquals(listOf("Theme / Fantasy" to listOf("Isekai")), names(groups))
    }

    @Test
    fun `a tag whose category is blank is still listed`() {
        val groups = GenreTagGroups.groups(
            emptyList(), listOf("Dragons", "Elf"), mapOf("Dragons" to "", "Elf" to " - "), "Genres", "Tags",
        )
        assertEquals(listOf("Tags" to listOf("Dragons", "Elf")), names(groups))
    }

    @Test
    fun `no genres and no tags show no empty sections`() {
        assertTrue(GenreTagGroups.groups(emptyList(), emptyList(), emptyMap(), "Genres", "Tags").isEmpty())
    }

    @Test
    fun `letter case does not decide the order`() {
        val groups = GenreTagGroups.groups(
            genres = listOf("romance", "Action", "Comedy"),
            tags = listOf("x", "y"),
            categories = mapOf("x" to "theme", "y" to "Cast"),
            genresTitle = "Genres",
            otherTitle = "Tags",
        )
        assertEquals(listOf("Action", "Comedy", "romance"), groups.first().entries.map { it.name })
        assertEquals(listOf("Genres", "Cast", "theme"), groups.map { it.title })
    }

    @Test
    fun `a category without a sub-category is its own section`() {
        assertEquals("Demographic", GenreTagGroups.categoryTitle("Demographic"))
        assertEquals("Demographic", tagGroup(1, "Demographic").section)
        assertEquals("Theme", tagGroup(1, "Theme / Game / Sport").section)
        assertFalse(tagGroup(1).isGenres)
    }

    @Test
    fun `searching a category name offers all its tags and lists each result once`() {
        val groups = GenreTagGroups.groups(
            genres = listOf("Sports"),
            tags = listOf("Tennis", "E-Sports", "Boxing", "Isekai"),
            categories = mapOf(
                "Tennis" to "Theme-Sport", "E-Sports" to "Theme-Sport",
                "Boxing" to "Theme-Sport", "Isekai" to "Theme-Fantasy",
            ),
            genresTitle = "Genres",
            otherTitle = "Tags",
        )

        assertEquals(
            listOf("" to listOf("Sports", "E-Sports"), "Theme / Sport" to listOf("Boxing", "Tennis")),
            names(GenreTagGroups.search(groups, "SPORT")),
        )
    }

    @Test
    fun `a search may contain characters that mean something to a regex`() {
        val groups = listOf(Group("Tags", listOf(Entry("Seinen (adult)", Kind.TAG), Entry("Elf", Kind.TAG))))
        assertEquals(listOf("" to listOf("Seinen (adult)")), names(GenreTagGroups.search(groups, "(a")))
        assertTrue(GenreTagGroups.search(groups, ".*").isEmpty())
    }

    @Test
    fun `one unreadable saved category does not lose the others`() {
        val stored = GenreTagGroups.encodeCategories(mapOf("Isekai" to "Theme-Fantasy")) + "no separator"
        assertEquals(mapOf("Isekai" to "Theme-Fantasy"), GenreTagGroups.decodeCategories(stored))
    }
}
