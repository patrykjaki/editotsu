package ani.dantotsu.foryou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented titles and invented people: what each of them is recommended has to make sense. */
class RecommenderTest {
    private val now = 1_790_000_000L
    private fun daysAgo(n: Int) = now - n * 86_400L

    private fun seen(
        id: Int, title: String, genres: List<String>, score: Int = 0, days: Int = 30,
        status: ListStatus = ListStatus.COMPLETED, anime: Boolean = true, tags: Map<String, Int> = emptyMap(),
    ) = ListedTitle(id, anime, title, status, score, progress = 12, total = 12, lastSeenSec = daysAgo(days), genres = genres, tags = tags)

    private val fight = listOf("Action", "Adventure")
    private val love = listOf("Romance", "Drama")
    private val fear = listOf("Horror", "Mystery")

    /** Eight titles per shelf; the n-th is recommended for both list titles of its shelf. */
    private fun shelf(first: Int, name: String, genres: List<String>, from: List<Int>, anime: Boolean = true) = List(8) { n ->
        Candidate(
            first + n, anime, "$name ${'A' + n}", from.associateWith { 400 - n * 40 },
            genres + listOf("Fantasy", "Sports", "Sci-Fi", "Comedy")[n % 4], popularity = 40_000, meanScore = 75,
        )
    }

    private val catalogue = shelf(100, "Fight", fight, listOf(1, 2)) + shelf(200, "Love", love, listOf(3, 4)) +
        shelf(300, "Fear", fear, listOf(5, 6)) + shelf(400, "Page", fight, listOf(7, 8), anime = false)

    private fun names(picks: List<Pick>, n: Int = picks.size) = picks.take(n).map { p -> catalogue.first { it.id == p.id }.title }

    private val actionFan = listOf(
        seen(1, "Iron Fang", fight, 95, 5), seen(2, "Sky Raiders", fight, 90, 40),
        seen(3, "Spring Letters", love, 45, 20), seen(5, "Night Ward", fear, 60, 300),
    )
    private val romanceFan = listOf(
        seen(3, "Spring Letters", love, 90, 5), seen(4, "Two Umbrellas", love, 85, 40),
        seen(1, "Iron Fang", fight, 50, 20),
    )

    @Test
    fun `an action fan gets action first`() {
        val r = Recommender.recommend(actionFan, catalogue, now)
        assertTrue(names(r.forYou, 5).all { it.startsWith("Fight") })
        assertTrue(names(r.forYou).none { it.startsWith("Love") })
    }

    @Test
    fun `a romance fan gets romance first`() {
        val r = Recommender.recommend(romanceFan, catalogue, now)
        assertTrue(names(r.forYou, 5).all { it.startsWith("Love") })
    }

    @Test
    fun `an empty list ends in an empty or merely well rated row, never a claim about taste`() {
        assertEquals(Recommendations(), Recommender.recommend(emptyList(), emptyList(), now))
        val r = Recommender.recommend(emptyList(), catalogue, now)
        assertTrue(r.because.isEmpty())
        assertTrue(r.forYou.isNotEmpty() && r.forYou.all { it.reason == PickReason.WellRated })
    }

    @Test
    fun `one finished title is enough to start with`() {
        val r = Recommender.recommend(listOf(seen(3, "Spring Letters", love)), catalogue, now)
        assertTrue(names(r.forYou, 4).all { it.startsWith("Love") })
        assertEquals(PickReason.BecauseOf(3, "Spring Letters", true), r.forYou.first().reason)
    }

    @Test
    fun `someone who drops a lot is kept away from what they drop`() {
        val list = listOf(
            seen(1, "Iron Fang", fight, status = ListStatus.DROPPED), seen(2, "Sky Raiders", fight, status = ListStatus.DROPPED),
            seen(5, "Night Ward", fear, status = ListStatus.DROPPED), seen(3, "Spring Letters", love),
        )
        val r = Recommender.recommend(list, catalogue, now)
        assertTrue(r.forYou.isNotEmpty())
        assertTrue(names(r.forYou).all { it.startsWith("Love") })
    }

    @Test
    fun `someone who never scores is still understood`() {
        val list = listOf(
            seen(1, "Iron Fang", fight, days = 10), seen(2, "Sky Raiders", fight, days = 20),
            seen(5, "Night Ward", fear, days = 900), seen(3, "Spring Letters", love, status = ListStatus.PAUSED),
        )
        val r = Recommender.recommend(list, catalogue, now)
        assertTrue(names(r.forYou, 3).all { it.startsWith("Fight") })
    }

