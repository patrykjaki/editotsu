package ani.dantotsu.torrent

import java.util.concurrent.ConcurrentHashMap

/**
 * The window planners of every relay request that reads a file right now: the player's, one it
 * is about to replace after a seek, and downloads. A request only drops the pieces that no
 * other request still wants.
 */
class StreamPlanners {
    private val planners = ConcurrentHashMap<Pair<String, Int>, MutableSet<StreamWindowPlanner>>()

    fun add(stream: Pair<String, Int>, planner: StreamWindowPlanner) {
        planners.compute(stream) { _, set ->
            (set ?: ConcurrentHashMap.newKeySet<StreamWindowPlanner>()).also { it.add(planner) }
        }
    }

    fun remove(stream: Pair<String, Int>, planner: StreamWindowPlanner) {
        planners.computeIfPresent(stream) { _, set ->
            set.remove(planner)
            set.takeIf { it.isNotEmpty() }
        }
    }

    /** Pieces of [stream] raised by any request but the one with [own]. */
    fun raisedByOthers(stream: Pair<String, Int>, own: StreamWindowPlanner): Set<Int> =
        planners[stream].orEmpty().filter { it !== own }.flatMapTo(HashSet()) { it.raisedPieces() }

    /** Torrents with at least one request. */
    fun hashes(): Set<String> = planners.keys.mapTo(HashSet()) { it.first }
}
