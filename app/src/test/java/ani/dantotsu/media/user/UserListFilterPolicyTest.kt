package ani.dantotsu.media.user

import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.media.Media
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserListFilterPolicyTest {

    private fun stubMedia(
        id: Int,
        name: String,
        romaji: String = name,
        genres: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        format: String? = "TV",
        status: String? = "FINISHED",
        year: Int? = 2024,
        month: Int? = 1,
        day: Int? = 1,
        userScore: Int = 0,
        meanScore: Int? = null,
        updatedAt: Long? = null,
        isAdult: Boolean = false,
        synonyms: List<String> = emptyList(),
    ) = Media(
        id = id,
        name = name,
        nameRomaji = romaji,
        userPreferredName = name,
        isAdult = isAdult,
        genres = ArrayList(genres),
        tags = ArrayList(tags),
        format = format,
        status = status,
        startDate = year?.let { FuzzyDate(year = it, month = month, day = day) },
        userScore = userScore,
        meanScore = meanScore,
        userUpdatedAt = updatedAt,
        synonyms = ArrayList(synonyms),
    )

    @Test
    fun `composes query, include-exclude genres and tags, format, status, year and adult`() {
        val mob = stubMedia(
            id = 1,
            name = "Mob Psycho 100",
            genres = listOf("Action", "Comedy"),
            tags = listOf("Super Power", "Urban"),
            format = "TV",
            status = "FINISHED",
            year = 2016,
        )
        val movie = stubMedia(
            id = 2,
            name = "Mob Movie",
            genres = listOf("Action", "Comedy"),
            tags = listOf("Super Power", "Isekai"),
            format = "MOVIE",
            status = "FINISHED",
            year = 2016,
        )
        val ongoing = stubMedia(
            id = 3,
            name = "Action Hero",
            genres = listOf("Action"),
            tags = listOf("Super Power"),
            format = "TV",
            status = "RELEASING",
            year = 2025,
            isAdult = true,
        )
        val lists = linkedMapOf(
            "Watching" to listOf(ongoing),
            "Completed" to listOf(mob, movie),
        )

        val filter = UserListFilter(
            query = "mob",
            genres = mutableListOf("Action"),
            excludedTags = mutableListOf("Isekai"),
            format = "TV",
            status = "FINISHED",
            year = 2016,
        )
        val result = UserListFilterPolicy.apply(lists, filter, rescue = false, adultEnabled = true)
        assertEquals(listOf("Watching", "Completed"), result.keys.toList())
        assertTrue("empty status stays in map", result["Watching"]!!.isEmpty())
        assertEquals(listOf(1), result["Completed"]!!.map { it.id })
        assertEquals(5, UserListFilterPolicy.activeCount(filter, rescue = false, adultEnabled = true))
        assertEquals("a sort is not a filter", 0, UserListFilterPolicy.activeCount(UserListFilter(sort = ListSort.SCORE), rescue = false, adultEnabled = true))

        // Rescue mode ignores tags in both count and filtering; adultEnabled=false hides 18+ entries
        val rescueResult = UserListFilterPolicy.apply(
            lists,
            UserListFilter(tags = mutableListOf("NonExistentTag")),
            rescue = true,
            adultEnabled = false,
        )
        assertEquals(0, rescueResult["Watching"]!!.size)
        assertEquals(2, rescueResult["Completed"]!!.size)
        assertEquals(0, UserListFilterPolicy.activeCount(UserListFilter(tags = mutableListOf("Isekai")), rescue = true, adultEnabled = false))

        // Adult filter gates on adultEnabled; 18+ entries are always hidden when adultEnabled=false
        val adultOnly = UserListFilter(adultOnly = true)
        assertEquals(
            listOf(3),
            UserListFilterPolicy.apply(lists, adultOnly, rescue = false, adultEnabled = true)["Watching"]!!.map { it.id },
        )
        val nonAdultDefault = UserListFilterPolicy.apply(lists, UserListFilter(), rescue = false, adultEnabled = false)
        assertTrue("adult entries hidden when 18+ disabled", nonAdultDefault["Watching"]!!.isEmpty())
        assertEquals(2, nonAdultDefault["Completed"]!!.size)
        assertEquals(
            2,
            UserListFilterPolicy.apply(lists, adultOnly, rescue = false, adultEnabled = false)["Completed"]!!.size,
        )
    }

    @Test
    fun `sorts client-side by score, title, release date and updatedAt`() {
        val a = stubMedia(id = 1, name = "Beta", userScore = 80, meanScore = 85, year = 2020, updatedAt = 100L)
        val b = stubMedia(id = 2, name = "alpha", userScore = 80, meanScore = 90, year = 2024, updatedAt = 300L)
        val c = stubMedia(id = 3, name = "Gamma", userScore = 95, meanScore = 70, year = null, updatedAt = null)
        val lists = mapOf("Completed" to listOf(a, b, c))

        assertEquals(
            listOf(1, 2, 3),
            UserListFilterPolicy.apply(lists, UserListFilter(sort = ListSort.DEFAULT), rescue = false, adultEnabled = false)["Completed"]!!.map { it.id },
        )
        assertEquals(
            listOf(3, 2, 1),
            UserListFilterPolicy.apply(lists, UserListFilter(sort = ListSort.SCORE), rescue = false, adultEnabled = false)["Completed"]!!.map { it.id },
        )
        assertEquals(
            listOf(2, 1, 3),
            UserListFilterPolicy.apply(lists, UserListFilter(sort = ListSort.TITLE), rescue = false, adultEnabled = false)["Completed"]!!.map { it.id },
        )
        assertEquals(
            listOf(2, 1, 3),
            UserListFilterPolicy.apply(lists, UserListFilter(sort = ListSort.RELEASE), rescue = false, adultEnabled = false)["Completed"]!!.map { it.id },
        )
        assertEquals(
            listOf(2, 1, 3),
            UserListFilterPolicy.apply(lists, UserListFilter(sort = ListSort.UPDATED), rescue = false, adultEnabled = false)["Completed"]!!.map { it.id },
        )
    }

    @Test
    fun `extracts available formats, statuses, maxYear and maps pref sort keys`() {
        val lists = mapOf(
            "Completed" to listOf(
                stubMedia(1, "A", format = "OVA", status = "FINISHED", year = 2018),
                stubMedia(2, "B", format = "TV_SHORT", status = "RELEASING", year = 2025),
            ),
        )
        val canonicalFormats = listOf("TV", "TV SHORT", "MOVIE", "OVA")
        assertEquals(
            listOf("TV SHORT", "OVA"),
            UserListFilterPolicy.availableFormats(lists, canonicalFormats),
        )
        val canonicalStatuses = listOf("FINISHED", "RELEASING", "CANCELLED")
        assertEquals(
            listOf("FINISHED", "RELEASING"),
            UserListFilterPolicy.availableStatuses(lists, canonicalStatuses),
        )
        assertEquals(2025, UserListFilterPolicy.maxYear(lists))
        assertNull(UserListFilterPolicy.maxYear(emptyMap()))

        assertEquals(ListSort.SCORE, ListSort.fromPref("score"))
        assertEquals(ListSort.TITLE, ListSort.fromPref("title"))
        assertEquals(ListSort.RELEASE, ListSort.fromPref("release"))
        assertEquals(ListSort.UPDATED, ListSort.fromPref("updatedAt"))
        assertEquals(ListSort.DEFAULT, ListSort.fromPref(""))
        assertEquals(ListSort.DEFAULT, ListSort.fromPref(null))

        val filter = UserListFilter(query = "mob", format = "TV", sort = ListSort.SCORE)
        assertTrue(UserListFilterPolicy.hasAnyFilter(filter, rescue = false, adultEnabled = false))
        filter.clearFilters(keepQuery = true)
        assertEquals("mob", filter.query)
        assertNull(filter.format)
        assertEquals(ListSort.SCORE, filter.sort)
        filter.clearFilters(keepQuery = false)
        assertFalse(UserListFilterPolicy.hasAnyFilter(filter, rescue = false, adultEnabled = false))
    }
}
