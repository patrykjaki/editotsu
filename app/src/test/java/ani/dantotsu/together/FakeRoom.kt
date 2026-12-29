package ani.dantotsu.together

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Time that only moves when told to. */
class FakeClock : RoomClock {
    override var nowMs = 1_000L
        private set
    private class Entry(val atMs: Long, val order: Int, val run: () -> Unit)
    private val entries = mutableListOf<Entry>()
    private var count = 0

    override fun after(delayMs: Long, run: () -> Unit): RoomClock.Timer {
        val entry = Entry(nowMs + delayMs, count++, run)
        entries += entry
        return RoomClock.Timer { entries -= entry }
    }

    fun advance(ms: Long) {
        val until = nowMs + ms
        while (true) {
            val next = entries.filter { it.atMs <= until }.minWithOrNull(compareBy({ it.atMs }, { it.order })) ?: break
            entries -= next
            nowMs = maxOf(nowMs, next.atMs)
            next.run()
        }
        nowMs = until
    }
}

class FakePlayer(private val clock: FakeClock, startMs: Long = 0, override var durationMs: Long = 1_440_000) : RoomPlayer {
    private var from = startMs
    private var since = clock.nowMs
    /** Loading after each seek. */
    var loadMs = 300L
    var seeks = 0
    var ownSpeed = 1f
    /** Below 1: a source that can't deliver the video in time. */
    var delivery = 1.0
    private var wants = true
    private var loaded = true
    override var speed = 1f
        private set
    override var speedHeld = false
    var changed: () -> Unit = {}

    private fun mark() {
        from = positionMs
        since = clock.nowMs
    }

    private val runs get() = wants && loaded && !held && !ended
    override val positionMs: Long
        get() = (from + if (runs) ((clock.nowMs - since) * speed * delivery).toLong() else 0).coerceAtMost(durationMs)
    override val ready get() = loaded
    override val playing get() = wants
    override var held = false
        set(value) { mark(); field = value; changed() }
    override val ended get() = from >= durationMs

    fun load(ready: Boolean) { mark(); loaded = ready; changed() }

    override fun setPlaying(playing: Boolean) { mark(); wants = playing }
    override fun setSpeed(speed: Float?) { mark(); this.speed = speed ?: ownSpeed }
    override fun seekTo(positionMs: Long) {
        seeks++
        from = positionMs
        since = clock.nowMs
        if (loadMs > 0) {
            load(false)
            val at = seeks
            clock.after(loadMs) { if (at == seeks) load(true) }
        }
    }
}

/**
 * The rules of a Syncplay server as far as rooms use them: the position is that of the slowest
 * member with a file, changes are forced on everyone and answers to older states are ignored.
 */
