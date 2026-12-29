package ani.dantotsu.together

/** What we tell the room about our play state. */
data class Report(val positionMs: Long, val playing: Boolean, val seek: Boolean = false)

/**
 * The bookkeeping of Syncplay's play states: the travel time and the "ignoring on the fly"
 * counters, which keep a change made here from being undone by a state that was already on
 * its way, and the other way round.
 */
class RoomSync {
    /** The room as of now: the travel time is already added to the position. */
    data class Update(val positionMs: Long, val playing: Boolean, val seek: Boolean, val by: String?)

    private var changesPending = 0
    /** A change made here isn't confirmed yet; the server may drop another one until then. */
    val changing get() = changesPending > 0
    private var serverCounter = 0
    private var serverTime: Double? = null
    var rttMs = 0L
        private set

    /** Null when the state may not be used: incomplete, or older than a change made here. */
    fun receive(state: SyncplayMessages.Incoming.State, nowMs: Long): Update? {
        state.echoedClientTime?.let { sent ->
            val rtt = nowMs - (sent * 1000).toLong()
            if (rtt in 0..MAX_RTT_MS) rttMs = if (rttMs == 0L) rtt else (rttMs * 85 + rtt * 15) / 100
        }
        serverTime = state.serverTime
        if (state.serverIgnoring != null) {
            // someone else's change came first: ours is dropped by the server too
            serverCounter = state.serverIgnoring
            changesPending = 0
        } else if (state.clientIgnoring == changesPending) {
            changesPending = 0
        }
        if (changesPending > 0) return null
        val paused = state.paused ?: return null
        val position = state.positionMs ?: return null
        return Update(if (paused) position else position + rttMs / 2, !paused, state.doSeek, state.setBy)
    }

    /** The answer to a room state. While a change is unconfirmed only the ping is answered. */
    fun reply(report: Report?, nowMs: Long): String = write(report.takeIf { changesPending == 0 }, nowMs)

    /** A play, pause or seek made here: the room ignores older states until it confirms this one. */
    fun change(report: Report, nowMs: Long): String {
        changesPending++
        return write(report, nowMs)
    }

    private fun write(report: Report?, nowMs: Long): String {
        val line = SyncplayMessages.state(report, serverTime, nowMs / 1000.0, rttMs / 1000.0, changesPending, serverCounter)
        serverTime = null
        serverCounter = 0
        return line
    }

    fun reset() {
        changesPending = 0
        serverCounter = 0
        serverTime = null
        rttMs = 0
    }

    private companion object {
        const val MAX_RTT_MS = 30_000L
    }
}
