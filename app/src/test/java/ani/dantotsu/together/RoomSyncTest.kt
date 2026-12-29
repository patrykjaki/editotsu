package ani.dantotsu.together

import ani.dantotsu.together.SyncplayMessages.Incoming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomSyncTest {
    private fun state(position: Long? = 10_000, paused: Boolean? = false, server: Int? = null, client: Int? = null, sent: Double? = null, time: Double? = null) =
        Incoming.State(position, paused, false, "Bo", time, sent, server, client)

    private val mine = Report(1_000, playing = true)

    @Test
    fun `half the travel time is added while playing`() {
        val sync = RoomSync()
        assertEquals(10_100L, sync.receive(state(sent = 1.0), 1_200)?.positionMs)
        assertEquals(10_000L, sync.receive(state(paused = true), 1_300)?.positionMs)
        sync.receive(state(sent = 99.0), 1_400) // an answer from the future
        assertEquals(200, sync.rttMs)
    }

    @Test
    fun `older states can't undo a change made here`() {
        val sync = RoomSync()
        assertTrue("\"client\":1" in sync.change(mine, 0))
        assertNull(sync.receive(state(), 10))
        assertFalse("playstate" in sync.reply(mine, 10))
        assertNotNull(sync.receive(state(client = 1), 20))
        assertTrue("playstate" in sync.reply(mine, 20))
    }

    @Test
    fun `two quick changes wait for the second answer`() {
        val sync = RoomSync()
        sync.change(mine, 0)
        assertTrue("playstate" in sync.change(mine, 1))
        assertNull(sync.receive(state(client = 1), 10))
        assertNotNull(sync.receive(state(client = 2), 20))
    }

    @Test
    fun `someone else's change wins and is confirmed once`() {
        val sync = RoomSync()
        sync.change(mine, 0)
        assertNotNull(sync.receive(state(server = 3), 10))
        assertTrue("\"server\":3" in sync.reply(mine, 10))
        assertFalse("ignoringOnTheFly" in sync.reply(mine, 11))
    }

    @Test
    fun `the server's time is echoed once and incomplete states are not used`() {
        val sync = RoomSync()
        assertNull(sync.receive(state(position = null, time = 5.5), 0))
        assertNull(sync.receive(state(paused = null, time = 5.5), 0))
        assertTrue("\"latencyCalculation\":5.5" in sync.reply(null, 0))
        assertFalse("latencyCalculation\":5.5" in sync.reply(null, 0))
    }
}
