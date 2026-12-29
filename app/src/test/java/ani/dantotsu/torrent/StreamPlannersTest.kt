package ani.dantotsu.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StreamPlannersTest {
    private val mb = 1024L * 1024
    private val stream = "HASH" to 0
    private fun planner() = StreamWindowPlanner(0, 500, 2 * mb)

    @Test
    fun `a request keeps the pieces another one still wants`() {
        val all = StreamPlanners()
        val player = planner().also { it.plan(20) }
        val download = planner().also { it.plan(0) }
        all.add(stream, player)
        all.add(stream, download)

        val kept = all.raisedByOthers(stream, player)
        assertEquals((0..31).toSet(), kept)
        assertEquals((32..51).toList(), player.release().filter { it !in kept }.sorted())
    }

    @Test
    fun `other files and finished requests do not count`() {
        val all = StreamPlanners()
        val player = planner().also { it.plan(0) }
        val download = planner().also { it.plan(0) }
        all.add(stream, player)
        all.add("HASH" to 1, download)
        assertTrue(all.raisedByOthers(stream, player).isEmpty())
        assertEquals(setOf("HASH"), all.hashes())

        all.remove(stream, player)
        all.remove("HASH" to 1, download)
        assertTrue(all.hashes().isEmpty())
    }

    @Test
    fun `a download never owns the stream that is playing`() {
        val relay = File("src/main/java/ani/dantotsu/torrent/TorrentHttpServer.kt").readText()
        val claim = relay.indexOf("activeStreamOwners.put(")
        assertTrue(relay.lastIndexOf("if (!sideRead && !download) {", claim) in (claim - 120)..claim)
        assertFalse("activePlanners" in relay)
        val service = File("src/main/java/ani/dantotsu/download/anime/AnimeDownloaderService.kt").readText()
        assertTrue("TorrentRelayLink.forDownload(task.video.file.url)" in service)
    }
}
