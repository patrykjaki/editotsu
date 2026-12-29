package ani.dantotsu.together

import ani.dantotsu.together.RoomStatus.Phase
import ani.dantotsu.together.jvm.jvmMd5
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomSessionTest {
    private val clock = FakeClock()
    private val server = FakeServer(clock)
    private val address = RoomServer("watch.example.org", 8999)

    private inner class Person(val name: String, startMs: Long = 0, episode: String = "5", playing: Boolean = true, val wall: FakePlayer = FakePlayer(clock, startMs)) {
        val session = RoomSession(server, clock, ::jvmMd5) { _, _ -> null }
        val player get() = wall
        val status get() = session.status.value

        init {
            wall.changed = { session.playerChanged() }
            wall.setPlaying(playing)
            open(episode)
        }

        fun open(episode: String) = session.attach(wall, RoomEpisode("Show", episode, EpisodeKey.of(1, episode)))
        fun join() = apply { session.join(address, FakeServer.ROOM, name, publicOnly = false) }
        /** What the play button does. */
        fun press(playing: Boolean) { if (!session.setPlaying(playing)) wall.setPlaying(playing) }
    }

    private fun together(a: Person, b: Person, withinMs: Long = 600) {
        val gap = abs(a.player.positionMs - b.player.positionMs)
        assertTrue("gap of $gap ms", gap <= withinMs)
        assertEquals(a.player.playing, b.player.playing)
    }

    /** Ann created the room at 5:00, Bo opened the same episode at the start. */
    private fun pair(): Pair<Person, Person> {
        val ann = Person("Ann", startMs = 300_000).join()
        clock.advance(3_000)
        val bo = Person("Bo").join()
        clock.advance(4_000)
        return ann to bo
    }

    @Test
    fun `creating a room changes nothing for the one who made it`() {
        val ann = Person("Ann", startMs = 300_000).join()
        assertEquals(Phase.CONNECTING, ann.status.phase)
        clock.advance(10_000)
        assertEquals(Phase.JOINED, ann.status.phase)
        assertEquals(310_000, ann.player.positionMs)
        assertEquals(0, ann.player.seeks)
        assertTrue(server.playing)
    }

    @Test
    fun `who joins later goes to the room, not the room to them`() {
        val (ann, bo) = pair()
        together(ann, bo)
        assertEquals(0, ann.player.seeks)
        assertEquals(1, bo.player.seeks)
        assertEquals(listOf("Bo", "Ann"), bo.status.members.map { it.name })
        assertEquals("Show - Episode 5", bo.status.members[1].label)
        assertFalse(bo.status.members[1].elsewhere)
    }

    @Test
    fun `joining a paused room pauses`() {
        val ann = Person("Ann", startMs = 300_000, playing = false).join()
        clock.advance(3_000)
        val bo = Person("Bo").join()
        clock.advance(4_000)
        assertFalse(bo.player.playing)
        assertEquals(300_000, bo.player.positionMs)
        together(ann, bo)
    }

    @Test
    fun `pause and play reach everyone, from either side`() {
        val (ann, bo) = pair()
        ann.press(false)
        clock.advance(500)
        assertFalse(bo.player.playing)
        clock.advance(5_000)
        together(ann, bo)
        bo.press(true)
        clock.advance(500)
        assertTrue(ann.player.playing)
        clock.advance(20_000)
        together(ann, bo)
    }

    @Test
    fun `two people pressing at once end on the same state`() {
        val (ann, bo) = pair()
        ann.press(false)
        bo.session.seekTo(60_000)
        clock.advance(6_000)
        together(ann, bo)
    }

    @Test
    fun `presses in quick succession all count`() {
        val (ann, bo) = pair()
        ann.press(false)
        ann.press(true)
        ann.session.seekTo(900_000)
        ann.press(true)
        clock.advance(6_000)
        assertTrue(ann.player.playing)
        assertTrue(ann.player.positionMs in 904_000..906_500)
        together(ann, bo)
        ann.press(true)
        ann.press(false)
        clock.advance(3_000)
        assertFalse(ann.player.playing)
        together(ann, bo)
    }

    @Test
    fun `a seek waits until the other has loaded`() {
        val (ann, bo) = pair()
        bo.player.loadMs = 6_000
        assertTrue(ann.session.seekTo(900_000))
        clock.advance(3_000)
        assertFalse(ann.player.playing)
        assertEquals(listOf("Bo"), ann.status.waitingFor)
        assertEquals(900_000, ann.player.positionMs)
        clock.advance(4_000)
        assertTrue(ann.player.playing)
        assertTrue(ann.status.waitingFor.isEmpty())
        clock.advance(3_000)
        together(ann, bo)
    }

    @Test
    fun `pressing play while waiting starts anyway, and waiting has an end`() {
        val (ann, bo) = pair()
        bo.player.loadMs = 100_000
        ann.session.seekTo(900_000)
        clock.advance(3_000)
        ann.press(true)
        assertTrue(ann.player.playing)
        assertTrue(ann.status.waitingFor.isEmpty())
        // Bo never got ready for that one, so the next seek doesn't wait for Bo again
        ann.session.seekTo(100_000)
        clock.advance(2_000)
        assertTrue(ann.player.playing)
        ann.press(false)
        clock.advance(1_000)
        ann.press(true)
        clock.advance(29_000)
        assertFalse(ann.player.playing)
        clock.advance(1_500)
        assertTrue(ann.player.playing)
    }

    @Test
    fun `quick steps add up to one place`() {
        val (ann, bo) = pair()
        val from = ann.player.positionMs
        repeat(3) { assertTrue(ann.session.seekBy(10_000)); clock.advance(200) }
        clock.advance(5_000)
        together(ann, bo)
        assertTrue(ann.player.positionMs in from + 30_000..from + 36_000)
    }

    @Test
    fun `loading in the middle stops only the one who loads`() {
        val (ann, bo) = pair()
        val seeks = ann.player.seeks
        bo.player.load(false)
        clock.advance(8_000)
        assertTrue(ann.player.playing)
        assertEquals(seeks, ann.player.seeks)
        assertEquals(1f, ann.player.speed)
        assertEquals(false, ann.status.members[1].ready)
        bo.player.load(true)
        clock.advance(5_000)
        together(ann, bo)
    }

    @Test
    fun `a call pauses one phone only and doesn't get overridden`() {
        val (ann, bo) = pair()
        bo.player.held = true
        val at = bo.player.positionMs
        clock.advance(20_000)
        assertTrue(ann.player.playing)
        assertEquals(at, bo.player.positionMs)
        bo.player.held = false
        clock.advance(5_000)
        together(ann, bo)
    }

    @Test
    fun `a small gap closes without a seek`() {
        val (ann, bo) = pair()
        val seeks = ann.player.seeks + bo.player.seeks
        bo.player.load(false)
        clock.advance(2_000)
        bo.player.load(true)
        var nudged = false
        repeat(60) {
            clock.advance(1_000)
            nudged = nudged || ann.player.speed != 1f || bo.player.speed != 1f
        }
        together(ann, bo)
        assertTrue(nudged)
        assertEquals(seeks, ann.player.seeks + bo.player.seeks)
        assertEquals(1f, ann.player.speed)
    }

    @Test
    fun `a source that can't keep up is left alone and drags nobody back`() {
        val (ann, bo) = pair()
        // every jump takes longer to load than the gap it should close
        bo.player.loadMs = 7_000
        bo.player.load(false)
        clock.advance(8_000)
        bo.player.load(true)
        val before = ann.player.positionMs
        clock.advance(120_000)
        assertTrue(bo.status.behind)
        assertTrue(bo.player.seeks <= 5)
        assertEquals(0, ann.player.seeks)
        assertTrue(ann.player.positionMs >= before + 118_000)
        bo.player.loadMs = 300
        bo.session.catchUp()
        clock.advance(6_000)
        together(ann, bo)
        assertFalse(bo.status.behind)
    }

    @Test
    fun `own speed is put aside in the room and comes back`() {
        val ann = Person("Ann")
        ann.player.ownSpeed = 1.5f
        ann.player.setSpeed(null)
        ann.join()
        clock.advance(3_000)
        assertEquals(1f, ann.player.speed)
        ann.player.speedHeld = true
        ann.player.setSpeed(2f)
        clock.advance(2_000)
        assertEquals(2f, ann.player.speed)
        ann.player.speedHeld = false
        ann.session.leave()
        assertEquals(1.5f, ann.player.speed)
        assertFalse(ann.session.seekBy(1_000))
    }

    @Test
    fun `going ahead alone doesn't take the room along, following does`() {
        val (ann, bo) = pair()
        ann.player.seekTo(0)
        ann.open("6")
        clock.advance(10_000)
        assertTrue(bo.player.positionMs > 300_000)
        assertTrue(bo.status.members[1].elsewhere)
        assertFalse("Ann's button is her own now", ann.session.setPlaying(false))
        assertTrue(ann.player.positionMs in 8_000..10_500)
        bo.player.seekTo(700_000) // an old resume position
        bo.open("6")
        clock.advance(6_000)
        together(ann, bo)
        assertTrue(ann.player.positionMs < 30_000)
        assertTrue(bo.session.setPlaying(false))
        clock.advance(500)
        assertFalse(ann.player.playing)
    }

    @Test
    fun `three people, one leaves for another episode`() {
        val (ann, bo) = pair()
        val cy = Person("Cy").join()
        clock.advance(4_000)
        cy.open("9")
        cy.player.seekTo(5_000)
        clock.advance(20_000)
        together(ann, bo)
        assertTrue(ann.player.positionMs > 300_000)
        ann.press(false)
        clock.advance(500)
        assertFalse(bo.player.playing)
        assertTrue(cy.player.playing)
    }

    @Test
    fun `a lost connection comes back, playback goes on meanwhile`() {
        val (ann, bo) = pair()
        val seeks = bo.player.seeks
        server.drop(server.client("Bo"))
        server.refuse = CloseReason.LOST
        clock.advance(2_500)
        assertEquals(Phase.RECONNECTING, bo.status.phase)
        assertFalse(bo.session.setPlaying(true))
        assertTrue(bo.player.playing)
        server.refuse = null
        clock.advance(12_000)
        assertEquals(Phase.JOINED, bo.status.phase)
        assertEquals(seeks, bo.player.seeks)
        assertEquals("Show - Episode 5", ann.status.members[1].label)
        together(ann, bo)
    }

    @Test
    fun `retries slow down and stop after five minutes`() {
        val ann = Person("Ann").join()
        clock.advance(60_000)
        server.refuse = CloseReason.LOST
        server.drop(server.client("Ann"))
        clock.advance(280_000)
        assertEquals(Phase.RECONNECTING, ann.status.phase)
        clock.advance(40_000)
        assertEquals(Phase.NONE, ann.status.phase)
        assertEquals(Problem.ConnectionLost, ann.status.problem)
        assertTrue("${server.opened}", server.opened in 10..16)
        val opened = server.opened
        clock.advance(600_000)
        assertEquals(opened, server.opened)
        assertTrue(ann.player.playing)
    }

    @Test
    fun `a server that can't be reached is given up on soon`() {
        server.refuse = CloseReason.LOST
        val ann = Person("Ann").join()
        clock.advance(20_000)
        assertEquals(Problem.CannotConnect, ann.status.problem)
        server.refuse = null
        server.silent = true
        ann.join()
        assertNull(ann.status.problem)
        clock.advance(60_000)
        assertEquals(Problem.CannotConnect, ann.status.problem)
    }

    @Test
    fun `refusals are final`() {
        for ((reason, problem) in listOf(CloseReason.NO_ENCRYPTION to Problem.NoEncryption, CloseReason.BAD_CERTIFICATE to Problem.BadCertificate, CloseReason.PRIVATE_ADDRESS to Problem.PrivateAddress)) {
            server.refuse = reason
            val opened = server.opened
            val ann = Person("Ann").join()
            clock.advance(60_000)
            assertEquals(problem, ann.status.problem)
            assertEquals(opened + 1, server.opened)
        }
        server.refuse = null
        val ann = Person("Ann").join()
        clock.advance(1_000)
        server.client("Ann").give("""{"Error":{"message":"full\n"}}""")
        clock.advance(60_000)
        assertEquals(Problem.Refused("full"), ann.status.problem)
        assertTrue(server.clients.isEmpty())
    }

    @Test
    fun `leaving is silent and final`() {
        val (ann, bo) = pair()
        bo.session.leave()
        clock.advance(1_000)
        assertEquals(RoomStatus(), bo.status)
        assertEquals(1, ann.status.members.size)
        clock.advance(60_000)
        assertEquals(Phase.NONE, bo.status.phase)
        assertTrue(bo.player.playing)
    }

    @Test
    fun `the room waits a minute for the next player`() {
        val (ann, bo) = pair()
        bo.session.detach(bo.player)
        clock.advance(30_000)
        assertEquals(Phase.JOINED, bo.status.phase)
        assertTrue(ann.player.playing)
        assertEquals(0, ann.player.seeks)
        bo.open("5")
        clock.advance(5_000)
        together(ann, bo)
        bo.session.detach(bo.player)
        clock.advance(61_000)
        assertEquals(Phase.NONE, bo.status.phase)
    }

    @Test
    fun `the taken name the server hands out is ours`() {
        Person("Ann", startMs = 300_000).join()
        clock.advance(3_000)
        val second = Person("Ann").join()
        clock.advance(4_000)
        assertEquals(listOf("Ann_", "Ann"), second.status.members.map { it.name })
        assertEquals(listOf(true, false), second.status.members.map { it.isMe })
    }

    @Test
    fun `hostile lines change nothing`() {
        val (ann, _) = pair()
        val client = server.client("Ann")
        val before = ann.status
        for (line in listOf(
            "{", "[".repeat(16_000), """{"State":{"playstate":{"position":1e999,"paused":false,"doSeek":true,"setBy":"Bo"}}}""",
            """{"State":{"playstate":{"position":-5,"paused":true,"setBy":"Bo"}}}""", """{"Set":{"user":{"Eve":{"room":{"name":"other"},"event":{"joined":true}}}}}""",
            """{"Set":{"ready":{"username":"Eve","isReady":false}}}""", """{"Chat":{"username":"Eve","message":"~dt1|a|0|1|S:AAAA"}}""", """{"Hello":{"username":"Eve","room":{"name":"x"}}}""",
        )) client.give(line)
        clock.advance(500)
        assertEquals(before, ann.status)
        for (i in 1..500) client.give("""{"Set":{"user":{"m$i":{"room":{"name":"${FakeServer.ROOM}"},"event":{"joined":true}}}}}""")
        clock.advance(500)
        assertTrue(ann.status.members.size <= SyncplayMessages.MAX_MEMBERS + 1)
        assertTrue(ann.player.playing)
    }

    @Test
    fun `nothing about the source is sent`() {
        val (ann, _) = pair()
        ann.session.seekTo(5_000)
        clock.advance(3_000)
        val lines = server.client("Ann").sent
        assertTrue(lines.all { it.startsWith("{\"Hello\"") || it.startsWith("{\"Set\"") || it.startsWith("{\"State\"") || it.startsWith("{\"List\"") })
        assertEquals(1, lines.count { "\"file\"" in it })
    }

    @Test
    fun `an episode of 24 minutes stays together`() {
        for (delay in listOf(20L, 150L, 400L)) {
            val fresh = RoomSessionTest()
            fresh.server.delayMs = delay
            val (ann, bo) = fresh.pair()
            // Bo's phone runs a little slower and stops to load now and then
            bo.player.delivery = 0.995
            var close = 0
            val seconds = 1_080
            repeat(seconds) { s ->
                if (s % 200 == 100) bo.player.load(false)
                if (s % 200 == 102) bo.player.load(true)
                fresh.clock.advance(1_000)
                if (abs(ann.player.positionMs - bo.player.positionMs) <= 800) close++
            }
            assertTrue("$delay ms: $close of $seconds", close >= seconds * 0.8)
            assertTrue("$delay ms: ${ann.player.seeks + bo.player.seeks} seeks", ann.player.seeks + bo.player.seeks <= 3)
        }
    }
}
