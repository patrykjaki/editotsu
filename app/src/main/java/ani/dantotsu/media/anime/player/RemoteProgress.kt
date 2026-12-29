package ani.dantotsu.media.anime.player

/** Where the TV is in the episode, for the engine whose stream it plays. */
class RemoteProgress {
    data class Sample(val positionMs: Long, val durationMs: Long)

    private var owner: PlaybackEngine? = null
    private var last: Sample? = null

    fun begin(engine: PlaybackEngine?) {
        owner = engine
        last = null
    }

    /** The last sample stays when the receiver finishes and forgets its item. */
    fun record(positionMs: Long, durationMs: Long) {
        if (owner != null && positionMs > 0L) last = Sample(positionMs, durationMs.coerceAtLeast(0L))
    }

    /** From here on the phone's own position counts again. */
    fun end() = begin(null)

    fun of(engine: PlaybackEngine): Sample? = last.takeIf { owner === engine }
}
