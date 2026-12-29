package ani.dantotsu.together

import kotlin.math.abs

enum class LengthMatch { UNKNOWN, CLOSE, DIFFERENT }

/** Files of one episode differ by a logo or a few credits; more than that needs a warning. */
fun compareLengths(aMs: Long, bMs: Long): LengthMatch = when {
    aMs <= 0 || bMs <= 0 -> LengthMatch.UNKNOWN
    abs(aMs - bMs) <= 45_000 -> LengthMatch.CLOSE
    else -> LengthMatch.DIFFERENT
}

data class DriftRules(
    /** Seek limits as in the desktop client, so mixed rooms agree. */
    val seekBackMs: Long = 4_000,
    val seekForwardMs: Long = 5_000,
    val nudgeFromMs: Long = 600,
    val nudgeUntilMs: Long = 250,
    val slower: Float = 0.95f,
    val faster: Float = 1.05f,
    /** The player reports the old position for a moment after a seek. */
    val afterSeekMs: Long = 1_500,
    /** This many corrections in the window means the source can't keep up: stop fighting it. */
    val maxSeeks: Int = 3,
    val seekWindowMs: Long = 30_000,
)

/** Keeps a player on the room's moment: a small gap by speed, a large one by a seek. */
class DriftControl(private val rules: DriftRules = DriftRules()) {
    /** What the player should play at. */
    var speed = 1f
        private set

    /** Seeks didn't help; the player is left alone until [retry] or until it is back in step. */
    var gaveUp = false
        private set
    private var quietUntilMs = Long.MIN_VALUE
    private val seeks = ArrayDeque<Long>()

    /** Right after a seek the player's position means nothing yet. */
    fun quiet(nowMs: Long) = nowMs < quietUntilMs

    /** Too far off for a change of speed. */
    fun far(positionMs: Long, desiredMs: Long) =
        positionMs - desiredMs > rules.seekBackMs || desiredMs - positionMs > rules.seekForwardMs

    /** Sets [speed]; returns true when the player has to seek to [desiredMs]. */
    fun decide(positionMs: Long, desiredMs: Long, playing: Boolean, buffering: Boolean, nowMs: Long): Boolean {
        // a paused or loading player never keeps a nudged speed
        if (!playing || buffering) speed = 1f
        // seeking a loading player only starts the loading again
        if (buffering || quiet(nowMs)) return false
        val ahead = positionMs - desiredMs
        if (far(positionMs, desiredMs)) {
            speed = 1f
            return mayCorrect(nowMs)
        }
        gaveUp = false
        if (!playing) return false
        speed = when {
            speed < 1f -> if (ahead <= rules.nudgeUntilMs) 1f else speed
            speed > 1f -> if (-ahead <= rules.nudgeUntilMs) 1f else speed
            ahead > rules.nudgeFromMs -> rules.slower
            -ahead > rules.nudgeFromMs -> rules.faster
            else -> 1f
        }
        return false
    }

    private fun mayCorrect(nowMs: Long): Boolean {
        if (gaveUp) return false
        while (seeks.isNotEmpty() && seeks.first() <= nowMs - rules.seekWindowMs) seeks.removeFirst()
        if (seeks.size >= rules.maxSeeks) {
            gaveUp = true
            return false
        }
        seeks.addLast(nowMs)
        seeked(nowMs)
        return true
    }

    /** A seek that came from the room or the person, so drift isn't measured on the old position. */
    fun seeked(nowMs: Long) {
        quietUntilMs = nowMs + rules.afterSeekMs
        speed = 1f
    }

    /** The person wants to catch up. */
    fun retry() {
        gaveUp = false
        seeks.clear()
    }

    /** Leaving, disconnecting or changing episode. */
    fun reset() {
        speed = 1f
        quietUntilMs = Long.MIN_VALUE
        retry()
    }
}
