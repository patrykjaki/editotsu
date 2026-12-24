package ani.dantotsu.torrent

/**
 * Decides when a torrent that hasn't started is given up. Only data that arrived counts as alive:
 * the engine's peer number includes addresses it is still trying to reach, and on a dead release
 * that never leads anywhere. While it says there are peers, the wait is longer.
 */
class DeadTorrentWatch(
    private val aloneMs: Long = ALONE_MS,
    private val tryingMs: Long = TRYING_MS,
) {
    private var since = -1L
    private var over = false

    /** True once, at the moment to give up. */
    fun check(nowMs: Long, hasData: Boolean, hasPeers: Boolean): Boolean {
        if (over) return false
        if (hasData) {
            over = true
            return false
        }
        if (since < 0) since = nowMs
        if (nowMs - since < if (hasPeers) tryingMs else aloneMs) return false
        over = true
        return true
    }

    companion object {
        /** trackers and the DHT answer within seconds */
        const val ALONE_MS = 20_000L
        const val TRYING_MS = 40_000L
    }
}
