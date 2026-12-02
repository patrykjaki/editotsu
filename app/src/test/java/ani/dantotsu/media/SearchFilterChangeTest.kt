package ani.dantotsu.media

import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.media.SearchFilterPolicy.Facet
import ani.dantotsu.media.SearchFilterPolicy.FilterSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterChangeTest {

    private fun filters(type: String = "ANIME") = AniMangaSearchResults(
        type = type,
        isAdult = false,
        results = mutableListOf(),
        hasNextPage = false,
    )

    private fun change(name: String, block: AniMangaSearchResults.() -> Unit) = name to block

    @Test
    fun `changing any one filter runs a new search`() {
        val changes = listOf(
            change("sort") { sort = "SCORE_DESC" },
            change("genre") { genres = mutableListOf("Action") },
            change("excluded genre") { excludedGenres = mutableListOf("Action") },
            change("tag") { tags = mutableListOf("Isekai") },
            change("excluded tag") { excludedTags = mutableListOf("Isekai") },
            change("format") { format = "TV" },
            change("status") { status = "RELEASING" },
            change("season") { season = "SPRING" },
            change("season year") { seasonYear = 2024 },
            change("start year") { startYear = 2024 },
            change("source") { source = "MANGA" },
            change("country") { countryOfOrigin = "JP" },
            change("my list") { onList = false },
            change("adult") { isAdult = true },
        )
        changes.forEach { (name, edit) ->
            val f = filters()
            val before = FilterSnapshot.from(f)
            f.edit()
            assertTrue(name, before.differsFrom(f))
        }
    }

    @Test
    fun `adding to a list in place counts as a change, taking it back does not`() {
        val f = filters().apply { genres = mutableListOf("Action") }
        val before = FilterSnapshot.from(f)
        f.genres!!.add("Comedy")
        assertTrue(before.differsFrom(f))
        f.genres!!.remove("Comedy")
        assertFalse(before.differsFrom(f))
    }

    @Test
    fun `moving a genre from included to excluded is a change`() {
        val f = filters().apply { genres = mutableListOf("Action") }
        val before = FilterSnapshot.from(f)
        f.genres = null
        f.excludedGenres = mutableListOf("Action")
        assertTrue(before.differsFrom(f))
    }

    @Test
    fun `the loaded page is not a filter`() {
        val f = filters()
        val before = FilterSnapshot.from(f)
        f.page = 4
        f.hasNextPage = true
        assertFalse(before.differsFrom(f))
    }

    @Test
    fun `a filter whose control is hidden is not counted`() {
        val f = filters().apply {
            season = "SPRING"
            source = "MANGA"
            countryOfOrigin = "JP"
            onList = true
            isAdult = true
            startYear = 2020
        }
        assertEquals(0, SearchFilterPolicy.applicableActiveCount(f, anime = true, rescue = true, signedIn = true, adultEnabled = false))
        assertFalse(Facet.SEASON in SearchFilterPolicy.visibleInlineFacets(anime = true, rescue = true, signedIn = true))

        assertEquals(3, SearchFilterPolicy.applicableActiveCount(f, anime = true, rescue = false, signedIn = false, adultEnabled = false))
        assertFalse(Facet.LIST in SearchFilterPolicy.visibleInlineFacets(anime = true, rescue = false, signedIn = false))
    }

    @Test
    fun `not on my list is a filter too`() {
        val f = filters().apply { onList = false }
        assertEquals(1, SearchFilterPolicy.applicableActiveCount(f, anime = true, rescue = false, signedIn = true, adultEnabled = false))
    }

    @Test
    fun `excluded genres and tags count like included ones`() {
        val f = filters().apply {
            genres = mutableListOf("Action")
            excludedGenres = mutableListOf("Horror", "Drama")
            excludedTags = mutableListOf("Gore")
        }
        assertEquals(4, SearchFilterPolicy.applicableActiveCount(f, anime = true, rescue = false, signedIn = false, adultEnabled = false))
        // MAL has no tags
        assertEquals(3, SearchFilterPolicy.applicableActiveCount(f, anime = true, rescue = true, signedIn = false, adultEnabled = false))
    }

    @Test
    fun `a source the app does not know sits before Other`() {
        assertEquals(
            listOf("MANGA", "PODCAST", "OTHER"),
            SearchFilterPolicy.sources(listOf("OTHER", "PODCAST", "MANGA"), anime = true),
        )
    }

    @Test
    fun `sources saved with underscores are still among the usual ones`() {
        assertEquals(
            listOf("LIGHT_NOVEL", "GAME"),
            SearchFilterPolicy.sources(listOf("GAME", "LIGHT_NOVEL"), anime = true),
        )
    }

    @Test
    fun `an impossible year range is empty, a single year is one entry`() {
        assertTrue(SearchFilterPolicy.yearsDescending(1969).isEmpty())
        assertEquals(listOf(1970), SearchFilterPolicy.yearsDescending(1970))
        assertTrue(SearchFilterPolicy.decades(emptyList()).isEmpty())
    }

    @Test
    fun `every year can be reached through exactly one decade`() {
        val years = SearchFilterPolicy.yearsDescending(2027)
        val reached = SearchFilterPolicy.decades(years).flatMap { SearchFilterPolicy.yearsInDecade(years, it.decade) }
        assertEquals(years, reached)
    }

    @Test
    fun `an unset filter matches no option`() {
        assertNull(SearchFilterPolicy.findMatchingKey(listOf("TV", "MOVIE"), null))
        assertEquals("MOVIE", SearchFilterPolicy.findMatchingKey(listOf("TV", "MOVIE"), "movie"))
    }
}
