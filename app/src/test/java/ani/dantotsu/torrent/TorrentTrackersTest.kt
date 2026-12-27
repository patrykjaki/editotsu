package ani.dantotsu.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentTrackersTest {

    /** Each dead or extra tracker is one more name to look up before the first peer is found. */
    @Test
    fun `the list stays short and without duplicates`() {
        assertTrue(TORRENT_DEFAULT_TRACKERS.size in 5..12)
        assertEquals(TORRENT_DEFAULT_TRACKERS.size, TORRENT_DEFAULT_TRACKERS.toSet().size)
    }

    @Test
    fun `trackers that no longer answer are not added back`() {
        val gone = listOf(
            "openbittorrent", "gamehub", "i2p.rocks", "moeking", "tamersunion", "coppersurfer",
            "leechers-paradise", "zsw.ca", "cyberia", "lanta-net", "renfed", "n1ed", "altrosky", "openbts",
        )
        assertEquals(emptyList<String>(), TORRENT_DEFAULT_TRACKERS.filter { t -> gone.any { it in t } })
    }

    @Test
    fun `all entries are valid announce urls`() {
        val pattern = Regex("^(udp|https?)://[^/\\s]+/announce$")
        TORRENT_DEFAULT_TRACKERS.forEach { tracker ->
            assertTrue("invalid tracker URL: $tracker", pattern.matches(tracker))
        }
    }
}
