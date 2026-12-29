package ani.dantotsu.together

import ani.dantotsu.together.jvm.jvmMd5
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One of us with members that behave as the code of the related apps does. */
class MixedRoomTest {
    private val clock = FakeClock()
    private val server = FakeServer(clock)

    private inner class Ours(val name: String = "Ann", startMs: Long = 300_000) {
        val player = FakePlayer(clock, startMs)
        val session = RoomSession(server, clock, ::jvmMd5) { _, _ -> null }
        val status get() = session.status.value
        init {
            player.changed = { session.playerChanged() }
            player.setPlaying(true)
            session.attach(player, RoomEpisode("Show", "5", EpisodeKey(1, "5")))
        }
        fun join(password: String = "") = apply {
            session.join(RoomServer("watch.example.org", 8999), FakeServer.ROOM, name, password, publicOnly = false)
        }
    }

    private abstract inner class Theirs(val name: String, startMs: Long) : RoomConnector.Listener {
        val player = FakePlayer(clock, startMs)
        lateinit var out: RoomConnection
        val side = mutableListOf<String>()
        val chat = mutableListOf<String>()

        fun send(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = out.send(buildJsonObject(build).toString())
        fun leave() = out.close()
        override fun onClosed(reason: CloseReason) = Unit
        override fun onOpen() = send { putJsonObject("Hello") { put("username", name); putJsonObject("room") { put("name", FakeServer.ROOM) } } }
        override fun onLine(line: String) {
            val root = Json.parseToJsonElement(line).jsonObject
            if ("Hello" in root) joined()
            root["Chat"]?.jsonObject?.let {
                val text = it["message"]!!.jsonPrimitive.content
                if (text.startsWith("~dt1|")) { val data = text.split('|', limit = 5)[4]; side += data; onSide(data) } else chat += text
            }
            root["State"]?.jsonObject?.let(::onState)
        }
        abstract fun joined()
        abstract fun onState(state: JsonObject)
        open fun onSide(data: String) = Unit
        fun file(name: String, seconds: Double?, size: Int) = send { putJsonObject("Set") { putJsonObject("file") {
            put("name", name); seconds?.let { put("duration", it) }; put("size", size)
        } } }
    }

    private fun <T : Theirs> T.join(): T = apply { out = server.open(RoomServer("watch.example.org", 8999), false, this) }

    /** Skips every forced state, tells its own every 1.5 s, applies whatever member set it. */
    private inner class Dantotsu(name: String, val host: Boolean, startMs: Long = 0) : Theirs(name, startMs) {
        private fun tell(position: Double, paused: Boolean, seek: Boolean = false, time: Double? = null, counter: Int? = null) = send { putJsonObject("State") {
            putJsonObject("playstate") { put("position", position); put("paused", paused); if (seek) put("doSeek", true) }
            putJsonObject("ping") { put("clientRtt", 0.0); time?.let { put("latencyCalculation", it) }; put("clientLatencyCalculation", clock.nowMs / 1000.0) }
            counter?.let { putJsonObject("ignoringOnTheFly") { put("server", it) } }
        } }
        fun press(playing: Boolean) { player.setPlaying(playing); tell(player.positionMs / 1000.0, !playing) }
        fun seek(ms: Long) { player.seekTo(ms); tell(ms / 1000.0, !player.playing, seek = true) }
        override fun joined() {
            send { putJsonObject("Set") { putJsonObject("ready") { put("isReady", true); put("manuallyInitiated", false) } } }
            file("Show - Episode 5 [dt|${if (host) "h" else "g"}|3fa9c01b]", null, 1024)
            fun next() { clock.after(1_500) { if (player.ready) tell(player.positionMs / 1000.0, !player.playing); next() } }
            next()
        }
        override fun onState(state: JsonObject) {
            val play = state["playstate"]!!.jsonObject
            val position = play["position"]!!.jsonPrimitive.double
            val paused = play["paused"]!!.jsonPrimitive.content == "true"
            val counter = state["ignoringOnTheFly"]?.jsonObject?.get("server")?.jsonPrimitive?.int
            tell(position, paused, time = state["ping"]!!.jsonObject["latencyCalculation"]!!.jsonPrimitive.double, counter = counter)
            val seek = play["doSeek"]!!.jsonPrimitive.content == "true"
            if (!player.ready || counter != null || (play["setBy"]?.jsonPrimitive?.contentOrNull == name && !seek)) return
            if (player.playing == paused) player.setPlaying(!paused)
            val ahead = player.positionMs - position * 1000
            if (seek || abs(ahead) > 2_500) { player.setSpeed(null); player.seekTo((position * 1000).toLong()) }
            else player.setSpeed(if (ahead >= 500 && !paused) 0.95f else null)
        }
        override fun onSide(data: String) {
            if (host && data == "R:pause" && player.playing) press(false)
            if (host && data == "R:resume" && !player.playing) press(true)
        }
    }

    /** The host listens to nobody; a guest does what the room says and can only ask. */
    private inner class Dartotsu(name: String, val host: Boolean, startMs: Long = 0) : Theirs(name, startMs) {
        private var counter = 0
        private var changes = 0
        private var time: Double? = null
        private var heard: Pair<Double, Boolean>? = null
        private var heardAt = 0L
        private var first = true
        private fun tell(position: Double, paused: Boolean, seek: Boolean = false, own: Boolean = false) {
            if (own) changes++
            send { putJsonObject("State") {
                putJsonObject("playstate") { put("position", position); put("paused", paused); if (seek) put("doSeek", true) }
                putJsonObject("ping") { time?.let { put("latencyCalculation", it) }; put("clientLatencyCalculation", clock.nowMs / 1000.0); put("clientRtt", 0.0) }
                if (own || counter > 0) putJsonObject("ignoringOnTheFly") { if (own) put("client", changes); if (counter > 0) put("server", counter) }
            } }
        }
        fun press(playing: Boolean) {
            if (host) { player.setPlaying(playing); tell(player.positionMs / 1000.0, !playing, own = true) }
            else out.send(buildJsonObject { put("Chat", "~dt1|7f3a|0|1|" + if (playing) "R:resume" else "R:pause") }.toString())
        }
        fun close() { out.send(buildJsonObject { put("Chat", "~dt1|7f3b|0|1|X:close") }.toString()); clock.after(250) { leave() } }
        override fun joined() {
            file("Show - Episode 5 [dt|${if (host) "h" else "g"}|0cc175b9]", player.durationMs / 1000.0, 0)
            fun next() { clock.after(1_000) { tell(player.positionMs / 1000.0, if (host) !player.playing else heard?.second ?: !player.playing); follow(false); next() } }
            next()
        }
        override fun onState(state: JsonObject) {
            time = state["ping"]!!.jsonObject["latencyCalculation"]!!.jsonPrimitive.doubleOrNull
            state["ignoringOnTheFly"]?.jsonObject?.get("server")?.jsonPrimitive?.int?.let { counter = maxOf(counter, it) }
            val play = state["playstate"]!!.jsonObject
            heard = play["position"]!!.jsonPrimitive.double to (play["paused"]!!.jsonPrimitive.content == "true")
            heardAt = clock.nowMs
            follow(play["doSeek"]!!.jsonPrimitive.content == "true")
        }
        private fun follow(seek: Boolean) {
            val (position, paused) = heard ?: return
            if (host || !player.ready) return
            val target = position * 1000 + if (paused) 0 else clock.nowMs - heardAt
            val ahead = player.positionMs - target
            val resumed = !paused && !player.playing && abs(ahead) > 250
            if (player.playing == paused) player.setPlaying(!paused)
            if (seek || resumed || first || abs(ahead) > 3_000 || (paused && abs(ahead) > 500)) player.seekTo(target.toLong())
            else if (!paused && ahead > 1_500) player.setSpeed(0.95f) else if (ahead < 100) player.setSpeed(null)
            first = false
        }
    }

    private fun together(a: FakePlayer, b: FakePlayer, withinMs: Long) {
        val gap = abs(a.positionMs - b.positionMs)
        assertTrue("gap of $gap ms", gap <= withinMs)
        assertEquals(a.playing, b.playing)
    }

    @Test
    fun `a Dantotsu guest follows our pause, play and seek whenever they come`() {
        for (wait in 0 until 3_000L step 130) MixedRoomTest().run {
            val ann = Ours().join()
            clock.advance(2_000)
            val bo = Dantotsu("Bo", host = false).join()
            clock.advance(8_000 + wait)
            together(ann.player, bo.player, 2_600)
            assertEquals(0, ann.player.seeks)
            assertTrue(ann.session.setPlaying(false))
            clock.advance(5_000)
            assertFalse("pause after $wait", ann.player.playing)
            together(ann.player, bo.player, 2_600)
            assertTrue(ann.session.setPlaying(true))
            clock.advance(5_000)
            assertTrue("play after $wait", ann.player.playing)
            assertTrue(ann.session.seekTo(900_000))
            clock.advance(6_000)
            assertTrue("seek after $wait: ${ann.player.positionMs}", ann.player.positionMs in 902_000..906_500)
            together(ann.player, bo.player, 2_600)
            assertTrue(ann.session.seekTo(200_000))
            clock.advance(6_000)
            assertTrue("seek back after $wait: ${ann.player.positionMs}", ann.player.positionMs in 202_000..206_500)
            together(ann.player, bo.player, 2_600)
        }
    }

    @Test
    fun `we follow a Dantotsu host and can control it`() {
        val bo = Dantotsu("Bo", host = true).join()
        clock.advance(3_000)
        // a new room stops its first Dantotsu member at the start
        bo.press(true)
        bo.seek(300_000)
        clock.advance(3_000)
        val ann = Ours(startMs = 0).join()
        clock.advance(6_000)
        together(ann.player, bo.player, 2_600)
        assertTrue(bo.player.positionMs > 300_000)
        assertNull(ann.status.host)
        assertEquals("Show - Episode 5", ann.status.members[1].label)
        assertEquals(EpisodeKey(1, "5"), ann.status.members[1].episode)
        bo.press(false)
        clock.advance(4_000)
        assertFalse(ann.player.playing)
        ann.session.setPlaying(true)
        clock.advance(4_000)
        together(ann.player, bo.player, 2_600)
        assertTrue(bo.player.playing)
        bo.seek(800_000)
        clock.advance(6_000)
        assertTrue(ann.player.positionMs > 800_000)
        together(ann.player, bo.player, 2_600)
        // the host closes: we stay as we are
        bo.leave()
        clock.advance(20_000)
        assertTrue(ann.player.playing)
        assertEquals(RoomStatus.Phase.JOINED, ann.status.phase)
    }

    @Test
    fun `a Dartotsu guest follows us and its requests are done`() {
        val ann = Ours().join()
        clock.advance(2_000)
        val cy = Dartotsu("Cy", host = false).join()
        clock.advance(6_000)
        together(ann.player, cy.player, 1_000)
        assertEquals(0, ann.player.seeks)
        ann.session.setPlaying(false)
        clock.advance(2_000)
        together(ann.player, cy.player, 1_000)
        cy.press(true)
        clock.advance(2_000)
        assertTrue(ann.player.playing)
        cy.press(false)
        clock.advance(2_000)
        assertFalse(ann.player.playing)
        together(ann.player, cy.player, 1_000)
        // two changes at once: the server would drop the second while the first is on its way
        ann.session.seekTo(900_000)
        ann.session.setPlaying(true)
        clock.advance(8_000)
        assertTrue(ann.player.positionMs > 900_000)
        together(ann.player, cy.player, 1_000)
        assertTrue(ann.session.chat.value.isEmpty())
    }

    @Test
    fun `a Dartotsu host rules, we ask and may pause for ourselves`() {
        val cy = Dartotsu("Cy", host = true, startMs = 300_000).join()
        clock.advance(3_000)
        val ann = Ours(startMs = 0).join()
        clock.advance(6_000)
        assertEquals("Cy", ann.status.host)
        together(ann.player, cy.player, 1_000)
        assertTrue(ann.session.seekTo(900_000))
        assertTrue(ann.session.setPlaying(false))
        clock.advance(10_000)
        assertEquals(listOf("R:pause"), cy.side)
        assertFalse(ann.player.playing)
        assertTrue(cy.player.playing)
        ann.session.setPlaying(true)
        clock.advance(5_000)
        together(ann.player, cy.player, 1_000)
        cy.press(false)
        clock.advance(2_000)
        together(ann.player, cy.player, 1_000)
        ann.session.setPlaying(true)
        clock.advance(2_000)
        assertEquals("R:resume", cy.side.last())
        assertFalse(ann.player.playing)
        cy.press(true)
        clock.advance(2_000)
        assertTrue(ann.player.playing)
        // the host closes the room for its own guests; ours goes on and is free again
        cy.close()
        clock.advance(3_000)
        assertNull(ann.status.host)
        assertEquals(RoomStatus.Phase.JOINED, ann.status.phase)
        assertTrue(ann.session.setPlaying(false))
        assertFalse(ann.player.playing)
        assertTrue(ann.session.chat.value.isEmpty())
    }

    @Test
    fun `chat goes both ways as plain text`() {
        val ann = Ours().join()
        assertFalse(ann.session.say("too early"))
        clock.advance(2_000)
        val bo = Dantotsu("Bo", host = false).join()
        clock.advance(2_000)
        assertTrue(ann.session.say(" hello\nall "))
        assertFalse(ann.session.say("  "))
        assertFalse(ann.session.say("~dt1|1|0|1|X:close"))
        bo.send { put("Chat", "hi\u202E Ann") }
        clock.advance(500)
        assertEquals(listOf("hello all", "hi Ann"), bo.chat.map { WatchPartyText.cleanText(it, 50) })
        assertEquals(listOf(RoomChat(1, "Ann", "hello all", true), RoomChat(2, "Bo", "hi Ann", false)), ann.session.chat.value)
        repeat(200) { i -> bo.send { put("Chat", "$i") } }
        clock.advance(500)
        assertEquals(50, ann.session.chat.value.size)
        assertEquals("199", ann.session.chat.value.last().text)
        ann.session.leave()
        assertTrue(ann.session.chat.value.isEmpty())
    }

    @Test
    fun `a server with a password`() {
        server.password = "5f4dcc3b5aa765d61d8327deb882cf99"
        val ann = Ours().join("password")
        clock.advance(2_000)
        assertEquals(RoomStatus.Phase.JOINED, ann.status.phase)
        // also after a lost connection
        server.drop(server.client("Ann"))
        clock.advance(4_000)
        assertEquals(RoomStatus.Phase.JOINED, ann.status.phase)
        ann.join("wrong")
        clock.advance(2_000)
        assertEquals(Problem.Refused("Wrong password supplied"), ann.status.problem)
    }
}
