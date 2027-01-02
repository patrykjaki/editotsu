package ani.dantotsu.media

import ani.dantotsu.parsers.isAutoMatch
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SourceOrderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cacheAndCooldownSurviveRestart() {
        var now = 100L
        val cache = WatchOrderSiteCache({ folder.root }, { now })
        val order = CachedSiteOrder(now, "11", listOf(
            CachedSiteItem("11", "1", "", "One"), CachedSiteItem("12", "2", "", "Two")))
        cache.write(1, order)
        val sibling = checkNotNull(cache.read(2))
        val media = Media(id = 2, name = "Two", nameRomaji = "Two", userPreferredName = "Two", isAdult = false)
        check(materializeSiteOrder(sibling, media, null).single { it.isCurrent }.anilistId == "2")
        fun limit() = WatchOrderRateLimit({ folder.root.resolve("until") }, { now })
        limit().recordRateLimit(3600)
        now += 3599000
        check(limit().isBlocked())
        now += 1000
        check(!limit().isBlocked())
        now += WatchOrderSiteCache.WEEK_MS
        check(cache.read(1) == null && cache.read(1, true) == order)
    }

    @Test fun onlyConnectedSeasons() {
        fun node(id: Int, vararg edges: Pair<String, Int>) = AnilistOrderNode(id, title = "Part $id", edges = edges.toList())
        val result = anilistWatchOrder(2, listOf(node(2, "PREQUEL" to 1, "SEQUEL" to 3), node(3), node(1), node(4)).associateBy { it.id })
        check(result.map { it.anilistId } == listOf("1", "2", "3"))
        check(result.single { it.isCurrent }.anilistId == "2")
    }

    @Test fun rejectUnrelatedTitles() {
        check(!isAutoMatch("Atelier Ryza", listOf("Witch Hat Atelier")))
        check(!isAutoMatch("Blue Season 2", listOf("Blue Season 3")))
        check(isAutoMatch("Harbour", listOf("Harbour")))
    }
}
