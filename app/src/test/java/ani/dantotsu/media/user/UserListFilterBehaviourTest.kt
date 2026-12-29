package ani.dantotsu.media.user

import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.media.Media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserListFilterBehaviourTest {

    private fun media(
        id: Int,
        name: String = "Title $id",
        english: String? = name,
        romaji: String = name,
        synonyms: List<String> = emptyList(),
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        format: String? = null,
        status: String? = null,
        date: FuzzyDate? = null,
        userScore: Int = 0,
        meanScore: Int? = null,
        updatedAt: Long? = null,
    ) = Media(
        id = id,
        name = english,
        nameRomaji = romaji,
        userPreferredName = name,
        isAdult = false,
        synonyms = ArrayList(synonyms),
        genres = ArrayList(genres),
        tags = ArrayList(tags),
        format = format,
        status = status,
        startDate = date,
        userScore = userScore,
        meanScore = meanScore,
        userUpdatedAt = updatedAt,
    )

    private fun ids(items: List<Media>, filter: UserListFilter, rescue: Boolean = false) =
        UserListFilterPolicy.apply(mapOf("All" to items), filter, rescue, adultEnabled = false)
            .getValue("All").map { it.id }

    @Test
    fun `a title is found by any of its names, whatever the case or stray spaces`() {
        val items = listOf(
            media(1, name = "進撃の巨人", english = "Attack on Titan", romaji = "Shingeki no Kyojin", synonyms = listOf("AoT")),
            media(2, name = "Bleach"),
        )
        listOf("attack", "SHINGEKI", "進撃", "aot", "  titan ").forEach { query ->
            assertEquals(query, listOf(1), ids(items, UserListFilter(query = query)))
        }
        assertTrue(ids(items, UserListFilter(query = "naruto")).isEmpty())
    }

    @Test
    fun `a title without an english name is still searchable`() {
        assertEquals(listOf(1), ids(listOf(media(1, name = "Mushishi", english = null)), UserListFilter(query = "mushi")))
    }

    @Test
    fun `spaces alone are not a search`() {
        val filter = UserListFilter(query = "   ")
        assertEquals(listOf(1, 2), ids(listOf(media(1), media(2)), filter))
        assertFalse(UserListFilterPolicy.hasAnyFilter(filter, rescue = false, adultEnabled = false))
    }

    @Test
    fun `several included genres must all be there, one excluded genre is enough to hide`() {
        val items = listOf(
            media(1, genres = listOf("Action", "Comedy")),
            media(2, genres = listOf("Action")),
            media(3, genres = listOf("Action", "Comedy", "Horror")),
        )
        assertEquals(
            listOf(1),
            ids(items, UserListFilter(genres = mutableListOf("action", "comedy"), excludedGenres = mutableListOf("horror", "Drama"))),
        )
    }

    @Test
    fun `excluded tags hide nothing in rescue mode`() {
        val items = listOf(media(1, tags = listOf("Gore")))
        val filter = UserListFilter(excludedTags = mutableListOf("Gore"))
        assertTrue(ids(items, filter).isEmpty())
        assertEquals(listOf(1), ids(items, filter, rescue = true))
    }

    @Test
    fun `format and status match however the service writes them`() {
        val items = listOf(media(1, format = "TV_SHORT", status = "NOT_YET_RELEASED"), media(2))
        assertEquals(listOf(1), ids(items, UserListFilter(format = "TV SHORT", status = "NOT YET RELEASED")))
    }

    @Test
    fun `a title with no start date is left out once a year is chosen`() {
        val items = listOf(media(1), media(2, date = FuzzyDate(year = 2020)), media(3, date = FuzzyDate(year = 2021)))
        assertEquals(listOf(2), ids(items, UserListFilter(year = 2020)))
    }

    @Test
    fun `filtering and sorting leave the loaded lists as they were`() {
        val loaded = arrayListOf(media(1, name = "b"), media(2, name = "a"))
        ids(loaded, UserListFilter(sort = ListSort.TITLE))
        ids(loaded, UserListFilter(query = "a"))
        assertEquals(listOf(1, 2), loaded.map { it.id })
    }

    @Test
    fun `no filter keeps every list in its tab order, empty ones too`() {
        val lists = linkedMapOf("Watching" to listOf(media(1)), "Paused" to emptyList<Media>(), "Completed" to listOf(media(2)))
        val out = UserListFilterPolicy.apply(lists, UserListFilter(), rescue = false, adultEnabled = false)
        assertEquals(lists.mapValues { (_, v) -> v.map { it.id } }, out.mapValues { (_, v) -> v.map { it.id } })
        assertEquals(lists.keys.toList(), out.keys.toList())
    }

    @Test
    fun `unscored titles come last by score, equal scores by mean and then by name`() {
        val items = listOf(
            media(1, name = "Unscored", meanScore = 99),
            media(2, name = "b", userScore = 70, meanScore = 80),
            media(3, name = "A", userScore = 70, meanScore = 80),
            media(4, name = "No mean", userScore = 70),
            media(5, name = "Top", userScore = 90),
        )
        assertEquals(listOf(5, 3, 2, 4, 1), ids(items, UserListFilter(sort = ListSort.SCORE)))
    }

    @Test
    fun `release order looks at month and day and puts unknown dates last`() {
        val items = listOf(
            media(1, name = "Unknown b", date = FuzzyDate()),
            media(2, name = "Unknown a"),
            media(3, date = FuzzyDate(2024, 1, 20)),
            media(4, date = FuzzyDate(2024, 10, 2)),
            media(5, date = FuzzyDate(2024, 10, 11)),
            media(6, date = FuzzyDate(2023, 12, 31)),
        )
        assertEquals(listOf(5, 4, 3, 6, 2, 1), ids(items, UserListFilter(sort = ListSort.RELEASE)))
    }

    @Test
    fun `titles never updated come last by name`() {
        val items = listOf(media(1, name = "b"), media(2, name = "A"), media(3, updatedAt = 5L), media(4, updatedAt = 9L))
        assertEquals(listOf(4, 3, 2, 1), ids(items, UserListFilter(sort = ListSort.UPDATED)))
    }

    @Test
    fun `lists without format or status data still offer the usual options`() {
        val lists = mapOf("All" to listOf(media(1)))
        assertEquals(listOf("TV", "MOVIE"), UserListFilterPolicy.availableFormats(lists, listOf("TV", "MOVIE")))
        assertEquals(listOf("FINISHED"), UserListFilterPolicy.availableStatuses(lists, listOf("FINISHED")))
        assertEquals(listOf("TV"), UserListFilterPolicy.availableFormats(emptyMap(), listOf("TV")))
    }

    @Test
    fun `clearing the filters brings every title back and keeps sort and search`() {
        val items = listOf(media(1, name = "Mob", genres = listOf("Action")), media(2, name = "Mob II"))
        val filter = UserListFilter(
            query = "mob", sort = ListSort.TITLE, genres = mutableListOf("Drama"), excludedGenres = mutableListOf("Action"),
            tags = mutableListOf("x"), excludedTags = mutableListOf("y"), format = "TV", status = "FINISHED", year = 2000, adultOnly = true,
        )
        assertTrue(ids(items, filter).isEmpty())
        filter.clearFilters()
        assertEquals(0, UserListFilterPolicy.activeCount(filter, rescue = false, adultEnabled = true))
        assertEquals(listOf(1, 2), ids(items, filter))
        assertEquals("mob", filter.query)
        assertEquals(ListSort.TITLE, filter.sort)
    }

    @Test
    fun `an unknown saved sort falls back to the list's own order`() {
        assertEquals(ListSort.DEFAULT, ListSort.fromPref("popularity"))
        ListSort.entries.forEach { assertEquals(it, ListSort.fromPref(it.prefKey)) }
    }

    @Test
    fun `a list with its own sort leaves the others on the shared one`() {
        val items = listOf(media(1, name = "B", userScore = 90), media(2, name = "A", userScore = 50))
        val filter = UserListFilter(sort = ListSort.SCORE)
        filter.listSorts["Planning"] = ListSort.TITLE
        filter.clearFilters(keepQuery = false)
        val sorted = UserListFilterPolicy.apply(
            mapOf("Watching" to items, "Planning" to items), filter, rescue = false, adultEnabled = false,
        ).mapValues { (_, list) -> list.map { it.id } }
        assertEquals(listOf(1, 2), sorted["Watching"])
        assertEquals(listOf(2, 1), sorted["Planning"])
        assertEquals(ListSort.SCORE, filter.sortOf(null))
    }

    @Test
    fun `saved list sorts survive any list name`() {
        val sorts = mapOf("Watching" to ListSort.TITLE, "a|b" to ListSort.UPDATED, "All" to ListSort.DEFAULT)
        assertEquals(sorts, ListSort.decode(ListSort.encode(sorts)))
        assertTrue(ListSort.decode(setOf("broken")).isEmpty())
    }
}
