package ani.dantotsu.media.anime.nextup

/** What the player knows at one moment; everything the "Up next" pill depends on. */
data class UpNextMoment(
    val positionMs: Long,
    val durationMs: Long,
    /** Where the endings of this episode start, when known. */
    val endingStartsMs: List<Long> = emptyList(),
    val hasNext: Boolean,
    /** The episode's end starts the next one by itself: the setting is on and someone is there. */
    val autoplays: Boolean,
    /** On the TV, in the small window or locked: nothing may show over the video. */
    val overlaysBlocked: Boolean = false,
    /** The sleep timer stops playback before the next episode would start. */
    val sleepsBeforeNext: Boolean = false,
    /** Volume or brightness is being changed where the pill sits. */
    val placeTaken: Boolean = false,
)

sealed interface UpNextState {
    data object Hidden : UpNextState

    /** [ring] is how far the way to the next episode is, 0 to 1; null when only a tap starts it. */
    data class Shown(val ring: Float?) : UpNextState
}

/** Decides when the pill shows, and remembers the episode it was stopped for. */
class UpNext {
    private var stoppedEpisode: String? = null

    /** The next episode does not start by itself after [episode], and the pill stays away. */
    fun stop(episode: String) {
        stoppedEpisode = episode
    }

    fun isStopped(episode: String?): Boolean = episode != null && episode == stoppedEpisode

    fun stateAt(episode: String?, moment: UpNextMoment): UpNextState {
        val start = startMs(moment.durationMs, moment.endingStartsMs) ?: return UpNextState.Hidden
        val hidden = episode == null || isStopped(episode) || moment.positionMs < start || !moment.hasNext ||
            moment.overlaysBlocked || moment.sleepsBeforeNext || moment.placeTaken
        if (hidden) return UpNextState.Hidden
        val ring = (moment.positionMs - start).toFloat() / (moment.durationMs - start)
        return UpNextState.Shown(ring.coerceIn(0f, 1f).takeIf { moment.autoplays })
    }

    companion object {
        const val NEAR_END_MS = 30_000L

        /**
         * The ending's start, or the last [NEAR_END_MS] (a tenth of a short episode) without one.
         * An "ending" before the last quarter is wrong data or a film's intermission.
         */
        fun startMs(durationMs: Long, endingStartsMs: List<Long>): Long? {
            if (durationMs <= 0L) return null
            val nearEnd = durationMs - minOf(NEAR_END_MS, durationMs / 10)
            val ending = endingStartsMs.filter { it >= durationMs / 4 * 3 }.minOrNull() ?: return nearEnd
            return minOf(ending, nearEnd)
        }
    }
}
