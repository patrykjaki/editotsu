package ani.dantotsu.cloudstream

import ani.dantotsu.media.anime.selector.SourcePresentationKind
import ani.dantotsu.media.anime.selector.SourceRowSummarizer
import ani.dantotsu.parsers.VideoType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentRowNameTest {

    private fun row(name: String) = torrentRowName(name).let {
        SourceRowSummarizer.build(it, it, VideoType.CONTAINER, "magnet:?xt=urn:btih:e971d09c2578aefd982b7d4059e8bdd1fc3d2cf4")
    }

    @Test
    fun `a torrent row shows the group and its seeders`() {
        val row = row("Indexer | [GRP] | [1080p] | [HEVC x265 10bit] | [Multi-Subs] | [weekly] | Seeder: 13")
        assertEquals(SourcePresentationKind.RELEASE, row.presentation)
        assertEquals("GRP", row.header)
        assertTrue(row.meta.toString(), row.meta.any { "13 seeders" in it.toString() })
        assertTrue(row.pills.toString(), row.pills.any { "1080p" in it.toString() })
        assertEquals("Indexer", row.tracker)
    }

    @Test
    fun `size is told apart from the release`() {
        assertEquals("[GRP] [720p]\n👤 0 💾 1.4 GB ⚙️ Indexer", torrentRowName("Indexer | [GRP] | [720p] | 1.4 GB | Seeders: 0"))
    }

    @Test
    fun `other names stay as they are`() {
        listOf("Server HD-1", "Site | 1080p", "[GRP] Show - 02\n👤 4 💾 1.00 GB", "Seeder: 3", "").forEach {
            assertEquals(it, torrentRowName(it))
        }
    }
}
