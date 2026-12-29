package ani.dantotsu.together

import ani.dantotsu.together.RoomStatus.Phase
import ani.dantotsu.together.SyncplayMessages.Incoming
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One person in one room. Keeps the connection, tells the room what the person does and
 * makes the player follow the others. All calls, timers and connection events belong on one
 * thread. Outlives a player: [detach] and [attach] may follow each other.
 *
 * The room has one timeline but people may be on different episodes. The episode most
 * members have open is the room's; whoever is on another one plays freely, controls nothing
 * and repeats the room's state to the server, so nobody is pulled along.
 */
class RoomSession(
    private val connector: RoomConnector,
    private val clock: RoomClock,
    /** Lower-case hex; the protocol sends a password this way. */
    private val md5: (String) -> String,
    unpack: Unpack,
) {
    private class Other(val file: SyncplayMessages.File?, val ready: Boolean?, val shared: String?) {
        val tag = WatchPartyText.parseTag(file?.name)
        private val opener = WatchPartyText.parseHostTag(file?.name)
        private val told = WatchPartyText.describe(file?.name)
        val label = told ?: shared
        /** Has a video open: a related app without a player announces a name too. */
        val watching = file != null && (opener == null || told != null)
        /** Dartotsu: whoever opened the room ignores everyone else's play, pause and seek. */
        val rules = opener == true && file != null && file.durationMs > 0
        /**
         * Both related apps tell their state on a timer and may say an old one after a change:
         * Dantotsu because it skips the state that announces the change, Dartotsu when its
         * message crosses it. The server takes that for a new change.
         */
        val repeats = opener != null && !rules
        /** Dantotsu, which tells no length, also takes nothing from a state that names itself as the slowest. */
        val deafToItself = opener != null && file?.durationMs == 0L
        fun with(file: SyncplayMessages.File? = this.file, ready: Boolean? = this.ready, shared: String? = this.shared) =
            Other(file, ready, shared)
    }

    /** Where the room was at [atMs] on our clock. */
    private class Moment(val positionMs: Long, val atMs: Long, val playing: Boolean) {
        fun positionAt(nowMs: Long) = if (playing) positionMs + (nowMs - atMs) else positionMs
    }

    private val _status = MutableStateFlow(RoomStatus())
    val status: StateFlow<RoomStatus> = _status.asStateFlow()

    /** A change made here, watched until everyone has it. */
    /** [seek]: it, or the change just before it, moved the room. [unsentSeek]: and that wasn't told yet. */
    private class Own(val place: Moment, val seek: Boolean, val unsentSeek: Boolean, val repeated: Boolean)

    private val _chat = MutableStateFlow(emptyList<RoomChat>())
    /** The latest messages, the newest last. */
    val chat: StateFlow<List<RoomChat>> = _chat.asStateFlow()

    // the room and the way to it
    private var phase = Phase.NONE
    private var problem: Problem? = null
    private var server: RoomServer? = null
    private var publicOnly = false
    private var room = ""
    private var password: String? = null
    private var me = ""
    private var link: Link? = null
    private var everJoined = false
    private var attempts = 0
    private var lostAtMs = 0L
    private var retryTimer: RoomClock.Timer? = null

    // what the server told us
    private val others = LinkedHashMap<String, Other>()
    private var listKnown = false
    private val shares = ShareReader(unpack)

    // playing together
    private val sync = RoomSync()
    private val drift = DriftControl()
    private val gate = WaitGate()
    private var gateTimer: RoomClock.Timer? = null
    private var player: RoomPlayer? = null
    private var episode: RoomEpisode? = null
    private var moment: Moment? = null
    private var roomEpisode: EpisodeKey? = null
    /** On the room's episode. */
    private var active = true
    /** Took the room's state or gave it ours; until then we only listen. */
    private var settled = false
    /** The others came to our episode, not the other way round: they take our position. */
    private var leads = false
    /** The server has a position of ours, so it has to be kept fresh. */
    private var reported = false
    private var lastSeek: Moment? = null
    private var own: Own? = null
    /** [own] hasn't been sent: the change before it is still on its way. */
    private var ownWaits = false
    /** Paused by this person in a room somebody else rules. */
    private var aside = false
    private var asked = 0
    private var askedAtMs = Long.MIN_VALUE / 2
    /** The room set the speed, so the person's own has to come back. */
    private var speedTaken = false
    private var sentFile: String? = null
    private var sentReady: Boolean? = null
    private var absentTimer: RoomClock.Timer? = null

    val inRoom get() = phase != Phase.NONE

    /** The room is followed and controlled from here; the person's own controls go to it first. */
    private val shares2Way get() = phase == Phase.JOINED && settled && active && player != null

    // ---- joining and leaving ----

    /** [publicOnly]: the server's name came from an invite, not from this person. */
    fun join(server: RoomServer, room: String, name: String, password: String = "", publicOnly: Boolean) {
        leave()
        this.password = password.takeIf { it.isNotEmpty() }?.let(md5)
        _chat.value = emptyList()
        this.server = server
        this.publicOnly = publicOnly
        this.room = room
        me = name
        problem = null
        everJoined = false
        attempts = 0
        lostAtMs = clock.nowMs
        phase = Phase.CONNECTING
        watchForPlayer()
        connect()
        publish()
    }

    fun leave() = end(null)

    private fun end(why: Problem?) {
        if (phase == Phase.NONE) {
            // a new try or a closed sheet clears an old message
            if (problem != why) {
                problem = why
                publish()
            }
            return
        }
        phase = Phase.NONE
        problem = why
        disconnect()
        retryTimer?.cancel()
        absentTimer?.cancel()
        shares.clear()
        password = null
        _chat.value = emptyList()
        publish()
    }

    /** The player goes on by itself, at the person's own speed. */
    private fun disconnect() {
        link?.end()
        link = null
        others.clear()
        listKnown = false
        roomEpisode = null
        active = true
        reported = false
        sentFile = null
        sentReady = null
        sync.reset()
        moment = null
        unsettle()
    }

    private fun unsettle() {
        settled = false
        leads = false
        lastSeek = null
        own = null
        ownWaits = false
        aside = false
        closeGate()
        drift.reset()
        if (speedTaken) player?.let { if (!it.speedHeld) it.setSpeed(null) }
        speedTaken = false
    }

    private fun connect() {
        val to = server ?: return
        link = Link().also { it.connection = connector.open(to, publicOnly, it) }
    }

    private inner class Link : RoomConnector.Listener {
        var connection: RoomConnection? = null
        private val timers = mutableListOf<RoomClock.Timer>()
        private val current get() = link === this

        fun send(line: String) = connection?.send(line)

        fun end() {
            timers.forEach { it.cancel() }
            connection?.close()
        }

        private fun after(ms: Long, run: () -> Unit) {
            timers += clock.after(ms) { if (current) run() }
        }

        override fun onOpen() {
            if (!current) return
            send(SyncplayMessages.hello(me, room, password))
            // a server that accepts and then says nothing
            after(HELLO_WAIT_MS) { if (phase != Phase.JOINED) lost() }
        }

        override fun onLine(line: String) {
            for (message in SyncplayMessages.parse(line, room)) {
                // one message may end the connection the next one came through
                if (!current) return
                handle(message)
            }
        }

        override fun onClosed(reason: CloseReason) {
            if (!current) return
            when (reason) {
                CloseReason.LOST -> lost()
                CloseReason.NO_ENCRYPTION -> end(Problem.NoEncryption)
                CloseReason.BAD_CERTIFICATE -> end(Problem.BadCertificate)
                CloseReason.PRIVATE_ADDRESS -> end(Problem.PrivateAddress)
            }
        }

        fun joined() {
            after(LIST_WAIT_MS) { if (!listKnown) membersKnown() }
            // only a connection that lasts makes up for the failed ones
            after(STABLE_MS) { attempts = 0 }
        }
    }

    private fun lost() {
        disconnect()
        val now = clock.nowMs
        if (phase == Phase.JOINED) lostAtMs = now
        phase = if (everJoined) Phase.RECONNECTING else Phase.CONNECTING
        val wait = RETRY_MS[attempts.coerceAtMost(RETRY_MS.lastIndex)]
        attempts++
        val giveUpAfter = if (everJoined) GIVE_UP_MS else GIVE_UP_JOINING_MS
        if (now + wait - lostAtMs > giveUpAfter) {
            end(if (everJoined) Problem.ConnectionLost else Problem.CannotConnect)
            return
        }
        retryTimer = clock.after(wait) { if (phase != Phase.NONE && link == null) connect() }
        publish()
    }

    // ---- the server's messages ----

    private fun handle(message: Incoming) {
        when (message) {
            is Incoming.Error -> return end(Problem.Refused(message.message))
            is Incoming.Hello -> onHello(message)
            is Incoming.TlsAnswer -> return
            else -> if (phase == Phase.JOINED) when (message) {
                is Incoming.Members -> {
                    val shared = others.mapValues { it.value.shared }
                    others.clear()
                    for (m in message.members) if (m.name != me) others[m.name] = Other(m.file, m.isReady, shared[m.name])
                    membersKnown()
                }
                is Incoming.User -> onUser(message)
                is Incoming.Ready -> others[message.name]?.let { others[message.name] = it.with(ready = message.isReady) }
                is Incoming.Chat -> onChat(message)
                is Incoming.State -> onState(message)
            }
        }
        checkGate()
        publish()
    }

    private fun onHello(hello: Incoming.Hello) {
        if (phase == Phase.JOINED) return
        // the server may change a taken name and shorten a long room
        me = hello.username ?: me
        room = hello.room ?: room
        phase = Phase.JOINED
        everJoined = true
        link?.joined()
        announce()
        link?.send(SyncplayMessages.list())
    }

    private fun onUser(user: Incoming.User) {
        if (user.name == me) return
        val known = others[user.name]
        when {
            user.left || (user.room != null && user.room != room) -> others.remove(user.name)
            // a server may report people of other rooms; only ours count
            known == null && user.room == null -> return
            known == null -> if (others.size < SyncplayMessages.MAX_MEMBERS) others[user.name] = Other(user.file, null, null)
            else -> others[user.name] = known.with(file = user.file ?: known.file)
        }
        if (listKnown) findRoomEpisode(moved = false)
    }

    private fun onChat(chat: Incoming.Chat) {
        val from = others[chat.name]
        if (from == null && chat.name != me) return
        if (!ShareReader.isShare(chat.message)) {
            val text = WatchPartyText.cleanText(chat.message, SyncplayMessages.MAX_CHAT)
            if (text.isEmpty()) return
            val line = RoomChat((_chat.value.lastOrNull()?.id ?: 0) + 1, WatchPartyText.cleanText(chat.name, MAX_SHOWN_NAME), text, from == null)
            _chat.value = (_chat.value + line).takeLast(MAX_CHAT_LINES)
            return
        }
        if (from == null) return
        when (val side = shares.add(chat.name, chat.message, clock.nowMs)) {
            // the link in another app's share is never read; the title helps when the file has no name
            is ShareReader.SharedTitle ->
                others[chat.name] = from.with(shared = listOf(side.title, side.episode).filter { it.isNotEmpty() }.joinToString(" - "))
            is ShareReader.Request -> if (chat.name in together()) onRequest(side.playing)
            null -> Unit
        }
    }

    /** Dartotsu's guests can only ask. In a room without a ruling host everyone may, so it is done. */
    private fun onRequest(playing: Boolean) {
        val now = clock.nowMs
        if (!shares2Way || host() != null || gate.armed || moment?.playing == playing) return
        val at = roomPosition(now) ?: return
        control(at, playing, seek = false, settleMs = 0, now)
    }

    /** Sends a chat message. False = not sent: empty, not in the room, or not readable as chat. */
    fun say(text: String): Boolean {
        val message = WatchPartyText.cleanText(text, SyncplayMessages.MAX_CHAT_SENT)
        if (phase != Phase.JOINED || message.isEmpty() || ShareReader.isShare(message)) return false
        link?.send(SyncplayMessages.chat(message))
        return true
    }

    private fun membersKnown() {
        listKnown = true
        findRoomEpisode(moved = false)
        publish()
    }

    /**
     * Which episode the room is on. The current one stays until another has more people, so
     * one person going ahead doesn't take the room along. [moved]: this person changed episode.
     */
    private fun findRoomEpisode(moved: Boolean) {
        val mine = episode?.key
        val theirs = others.values.mapNotNull { keyOf(it) }
        val counts = (theirs + listOfNotNull(mine)).groupingBy { it }.eachCount()
        val most = counts.values.maxOrNull() ?: 0
        if (roomEpisode == null || (counts[roomEpisode] ?: 0) < most) {
            // someone joining goes by the others
            roomEpisode = counts.filterValues { it == most }.keys
                .minWithOrNull(compareBy({ it !in theirs }, { it.anilistId }, { it.episode }))
        }
        val was = active
        active = mine == null || roomEpisode == null || mine == roomEpisode
        if (was == active) return
        unsettle()
        // the others came here: they take our position
        leads = active && !moved
    }

    private fun keyOf(other: Other): EpisodeKey? = other.tag ?: episode?.let { mine ->
        mine.key?.let { WatchPartyText.guessEpisode(other.file?.name, mine.title, it.anilistId) }
    }

    /** Members who play what the room plays. */
    private fun together() = others.filterValues { other ->
        other.watching && (roomEpisode == null || (keyOf(other) ?: roomEpisode) == roomEpisode)
    }

    private fun host() = together().entries.firstOrNull { it.value.rules }?.key

    // ---- following ----

    private fun onState(state: Incoming.State) {
        val now = clock.nowMs
        val update = sync.receive(state, now)
        announce()
        if (update != null) {
            own?.takeIf { ownWaits }?.let { return change(it.place.positionAt(now), it.place.playing, it.unsentSeek, now) }
            undone(update, now)?.let { return change(it.place.positionAt(now), it.place.playing, it.seek, now, again = true) }
            moment = Moment(update.positionMs, now, update.playing)
            if (active && player != null) if (settled) follow(update, now) else settle(update, now)
        }
        val report = report(now)
        if (report != null) reported = true
        link?.send(sync.reply(report, now))
    }

    /** A change made here was reverted by an app that hadn't heard of it yet. Told once more, not twice. */
    private fun undone(update: RoomSync.Update, now: Long): Own? {
        val mine = own ?: return null
        val same = update.playing == mine.place.playing && !(mine.seek && abs(update.positionMs - mine.place.positionAt(now)) > UNDONE_GAP_MS)
        if (same && now - mine.place.atMs <= UNDONE_MS && (!update.seek || update.by == me)) return null
        own = null
        return mine.takeIf {
            !same && now - it.place.atMs <= UNDONE_MS && !it.repeated && settled && active && !update.seek && others[update.by]?.repeats == true
        }
    }

    /** First state since joining or changing episode: the room's position is taken, or ours given. */
    private fun settle(update: RoomSync.Update, now: Long) {
        val p = player ?: return
        if (!listKnown || !p.ready || episode == null) return
        val ruled = host() != null
        if (ruled && update.by == null) return
        settled = true
        if (!ruled && (leads || update.by == null || together().isEmpty())) {
            leads = false
            control(p.positionMs, p.playing, seek = true, settleMs = SETTLE_MS, now)
            return
        }
        if (!p.held) p.setPlaying(update.playing)
        val target = roomPosition(now) ?: return
        if (abs(p.positionMs - target) > NEAR_MS) {
            p.seekTo(target)
            drift.seeked(now)
        }
        applySpeed(p)
    }

    private fun follow(update: RoomSync.Update, now: Long) {
        val p = player ?: return
        if (update.by == null) return
        // The server names the slowest member as the source. When that's us, the position is what
        // we last said: our own when we were in step, else the room's, so it can be followed too.
        val byOther = update.by != me
        // someone pressed play or moved the room while we were waiting
        if (gate.armed && byOther && (update.playing || update.seek)) closeGate()
        if (!update.playing) aside = false
        if (p.held || gate.armed || aside) return
        // a press here may still be travelling, otherwise the room is right whoever set it
        if ((byOther || own == null) && p.playing != update.playing) p.setPlaying(update.playing)
        val target = roomPosition(now) ?: return
        if (update.seek && byOther) {
            p.seekTo(target)
            drift.seeked(now)
            drift.retry()
        } else if (!p.ended && !p.speedHeld && drift.decide(p.positionMs, target, update.playing, !p.ready, now)) {
            p.seekTo(target)
        }
        applySpeed(p)
    }

    private fun applySpeed(p: RoomPlayer) {
        speedTaken = true
        if (!p.speedHeld && abs(p.speed - drift.speed) > 0.01f) p.setSpeed(drift.speed)
    }

    /** Where the room is now, inside our own file. */
    private fun roomPosition(now: Long): Long? {
        val at = moment?.positionAt(now) ?: return null
        val length = player?.durationMs ?: 0
        return if (length > 0) at.coerceIn(0, length) else at.coerceAtLeast(0)
    }

    /**
     * What we say about our position. While this player isn't in step (loading, a call, just
     * after a seek, another episode) the room's own state is repeated: the server follows the
     * slowest member, so telling the real position would drag everyone back.
     */
    private fun report(now: Long): Report? {
        val at = moment ?: return null
        val p = player
        val inStep = p != null && settled && active && p.ready && !drift.quiet(now) &&
            (together().isEmpty() || (!p.held && !p.ended && p.playing == at.playing && !drift.far(p.positionMs, at.positionAt(now))))
        // naming us as the slowest is the only way to be heard by an app that skipped our change
        val mine = own?.takeIf { active && at.playing == it.place.playing && now - it.place.atMs <= UNDONE_MS && together().values.any { o -> o.deafToItself } }
        if (mine != null) return Report(((if (inStep) p.positionMs else mine.place.positionAt(now)) - BEHIND_MS).coerceIn(0, MAX_POSITION_MS), at.playing)
        if (inStep) return Report(p.positionMs, at.playing)
        return if (reported) Report(at.positionAt(now).coerceAtMost(MAX_POSITION_MS), at.playing) else null
    }

    // ---- this person's controls ----

    /** A press on play or pause. False = no room to tell, the player does it itself. */
    fun setPlaying(playing: Boolean): Boolean {
        val p = player
        if (!shares2Way || p == null) return false
        val now = clock.nowMs
        when {
            host() != null -> ask(p, playing, now)
            !playing -> {
                closeGate()
                p.setPlaying(false)
                change(p.positionMs, playing = false, seek = false, now)
            }
            // pressed again: start anyway
            gate.armed -> start(byPerson = true)
            // only this phone had stopped
            moment?.playing == true -> p.setPlaying(true)
            else -> control(p.positionMs, playing = true, seek = false, settleMs = 0, now, byPerson = true)
        }
        publish()
        return true
    }

    /** The host's app takes no orders: it is asked, and a pause holds at least on this phone. */
    private fun ask(p: RoomPlayer, playing: Boolean, now: Long) {
        val roomPlays = moment?.playing == true
        if (!playing) p.setPlaying(false) else if (roomPlays) {
            p.setPlaying(true)
            roomPosition(now)?.let {
                p.seekTo(it)
                drift.seeked(now)
            }
        }
        aside = !playing && roomPlays
        if (playing != roomPlays && now - askedAtMs >= ASK_MS) {
            askedAtMs = now
            asked = (asked + 1) and 0xffff
            link?.send(SyncplayMessages.chat(ShareReader.request(playing, asked)))
        }
        announce()
    }

    /** A seek by this person. False = no room to tell. Does nothing while [RoomStatus.host] rules. */
    fun seekTo(positionMs: Long): Boolean {
        val p = player
        if (!shares2Way || p == null) return false
        if (host() != null) return true
        val now = clock.nowMs
        val length = p.durationMs
        val target = if (length > 0) positionMs.coerceIn(0, length) else positionMs.coerceAtLeast(0)
        val wasPlaying = gate.armed || moment?.playing == true
        p.seekTo(target)
        drift.seeked(now)
        drift.retry()
        lastSeek = Moment(target, now, playing = false)
        control(target, wasPlaying, seek = true, settleMs = SETTLE_MS, now, ignoreLate = true)
        applySpeed(p)
        publish()
        return true
    }

    /** Several quick steps add up, although the player still reports the old position. */
    fun seekBy(offsetMs: Long): Boolean {
        val p = player ?: return false
        val from = lastSeek?.takeIf { clock.nowMs - it.atMs < STEP_MS }?.positionMs ?: p.positionMs
        return seekTo(from + offsetMs)
    }

    fun startAnyway() {
        if (gate.armed) start(byPerson = true)
        publish()
    }

    fun catchUp() {
        drift.retry()
        publish()
    }

    /**
     * Sets the room's state; starting to play waits until the others are ready.
     * [ignoreLate]: whoever isn't ready already now isn't waited for.
     */
    private fun control(
        positionMs: Long, playing: Boolean, seek: Boolean, settleMs: Long, now: Long,
        byPerson: Boolean = false, ignoreLate: Boolean = false,
    ) {
        val p = player ?: return
        val late = notReady()
        if (playing && together().isNotEmpty() && (settleMs > 0 || late.isNotEmpty())) {
            val ignore = if (gate.armed) gate.ignored else if (ignoreLate) late else emptySet()
            gate.arm(now, if (settleMs > 0) settleMs + sync.rttMs else 0, ignore)
            p.setPlaying(false)
            change(positionMs, playing = false, seek, now)
            scheduleGate(now)
        } else {
            closeGate()
            if (byPerson || !p.held) p.setPlaying(playing)
            change(positionMs, playing, seek, now)
        }
    }

    private fun change(positionMs: Long, playing: Boolean, seek: Boolean, now: Long, again: Boolean = false) {
        val before = own?.takeIf { now - it.place.atMs <= UNDONE_MS }
        // the start after a seek must not forget the seek
        own = Own(Moment(positionMs, now, playing), seek || before?.seek == true, seek || (ownWaits && own?.unsentSeek == true), again)
        moment = Moment(positionMs, now, playing)
        reported = true
        ownWaits = sync.changing
        if (!ownWaits) link?.send(sync.change(Report(positionMs.coerceIn(0, MAX_POSITION_MS), playing, seek), now))
    }

    private fun notReady() = together().filterValues { it.ready == false }.keys

    private fun checkGate() {
        if (!gate.armed) return
        val now = clock.nowMs
        val p = player.takeIf { host() == null } ?: return closeGate()
        val late = notReady() + if (!p.ready && !p.held) setOf(me) else emptySet()
        if (gate.holds(late, now)) scheduleGate(now) else start(byPerson = false)
    }

    private fun scheduleGate(now: Long) {
        gateTimer?.cancel()
        gateTimer = clock.after(gate.nextCheckMs(now)) {
            checkGate()
            publish()
        }
    }

    private fun closeGate() {
        gate.open()
        gateTimer?.cancel()
        gateTimer = null
    }

    private fun start(byPerson: Boolean) {
        val now = clock.nowMs
        closeGate()
        val p = player ?: return
        if (byPerson || !p.held) p.setPlaying(true)
        change(if (p.ready && !drift.quiet(now)) p.positionMs else moment?.positionMs ?: p.positionMs, playing = true, seek = false, now)
    }

    // ---- the player ----

    /** A player with [episode] open or loading. Call again when the episode or its source changes. */
    fun attach(player: RoomPlayer, episode: RoomEpisode) {
        this.player = player
        val moved = this.episode?.key != episode.key
        // the others came to this episode while its video was still loading
        val waitedFor = leads && !moved
        this.episode = episode
        unsettle()
        leads = waitedFor
        absentTimer?.cancel()
        if (listKnown) findRoomEpisode(moved = moved)
        playerChanged()
    }

    /** The player is gone; the room waits a moment for the next one. */
    fun detach(player: RoomPlayer) {
        if (this.player !== player) return
        unsettle()
        this.player = null
        if (!inRoom) return
        watchForPlayer()
        playerChanged()
    }

    private fun watchForPlayer() {
        absentTimer?.cancel()
        if (player == null) absentTimer = clock.after(ABSENT_MS) { if (player == null) leave() }
    }

    /** Loading, length or [RoomPlayer.held] may have changed. */
    fun playerChanged() {
        if (!inRoom) return
        announce()
        checkGate()
        publish()
    }

    private fun announce() {
        if (phase != Phase.JOINED) return
        val open = episode ?: return
        val file = SyncplayMessages.file(WatchPartyText.fileName(open.title, open.number, open.key), player?.durationMs ?: 0)
        // a player between two sources has no length; the last one told stays
        if (file != sentFile && ((player?.durationMs ?: 0) > 0 || sentFile?.substringBefore(LENGTH) != file.substringBefore(LENGTH))) {
            sentFile = file
            link?.send(file)
        }
        val ready = myReady() ?: false
        if (ready != sentReady) {
            sentReady = ready
            link?.send(SyncplayMessages.ready(ready))
        }
    }

    private fun myReady() = player?.let { it.ready && !it.held && !aside }

    private fun publish() {
        val mine = episode
        val length = player?.durationMs ?: 0
        val list = if (!inRoom) emptyList() else buildList {
            add(
                RoomMember(
                    WatchPartyText.cleanText(me, MAX_SHOWN_NAME), isMe = true,
                    label = mine?.let { WatchPartyText.describe(WatchPartyText.fileName(it.title, it.number, null)) },
                    episode = mine?.key, ready = myReady(), elsewhere = false, otherCut = false,
                )
            )
            for ((name, other) in others.entries.sortedBy { it.key.lowercase() }) {
                val key = keyOf(other)
                val sameEpisode = mine?.key != null && mine.key == key
                add(
                    RoomMember(
                        WatchPartyText.cleanText(name, MAX_SHOWN_NAME), isMe = false, label = other.label, episode = key,
                        ready = other.ready.takeIf { other.watching },
                        elsewhere = mine?.key != null && key != null && !sameEpisode,
                        otherCut = sameEpisode && compareLengths(length, other.file?.durationMs ?: 0) == LengthMatch.DIFFERENT,
                    )
                )
            }
        }
        val waiting = if (gate.armed) (notReady() - gate.ignored).map { WatchPartyText.cleanText(it, MAX_SHOWN_NAME) }.sorted() else emptyList()
        _status.value = RoomStatus(phase, if (inRoom) room else "", server.takeIf { inRoom }, list, waiting, drift.gaveUp, host()?.let { WatchPartyText.cleanText(it, MAX_SHOWN_NAME) }, problem)
    }

    private companion object {
        val RETRY_MS = longArrayOf(1_000, 2_000, 5_000, 10_000, 30_000)
        const val GIVE_UP_MS = 5 * 60_000L
        const val GIVE_UP_JOINING_MS = 20_000L
        const val STABLE_MS = 30_000L
        const val HELLO_WAIT_MS = 15_000L
        const val LIST_WAIT_MS = 3_000L
        const val ABSENT_MS = 60_000L
        /** Time for the others to get a seek and answer that they are loading. */
        const val SETTLE_MS = 800L
        const val STEP_MS = 1_500L
        const val NEAR_MS = 600L
        /** Dantotsu tells its state every 1.5 s and hears the room's every second. */
        const val UNDONE_MS = 2_500L
        const val UNDONE_GAP_MS = 3_000L
        /** Less than any app corrects. */
        const val BEHIND_MS = 400L
        const val ASK_MS = 1_000L
        const val MAX_CHAT_LINES = 50
        const val MAX_SHOWN_NAME = 32
        const val MAX_POSITION_MS = (SyncplayMessages.MAX_SECONDS * 1000).toLong()
        const val LENGTH = "\"duration\""
    }
}
