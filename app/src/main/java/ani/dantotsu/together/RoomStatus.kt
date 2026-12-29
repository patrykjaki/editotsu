package ani.dantotsu.together

/** Everything a screen shows about the room. */
data class RoomStatus(
    val phase: Phase = Phase.NONE,
    val room: String = "",
    val server: RoomServer? = null,
    /** This person first, then the others by name. */
    val members: List<RoomMember> = emptyList(),
    /** Names the start is held for; empty when nobody is waited for. */
    val waitingFor: List<String> = emptyList(),
    /** This player can't keep up with the room and was left alone; see [RoomSession.catchUp]. */
    val behind: Boolean = false,
    /** The one person whose app takes no control from others; pause and play are only requests to them. */
    val host: String? = null,
    /** Why the last room ended by itself. */
    val problem: Problem? = null,
) {
    enum class Phase { NONE, CONNECTING, JOINED, RECONNECTING }

    val inRoom get() = phase != Phase.NONE
}

data class RoomMember(
    val name: String,
    val isMe: Boolean,
    /** Title and episode as told by the member, null when nothing is open. */
    val label: String?,
    val episode: EpisodeKey?,
    /** Null when the member's app doesn't say. */
    val ready: Boolean?,
    /** On another episode than this person, as far as both are known. */
    val elsewhere: Boolean,
    /** Same episode, but a file of clearly different length: scenes won't line up. */
    val otherCut: Boolean,
)

/** [id] counts up within the room. */
data class RoomChat(val id: Long, val name: String, val text: String, val isMe: Boolean)

sealed interface Problem {
    data object CannotConnect : Problem
    data object ConnectionLost : Problem
    data object NoEncryption : Problem
    data object BadCertificate : Problem
    data object PrivateAddress : Problem

    /** The server refused; [message] is its own cleaned text and may be empty. */
    data class Refused(val message: String) : Problem
}

/** The episode this person has open. [title] empty = not told to the room. */
data class RoomEpisode(val title: String, val number: String, val key: EpisodeKey?)

/** The player as the room needs it. Called on the session's thread only. */
interface RoomPlayer {
    val positionMs: Long

    /** 0 until known. */
    val durationMs: Long

    /** Loaded and not waiting for data. */
    val ready: Boolean

    /** Asked to play, whether or not it runs right now. */
    val playing: Boolean

    /**
     * Stopped by something that is only about this phone: a call, unplugged headphones, the
     * screen off, the source list. The room neither follows that nor overrides it.
     */
    val held: Boolean

    /** The episode is over. */
    val ended: Boolean
    val speed: Float

    /** The person holds the speed gesture; the room doesn't touch the speed meanwhile. */
    val speedHeld: Boolean

    fun setPlaying(playing: Boolean)
    fun seekTo(positionMs: Long)

    /** Null = the person's own speed. */
    fun setSpeed(speed: Float?)
}
