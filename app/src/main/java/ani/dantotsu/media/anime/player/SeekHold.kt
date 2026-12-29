package ani.dantotsu.media.anime.player

import kotlin.math.abs

/**
 * Keeps the seek bar and its time where the finger is, and where it let go until the video got there.
 * The engine still reports the old place for a moment, which made the bar jump back and forth.
 */
class SeekHold {
    private var dragging = false
    private var target = NONE
    private var last = NONE
    private var until = 0L

    fun grab() {
        dragging = true
        target = NONE
    }

    /** Let go at [targetMs]; null when the drag was cancelled. */
    fun release(targetMs: Long?, nowMs: Long) {
        dragging = false
        target = targetMs ?: NONE
        until = nowMs + LONGEST_MS
    }

    /** Whether [positionMs], as the engine reports it, is to be shown. */
    fun shows(positionMs: Long, nowMs: Long): Boolean {
        val before = last
        if (!dragging && target != NONE && (nowMs >= until || arrived(positionMs, before))) target = NONE
        // while held, playback goes on from the old place; a jump is measured from there
        last = positionMs
        return !dragging && target == NONE
    }

    // A seek lands on a key frame, so it may end some seconds beside the target.
    private fun arrived(position: Long, before: Long) =
        before == NONE || before - position > NEAR_MS || position - before > JUMP_MS || abs(position - target) <= NEAR_MS

    private companion object {
        const val NONE = -1L
        const val JUMP_MS = 1500L
        const val NEAR_MS = 250L
        const val LONGEST_MS = 3000L
    }
}
