package ani.dantotsu.together.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import ani.dantotsu.media.anime.player.PlaybackEngine
import ani.dantotsu.media.anime.player.PlaybackListener
import ani.dantotsu.media.anime.player.PlaybackState
import ani.dantotsu.together.RoomChat
import ani.dantotsu.together.RoomClock
import ani.dantotsu.together.RoomEpisode
import ani.dantotsu.together.RoomPlayer
import ani.dantotsu.together.RoomServer
import ani.dantotsu.together.RoomSession
import ani.dantotsu.together.RoomStatus
import ani.dantotsu.together.WatchPartyText
import ani.dantotsu.together.jvm.JvmUnpack
import ani.dantotsu.together.jvm.SocketRoomConnector
import ani.dantotsu.together.jvm.jvmMd5
import kotlinx.coroutines.flow.StateFlow

/**
 * The one watch party of the app. It outlives a player, because opening another episode may
 * restart the player's screen. Main thread only. Until a room is joined it only remembers
 * what is open: no connection, no thread, no timer.
 */
object WatchParty {
    private const val AWAY_MS = 5 * 60_000L

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var started = false
    private val session by lazy {
        started = true
        RoomSession(SocketRoomConnector { main.post(it) }, HandlerClock(main), ::jvmMd5, JvmUnpack)
    }

    /** The screen that owns the player, so a closing one can't take the next one's away. */
    private var owner: Any? = null
    private var player: RoomPlayer? = null
    private var episode: RoomEpisode? = null
    private val leaveWhenAway = Runnable { leave() }

    val status: StateFlow<RoomStatus> get() = session.status
    val chat: StateFlow<List<RoomChat>> get() = session.chat
    val inRoom get() = started && session.inRoom

    // ---- an opened invite, until a player can ask about it ----

    private const val INVITE_MS = 10 * 60_000L
    private var invite: WatchPartyText.Invite? = null
    private var inviteUntilMs = 0L

    /** False when the link can't be used. */
    fun keepInvite(link: String): Boolean {
        invite = WatchPartyText.parseInvite(link)?.takeIf { it.server != null } ?: return false
        inviteUntilMs = SystemClock.elapsedRealtime() + INVITE_MS
        return true
    }

    /** The kept invite, once. */
    fun takeInvite(): WatchPartyText.Invite? =
        invite?.takeIf { SystemClock.elapsedRealtime() < inviteUntilMs }.also { invite = null }

    // ---- the room ----

    /** [fromInvite]: the server's name came from a link, so it may not lead into the local network. */
    fun join(server: RoomServer, room: String, name: String, password: String, fromInvite: Boolean) {
        val open = episode
        player?.let { if (open != null) session.attach(it, open) }
        session.join(server, room, name, password, publicOnly = fromInvite)
    }

    fun leave() {
        if (started) session.leave()
    }

    fun say(text: String) = inRoom && session.say(text)
    fun startAnyway() = session.startAnyway()
    fun catchUp() = session.catchUp()

    // ---- the player's screen ----

    /** [link] null: [episode] is still being opened, or its server changes. */
    fun open(owner: Any, episode: RoomEpisode, link: PlayerRoomLink?) {
        // a closing screen lets go of its player after the next one has opened its own
        if (link == null && this.owner != null && this.owner !== owner) return
        val next = link ?: NoVideoYet
        if (player !== next) {
            (player as? PlayerRoomLink)?.engine?.removeListener(changes)
            link?.engine?.addListener(changes)
        }
        this.owner = owner
        this.episode = episode
        player = next
        if (started) session.attach(next, episode)
    }

    fun close(owner: Any) {
        if (this.owner !== owner) return
        val last = player
        (last as? PlayerRoomLink)?.engine?.removeListener(changes)
        this.owner = null
        player = null
        episode = null
        if (!started) return
        last?.let { session.detach(it) }
        main.removeCallbacks(leaveWhenAway)
    }

    /** The player went out of sight; a forgotten one doesn't stay in the room. */
    fun away(owner: Any, isAway: Boolean) {
        if (!started || this.owner !== owner) return
        main.removeCallbacks(leaveWhenAway)
        if (isAway && inRoom) main.postDelayed(leaveWhenAway, AWAY_MS)
    }

    // ---- this person's controls; false = the player does it alone ----

    fun setPlaying(engine: PlaybackEngine?, playing: Boolean) = drives(engine) && session.setPlaying(playing)
    fun seekTo(engine: PlaybackEngine?, positionMs: Long) = drives(engine) && session.seekTo(positionMs)
    fun seekBy(engine: PlaybackEngine?, offsetMs: Long) = drives(engine) && session.seekBy(offsetMs)

    private fun drives(engine: PlaybackEngine?) = started && engine != null && (player as? PlayerRoomLink)?.engine === engine

    private val changes = object : PlaybackListener {
        override fun onPlaybackStateChanged(state: PlaybackState) = changed()
        override fun onDurationKnown(generationId: Long, durationMs: Long) = changed()
        private fun changed() {
            if (inRoom) main.post { session.playerChanged() }
        }
    }
}

/** A seek by the person: for everyone in the room, or only here when there is none. */
fun PlaybackEngine.personSeeksTo(positionMs: Long, exact: Boolean = false) {
    if (!WatchParty.seekTo(this, positionMs)) if (exact) seekToExact(positionMs) else seekTo(positionMs)
}

fun PlaybackEngine.personSeeksBy(offsetMs: Long) {
    if (!WatchParty.seekBy(this, offsetMs)) seekRelative(offsetMs)
}

private class HandlerClock(private val handler: Handler) : RoomClock {
    override val nowMs get() = SystemClock.elapsedRealtime()
    override fun after(delayMs: Long, run: () -> Unit): RoomClock.Timer {
        val task = Runnable(run)
        handler.postDelayed(task, delayMs)
        return RoomClock.Timer { handler.removeCallbacks(task) }
    }
}