class FakeServer(private val clock: FakeClock) : RoomConnector {
    inner class Client(val listener: RoomConnector.Listener) : RoomConnection {
        var name = ""
        var file: JsonObject? = null
        var ready: Boolean? = null
        var position: Double? = null
        var updated = 0L
        var serverIgnoring = 0
        var clientIgnoring = 0
        var echo: Double? = null
        var echoArrived = 0L
        var open = true
        val sent = mutableListOf<String>()

        fun at() = position?.let { it + if (playing) (clock.nowMs - updated) / 1000.0 else 0.0 }
        fun give(line: String) { clock.after(delayMs) { if (open) listener.onLine(line) } }
        fun give(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = give(buildJsonObject(build).toString())
        override fun send(line: String) {
            sent += line
            clock.after(delayMs) { if (open) receive(this, Json.parseToJsonElement(line).jsonObject) }
        }
        override fun close() { drop(this, tell = false) }
    }

    var delayMs = 50L
    /** What the next connections end with instead of opening. */
    var refuse: CloseReason? = null
    /** Accepts connections and never answers. */
    var silent = false
    /** As its MD5. */
    var password: String? = null
    var opened = 0
    val clients = mutableListOf<Client>()
    var playing = false
    var setBy: String? = null
    private var roomPosition = 0.0
    private var roomUpdated = 0L

    override fun open(server: RoomServer, publicOnly: Boolean, listener: RoomConnector.Listener): RoomConnection {
        opened++
        val client = Client(listener)
        clock.after(delayMs) {
            val no = refuse
            if (!client.open) Unit else if (no != null) { client.open = false; listener.onClosed(no) } else listener.onOpen()
        }
        return client
    }

    fun client(name: String) = clients.single { it.name == name }

    fun drop(client: Client, tell: Boolean = true) {
        if (!client.open) return
        client.open = false
        if (tell) clock.after(delayMs) { client.listener.onClosed(CloseReason.LOST) }
        if (clients.remove(client)) broadcast { putJsonObject("Set") { putJsonObject("user") { putJsonObject(client.name) {
            putJsonObject("room") { put("name", ROOM) }
            putJsonObject("event") { put("left", true) }
        } } } }
    }

    private fun broadcast(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = clients.toList().forEach { it.give(build) }

    private fun tellUser(client: Client, joined: Boolean) = broadcast { putJsonObject("Set") { putJsonObject("user") { putJsonObject(client.name) {
        putJsonObject("room") { put("name", ROOM) }
        client.file?.let { put("file", it) }
        if (joined) putJsonObject("event") { put("joined", true) }
    } } } }

    private fun tellReady(client: Client) = broadcast { putJsonObject("Set") { putJsonObject("ready") {
        put("username", client.name); put("isReady", client.ready); put("manuallyInitiated", false)
    } } }

    private fun receive(client: Client, message: JsonObject) {
        if (silent) return
        message["Hello"]?.jsonObject?.let { hello ->
            if (password != null && hello["password"]?.jsonPrimitive?.content != password) {
                client.give { putJsonObject("Error") { put("message", "Wrong password supplied") } }
                return
            }
            var name = hello["username"]!!.jsonPrimitive.content
            while (clients.any { it.name == name }) name += "_"
            client.name = name
            clients += client
            client.give { putJsonObject("Hello") { put("username", name); putJsonObject("room") { put("name", ROOM) } } }
            tellUser(client, joined = true)
            tick(client)
        }
        if (client !in clients) return
        message["Set"]?.jsonObject?.let { set ->
            set["file"]?.jsonObject?.let { client.file = it; tellUser(client, joined = false) }
            set["ready"]?.jsonObject?.let { client.ready = it["isReady"]!!.jsonPrimitive.booleanOrNull; tellReady(client) }
        }
        message["Chat"]?.jsonPrimitive?.content?.let { text -> broadcast { putJsonObject("Chat") { put("message", text.take(150)); put("username", client.name) } } }
        if ("List" in message) client.give { putJsonObject("List") { putJsonObject(ROOM) {
            for (c in clients) putJsonObject(c.name) { put("file", c.file ?: buildJsonObject { }); put("isReady", c.ready?.let(::JsonPrimitive) ?: JsonNull) }
        } } }
        message["State"]?.jsonObject?.let { state(client, it) }
    }

    private fun state(client: Client, state: JsonObject) {
        state["ignoringOnTheFly"]?.jsonObject?.let { i ->
            if (i["server"]?.jsonPrimitive?.intOrNull == client.serverIgnoring) client.serverIgnoring = 0
            i["client"]?.jsonPrimitive?.intOrNull?.let { client.clientIgnoring = it }
        }
        client.echo = state["ping"]?.jsonObject?.get("clientLatencyCalculation")?.jsonPrimitive?.doubleOrNull
        client.echoArrived = clock.nowMs
        if (client.serverIgnoring != 0) return
        val play = state["playstate"]?.jsonObject
        val position = play?.get("position")?.jsonPrimitive?.doubleOrNull
        val paused = play?.get("paused")?.jsonPrimitive?.booleanOrNull
        val seek = play?.get("doSeek")?.jsonPrimitive?.booleanOrNull == true
        val pauseChanged = paused != null && paused == playing
        client.updated = clock.nowMs
        if (pauseChanged) { clients.forEach { c -> c.at()?.let { c.position = it }; c.updated = clock.nowMs }; playing = !playing; setBy = client.name }
        if (position != null) client.position = position + if (playing) delayMs / 1000.0 else 0.0
        if (seek || pauseChanged) {
            val at = client.position!!
            clients.forEach { it.position = at; it.updated = clock.nowMs }
            // the time of the last look stays as it was, as on the real server
            roomPosition = at
            setBy = client.name
            clients.toList().forEach { sendState(it, seek, forced = at) }
        }
    }

    private fun tick(client: Client) {
        clock.after(100) { fun next() { if (client.open) { sendState(client, seek = false); clock.after(1_000) { next() } } }; next() }
    }

    private fun position(): Double {
        if (clock.nowMs - roomUpdated > 1_000) clients.filter { it.file != null && it.at() != null }.minByOrNull { it.at()!! }?.let {
            setBy = it.name
            roomPosition = it.at()!!
            roomUpdated = clock.nowMs
        }
        return roomPosition + if (playing) (clock.nowMs - roomUpdated) / 1000.0 else 0.0
    }

    private fun sendState(client: Client, seek: Boolean, forced: Double? = null) {
        val at = forced ?: position()
        if (forced != null) client.serverIgnoring++
        val clientCounter = client.clientIgnoring
        client.clientIgnoring = 0
        if (client.serverIgnoring != 0 && forced == null) return
        client.give { putJsonObject("State") {
            putJsonObject("ping") {
                put("latencyCalculation", clock.nowMs / 1000.0)
                // the time it lay here doesn't count as travel
                client.echo?.let { put("clientLatencyCalculation", it + (clock.nowMs - client.echoArrived) / 1000.0) }
            }
            putJsonObject("playstate") { put("position", at); put("paused", !playing); put("doSeek", seek); put("setBy", setBy) }
            if (client.serverIgnoring > 0 || clientCounter > 0) putJsonObject("ignoringOnTheFly") {
                if (client.serverIgnoring > 0) put("server", client.serverIgnoring)
                if (clientCounter > 0) put("client", clientCounter)
            }
        } }
        client.echo = null
    }

    companion object {
        const val ROOM = "edi-room"
    }
}
