package ani.dantotsu.torrent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadTorrentWatchTest {
    private val watch = DeadTorrentWatch(aloneMs = 20_000L, tryingMs = 40_000L)

    @Test
    fun givesUpOnceWhenNobodyIsThere() {
        assertFalse(watch.check(1_000L, hasData = false, hasPeers = false))
        assertFalse(watch.check(20_999L, hasData = false, hasPeers = false))
        assertTrue(watch.check(21_000L, hasData = false, hasPeers = false))
        assertFalse(watch.check(60_000L, hasData = false, hasPeers = false))
    }

    /** a dead release showed peers for a moment and was never given up */
    @Test
    fun peersWithoutDataOnlyBuyTime() {
        watch.check(0L, hasData = false, hasPeers = true)
        assertFalse(watch.check(39_000L, hasData = false, hasPeers = true))
        assertTrue(watch.check(40_000L, hasData = false, hasPeers = true))
    }

    @Test
    fun dataEndsTheWatch() {
        watch.check(0L, hasData = false, hasPeers = false)
        assertFalse(watch.check(19_000L, hasData = true, hasPeers = true))
        assertFalse(watch.check(90_000L, hasData = false, hasPeers = false))
    }
}
