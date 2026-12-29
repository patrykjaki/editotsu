package ani.dantotsu.together.android

import ani.dantotsu.media.anime.player.PlaybackCoordinator
import ani.dantotsu.media.anime.player.PlaybackEngine
import ani.dantotsu.media.anime.player.PlaybackState
import ani.dantotsu.together.RoomPlayer

/** The app's player as the watch party sees it; the same for both engines. */
class PlayerRoomLink(
    val engine: PlaybackEngine,
    private val coordinator: PlaybackCoordinator,
    private val ownSpeed: () -> Float,
    private val isSpeedHeld: () -> Boolean,
    /** The server list stops the engine itself while it is open. */
    private val stoppedByScreen: () -> Boolean,
) : RoomPlayer {
    override val positionMs get() = engine.positionMs.coerceAtLeast(0)
    override val durationMs get() = engine.durationMs.coerceAtLeast(0)
    override val ready get() = engine.playbackState.let { it is PlaybackState.Ready || it is PlaybackState.Ended }
    override val playing get() = coordinator.userPlayIntent
    override val held get() = coordinator.heldHere || stoppedByScreen()
    override val ended get() = engine.playbackState is PlaybackState.Ended
    override val speed get() = engine.playbackSpeed
    override val speedHeld get() = isSpeedHeld()

    override fun setPlaying(playing: Boolean) = coordinator.follow(playing)
    override fun seekTo(positionMs: Long) = engine.seekToExact(positionMs)
    override fun setSpeed(speed: Float?) = engine.setPlaybackSpeed(speed ?: ownSpeed())
}

/** Between two sources or episodes: the room sees this person as not ready. */
internal object NoVideoYet : RoomPlayer {
    override val positionMs = 0L
    override val durationMs = 0L
    override val ready = false
    override val playing = true
    override val held = false
    override val ended = false
    override val speed = 1f
    override val speedHeld = false
    override fun setPlaying(playing: Boolean) = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun setSpeed(speed: Float?) = Unit
}