    @Test
    fun `every AniList score format gives the same order of opinions`() {
        // what AniList turns each format into on its 100 scale: loved, fine, disliked
        val formats = mapOf(
            "100 points" to listOf(93, 71, 38), "10 decimal" to listOf(93, 71, 38), "10 points" to listOf(90, 70, 40),
            "5 stars" to listOf(100, 60, 20), "3 smileys" to listOf(85, 60, 35),
        )
        formats.forEach { (format, scores) ->
            val scale = Recommender.ScoreScale(scores + scores)
            val (loved, fine, disliked) = scores.map(scale::opinion)
            assertTrue(format, loved > 0.5 && loved > fine && fine > disliked && disliked < 0)
        }
    }

    @Test
    fun `scores are read by how the person scores`() {
        val generous = Recommender.ScoreScale(listOf(95, 90, 100, 95, 90, 95, 100, 90, 95, 95))
        val strict = Recommender.ScoreScale(listOf(40, 55, 45, 50, 60, 40, 50, 45, 55, 50))
        assertTrue(strict.opinion(65) > generous.opinion(65))
        // a person who gives everything a 10 liked everything
        assertTrue(Recommender.ScoreScale(List(20) { 100 }).opinion(100) > 0.5)
    }

    @Test
    fun `what was finished lately counts more than what is years old`() {
        val list = listOf(seen(1, "Iron Fang", fight, 85, days = 2000), seen(3, "Spring Letters", love, 85, days = 3))
        assertTrue(names(Recommender.recommend(list, catalogue, now).forYou, 1).single().startsWith("Love"))
    }

    @Test
    fun `a famous title needs more than fame`() {
        val pool = listOf(
            Candidate(900, true, "On every list", mapOf(1 to 300), fight, popularity = 900_000, meanScore = 80),
            Candidate(901, true, "Quiet one", mapOf(1 to 300), fight, popularity = 30_000, meanScore = 80),
        )
        assertEquals(901, Recommender.recommend(actionFan, pool, now).forYou.first().id)
    }

    @Test
    fun `one story takes one place`() {
        val a = Candidate(900, true, "Saga", mapOf(1 to 500), fight, related = listOf(RelatedTitle(901, RelationKind.SAME_STORY, true)))
        val b = Candidate(901, true, "Saga: The Film", mapOf(1 to 450), fight, related = listOf(RelatedTitle(900, RelationKind.SAME_STORY, true)))
        val cameo = Candidate(902, true, "Other", mapOf(1 to 100), fight, related = listOf(RelatedTitle(900, RelationKind.LOOSE, true)))
        assertEquals(listOf(900, 902), Recommender.recommend(actionFan, listOf(a, b, cameo), now).forYou.map { it.id })
    }

    @Test
    fun `one genre does not fill the row when there is something else as good`() {
        val list = listOf(seen(1, "Iron Fang", fight, 85), seen(3, "Spring Letters", love, 85))
        val row = names(Recommender.recommend(list, catalogue, now).forYou, 6)
        assertTrue(row.toString(), row.count { it.startsWith("Fight") } in 2..4)
    }

    @Test
    fun `a sequel waits for the part before it`() {
        fun sequel(status: ListStatus?) = Candidate(
            900, true, "Part 2", mapOf(1 to 500), fight, related = listOf(RelatedTitle(50, RelationKind.PREVIOUS, true, status)),
        )
        fun shown(status: ListStatus?) = Recommender.recommend(actionFan, listOf(sequel(status)), now).forYou.isNotEmpty()
        assertFalse(shown(null))
        assertFalse(shown(ListStatus.CURRENT))
        assertFalse(shown(ListStatus.DROPPED))
        assertTrue(shown(ListStatus.COMPLETED))
    }

    @Test
    fun `nothing listed, unreleased, known as another version or not wanted gets in`() {
        val base = Candidate(900, true, "X", mapOf(1 to 500), fight)
        fun shown(c: Candidate, o: RecommendOptions = RecommendOptions()) = Recommender.recommend(actionFan, listOf(c), now, o).forYou.isNotEmpty()
        assertTrue(shown(base))
        assertFalse(shown(base.copy(id = 2)))
        assertFalse(shown(base.copy(listStatus = ListStatus.PLANNING)))
        assertFalse(shown(base.copy(released = false)))
        assertFalse(shown(base.copy(related = listOf(RelatedTitle(77, RelationKind.SAME_STORY, false, ListStatus.DROPPED)))))
        assertFalse(shown(base.copy(related = listOf(RelatedTitle(77, RelationKind.SAME_STORY, false, ListStatus.COMPLETED)))))
        assertFalse(shown(base, RecommendOptions(excluded = setOf(900))))
    }

    @Test
    fun `adult titles follow the person's setting, as picks and as reasons`() {
        val adult = Candidate(900, true, "X", mapOf(1 to 500), fight, isAdult = true)
        assertTrue(Recommender.recommend(actionFan, listOf(adult), now).forYou.isEmpty())
        assertEquals(1, Recommender.recommend(actionFan, listOf(adult), now, RecommendOptions(allowAdult = true)).forYou.size)
        val list = listOf(seen(1, "Secret", fight, 95).copy(isAdult = true))
        val r = Recommender.recommend(list, catalogue, now)
        assertTrue(r.because.isEmpty() && r.forYou.none { it.reason is PickReason.BecauseOf })
    }

