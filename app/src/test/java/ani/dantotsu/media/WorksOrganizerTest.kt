package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorksOrganizerTest {

    private fun stubMedia(
        id: Int,
        idMal: Int? = null,
        popularity: Int? = null,
        meanScore: Int? = null,
        banner: String? = null,
        cover: String? = null,
    ) = Media(
        id = id,
        idMAL = idMal,
        name = "Show $id",
        nameRomaji = "Show $id",
        userPreferredName = "Show $id",
        isAdult = false,
        popularity = popularity,
        meanScore = meanScore,
        banner = banner,
        cover = cover,
    )

    @Test
    fun sortPopularHandlesAnilistCountsDedupeAndMalRanks() {
        val m1 = stubMedia(id = 1, popularity = 10_000, meanScore = 80)
        val m2 = stubMedia(id = 2, popularity = 500_000, meanScore = 88)
        val m3 = stubMedia(id = 3, popularity = 10_000, meanScore = 91)
        val dup = stubMedia(id = 2, popularity = 1)

        val sorted = WorksOrganizer.sortPopular(
            mapOf("2024" to listOf(m1, m2), "2023" to listOf(m3, dup)),
            rescueMode = false,
        )
        assertEquals(listOf(2, 3, 1), sorted.map { it.id })

        val malTop = stubMedia(id = 10, idMal = 10, popularity = 5, meanScore = 85)
        val malMid = stubMedia(id = 20, idMal = 20, popularity = 120, meanScore = 90)
        val malMissing = stubMedia(id = 30, idMal = 30, popularity = null, meanScore = 95)

        val sortedMal = WorksOrganizer.sortPopular(
            mapOf("2024" to listOf(malMissing, malMid, malTop)),
            rescueMode = true,
        )
        assertEquals(listOf(10, 20, 30), sortedMal.map { it.id })
    }

    @Test
    fun sortPopularStaysConsistentWhenCountsAndRanksMix() {
        // ids equal to MAL ids on AniList entries used to switch the comparison per pair and crash TimSort
        val items = (1..200).map { i ->
            stubMedia(id = i, idMal = if (i % 3 == 0) i else i + 10_000, popularity = (i * 7919) % 5000 + 1)
        } + (201..260).map { i ->
            stubMedia(id = i, popularity = i - 200).apply { popularityIsRank = true }
        }
        val sorted = WorksOrganizer.sortPopular(mapOf("2020" to items), rescueMode = false)
        val counts = sorted.takeWhile { !it.popularityIsRank }
        assertEquals(200, counts.size)
        assertEquals(counts.sortedByDescending { it.popularity }.map { it.popularity }, counts.map { it.popularity })
        assertEquals((201..260).toList(), sorted.drop(200).map { it.id })
    }

    @Test
    fun pickPopularBannerUsesMostPopularWorkNotFirstEntry() {
        val tba = stubMedia(id = 1, popularity = 500, banner = "https://tba.banner")
        val hit = stubMedia(id = 2, popularity = 400_000, banner = "https://hit.banner")
        val megaNoBanner = stubMedia(id = 3, popularity = 900_000, banner = null, cover = "https://mega.cover")

        val map = linkedMapOf("TBA" to listOf(tba), "2016" to listOf(hit, megaNoBanner))
        assertEquals("https://hit.banner", WorksOrganizer.pickPopularBanner(map))

        val noBanners = mapOf("2016" to listOf(megaNoBanner))
        assertEquals("https://mega.cover", WorksOrganizer.pickPopularBanner(noBanners, fallbackToCover = true))
        assertNull(WorksOrganizer.pickPopularBanner(noBanners, fallbackToCover = false))
    }

    @Test
    fun buildYearRowsFoldsSparseYearsAndGroupsUpcomingAndCancelled() {
        val map = linkedMapOf(
            "TBA" to listOf(stubMedia(1, popularity = 100)),
            "2027" to listOf(stubMedia(2, popularity = 5_000)),
            "2025" to listOf(stubMedia(3, popularity = 50_000), stubMedia(4, popularity = 20_000), stubMedia(5, popularity = 80_000)),
            "2024" to listOf(stubMedia(6, popularity = 30_000)),
            "2023" to listOf(stubMedia(7, popularity = 40_000), stubMedia(8, popularity = 10_000)),
            "2022" to listOf(stubMedia(9, popularity = 60_000)),
            "2021" to listOf(stubMedia(10, popularity = 15_000)),
            "CANCELLED" to listOf(stubMedia(11, popularity = 1_000)),
        )

        val newest = WorksOrganizer.buildYearRows(
            yearMedia = map,
            newestFirst = true,
            upcomingLabel = "Upcoming",
            currentYear = 2026,
        )
        assertEquals(
            listOf("Upcoming", "2025", "2022–2024", "2021", "CANCELLED"),
            newest.keys.toList(),
        )
        assertEquals(listOf(2, 1), newest["Upcoming"]!!.map { it.id })
        assertEquals(listOf(5, 3, 4), newest["2025"]!!.map { it.id })
        assertEquals(listOf(9, 7, 6, 8), newest["2022–2024"]!!.map { it.id })

        val oldest = WorksOrganizer.buildYearRows(
            yearMedia = map,
            newestFirst = false,
            upcomingLabel = "Upcoming",
            currentYear = 2026,
        )
        assertEquals(
            listOf("2021–2023", "2024", "2025", "Upcoming", "CANCELLED"),
            oldest.keys.toList(),
        )
    }
}
