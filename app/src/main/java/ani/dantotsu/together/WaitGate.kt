package ani.dantotsu.together

/**
 * Wait for everyone: at the start, after a seek and on a new episode ([arm]), until all are
 * ready or [limitMs] passed. Never in the middle of an episode.
 */
class WaitGate(private val limitMs: Long = 30_000) {
    private var armedAtMs = 0L
    private var settledAtMs = 0L
    var armed = false
        private set

    /** Not ready already before the change, so the change has nothing to do with it. */
    var ignored: Set<String> = emptySet()
        private set

    /** For [settleMs] the gate stays shut: others need a moment to say that they are loading. */
    fun arm(nowMs: Long, settleMs: Long = 0, ignore: Set<String> = emptySet()) {
        armed = true
        armedAtMs = nowMs
        settledAtMs = nowMs + settleMs
        ignored = ignore
    }

    fun open() {
        armed = false
    }

    /** True while the room should stay paused. Opens itself. */
    fun holds(notReady: Collection<String>, nowMs: Long): Boolean {
        if (!armed) return false
        if (nowMs < settledAtMs || (nowMs < armedAtMs + limitMs && notReady.any { it !in ignored })) return true
        armed = false
        return false
    }

    /** When to look again if nothing happens before. */
    fun nextCheckMs(nowMs: Long): Long = (if (nowMs < settledAtMs) settledAtMs else armedAtMs + limitMs) - nowMs
}