    @Test
    fun `a private entry is not named when private ones are hidden`() {
        val list = listOf(seen(1, "Secret", fight, 95).copy(isPrivate = true))
        val hidden = Recommender.recommend(list, catalogue, now, RecommendOptions(hidePrivate = true))
        assertTrue(hidden.because.isEmpty() && hidden.forYou.none { it.reason is PickReason.BecauseOf })
        assertTrue(Recommender.recommend(list, catalogue, now).forYou.any { it.reason is PickReason.BecauseOf })
    }

    @Test
    fun `because rows name a liked recent title, and no title is shown twice`() {
        val pool = catalogue + List(8) { Candidate(500 + it, true, "More $it", mapOf(1 to 300), listOf("Action", "Comedy"), popularity = 20_000, meanScore = 72) }
        val r = Recommender.recommend(actionFan, pool, now)
        assertEquals("Iron Fang", r.because.first().source.title)
        assertTrue(r.because.none { it.source.title == "Spring Letters" })
        assertTrue(r.because.all { it.picks.size >= 5 })
        val all = r.forYou.map { it.id } + r.because.flatMap { row -> row.picks.map { it.id } }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `a story shows once over all rows, as anime or as manga`() {
        val pool = List(12) {
            val pair = listOf(RelatedTitle(600 + it, RelationKind.SAME_STORY, false, null))
            Candidate(500 + it, true, "More $it", mapOf(1 to 300, 9 to 300), fight, popularity = 20_000, related = pair)
        } + List(12) {
            val pair = listOf(RelatedTitle(500 + it, RelationKind.SAME_STORY, true, null))
            Candidate(600 + it, false, "More $it", mapOf(1 to 300, 9 to 300), fight, popularity = 20_000, related = pair)
        }
        val list = listOf(seen(1, "Iron Fang", fight, 95, 5), seen(9, "Red Harbour", fight, 95, 6).copy(isAnime = false))
        val r = Recommender.recommend(list, pool, now)
        val stories = (r.forYou.map { it.id } + r.because.flatMap { row -> row.picks.map { it.id } }).map { it % 100 }
        assertTrue(r.because.isNotEmpty())
        assertEquals(stories.distinct(), stories)
    }

    @Test
    fun `two parts of one series do not both get a row`() {
        val pool = catalogue + List(12) { Candidate(500 + it, true, "More $it", mapOf(1 to 300, 2 to 300), fight, popularity = 20_000) }
        val list = listOf(seen(1, "Iron Fang", fight, 95, 5), seen(2, "Iron Fang 2", fight, 95, 4))
        val r = Recommender.recommend(list, pool, now, RecommendOptions(sameSeries = { a, b -> a.take(6) == b.take(6) }))
        assertEquals(1, r.because.size)
    }

    @Test
    fun `manga readers get manga, and only those who read`() {
        assertTrue(Recommender.recommend(actionFan, catalogue, now).forYou.none { it.id in 400..407 })
        val both = actionFan + seen(7, "Paper Blade", fight, 95, 3, anime = false)
        val ids = Recommender.recommend(both, catalogue, now).forYou.take(8).map { it.id }
        assertTrue(ids.any { it in 400..407 } && ids.any { it < 400 })
    }

    @Test
    fun `the same input gives the same rows in any order`() {
        val r = Recommender.recommend(actionFan, catalogue, now)
        assertEquals(r, Recommender.recommend(actionFan, catalogue, now))
        assertEquals(r.forYou.map { it.id }, Recommender.recommend(actionFan.reversed(), catalogue.reversed(), now).forYou.map { it.id })
    }

    @Test
    fun `asks about recent titles every day and old favourites in turn`() {
        val list = List(60) { seen(it + 1, "T$it", fight, 99 - it % 30, days = 10 + it * 20) } +
            seen(90, "Dropped", fear, status = ListStatus.DROPPED) + seen(91, "Read", love, 90, 5, anime = false)
        val today = Recommender.seeds(list, now)
        val tomorrow = Recommender.seeds(list, now + 86_400)
        assertEquals(16, today.toSet().size)
        assertTrue(1 in today && 91 in today && 90 !in today)
        assertNotEquals(today.toSet(), tomorrow.toSet())
        assertTrue((today.toSet() intersect tomorrow.toSet()).size >= 8)
    }

    @Test
    fun `votes from several lists are joined`() {
        val c = Candidate(900, true, "X", mapOf(1 to 5))
        assertEquals(mapOf(1 to 9, 2 to 3), Recommender.merge(listOf(c, c.copy(recommendedFrom = mapOf(1 to 9, 2 to 3)))).single().recommendedFrom)
    }
}
