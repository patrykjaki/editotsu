package ani.dantotsu.together

import ani.dantotsu.together.SyncplayMessages.Incoming
import ani.dantotsu.together.SyncplayMessages.parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncplayMessagesTest {
    private fun state(playstate: String, rest: String = "") =
        parse("""{"State":{"playstate":{$playstate}$rest}}""", "r").single() as Incoming.State

    @Test
    fun `a room state is read`() {
        val s = state(
            """"position":12.5,"paused":false,"doSeek":true,"setBy":"Bo"""",
            ""","ping":{"latencyCalculation":1700000000.25,"clientLatencyCalculation":3.5},"ignoringOnTheFly":{"server":2,"client":1}""",
        )
        assertEquals(Incoming.State(12_500, false, true, "Bo", 1700000000.25, 3.5, 2, 1), s)
    }

    @Test
    fun `impossible numbers are dropped`() {
        for (bad in listOf("-1", "NaN", "\"NaN\"", "\"Infinity\"", "1e999", "1e300", "43201", "\"12\"", "[1]", "null", "{}")) {
            val s = parse("""{"State":{"playstate":{"position":$bad,"paused":false}}}""", "r")
            assertTrue(bad, s.all { it is Incoming.State && it.positionMs == null })
        }
        for (bad in listOf("-5", "99999999999", "0", "1.5", "\"x\""))
            assertNull(bad, state(""""position":1""", ""","ignoringOnTheFly":{"server":$bad}""").serverIgnoring)
        assertNull(state(""""position":1,"paused":"yes"""").paused)
    }

    @Test
    fun `broken lines never throw`() {
        for (line in listOf("", "{", "null", "[]", "\"x\"", "{\"State\":5}", "{\"State\":{}}", "{\"Set\":{\"user\":{\"a\":1}}}", "{\"List\":[]}",
            "{\"Hello\":[]}", "{\"Chat\":\"x\"}", "{\"Set\":{\"ready\":{\"username\":null,\"isReady\":true}}}", "\u0000", "{\"a\":\"\\ud800\"}"))
            assertTrue(line, parse(line, "r").all { it is Incoming.State && it.positionMs == null })
    }

    @Test
    fun `deep and long lines are refused before they are read`() {
        val deep = 7_000
        assertTrue(parse("{\"State\":" + "[".repeat(deep) + "]".repeat(deep) + "}", "r").isEmpty())
        assertTrue(parse("{\"State\":" + "{\"a\":".repeat(3_000) + "1" + "}".repeat(3_001), "r").isEmpty())
        assertTrue(parse("""{"Chat":{"username":"a","message":"${"x".repeat(SyncplayMessages.MAX_LINE)}"}}""", "r").isEmpty())
        // brackets inside text are not depth
        val chat = parse("""{"Chat":{"username":"a","message":"${"[".repeat(100)}\"{"}}""", "r")
        assertEquals(1, chat.size)
    }

    @Test
    fun `members of our room only, with a limit`() {
        val list = """{"List":{"r":{"Al":{"file":{"name":"n","duration":60},"isReady":true},"Bo":{"file":{},"isReady":null}},"other":{"C":{}}}}"""
        val members = (parse(list, "r").single() as Incoming.Members).members
        assertEquals(listOf("Al", "Bo"), members.map { it.name })
        assertEquals(SyncplayMessages.File("n", 60_000), members[0].file)
        assertNull(members[1].isReady)
        val many = (1..500).joinToString(",") { "\"m$it\":{}" }
        assertEquals(SyncplayMessages.MAX_MEMBERS, (parse("""{"List":{"r":{$many}}}""", "r").single() as Incoming.Members).members.size)
        assertTrue(parse("""{"Set":{"user":{"${"n".repeat(65)}":{},"":{}}}}""", "r").isEmpty())
    }

    @Test
    fun `server errors are cleaned`() =
        assertEquals(Incoming.Error("Not allowed here"), parse("{\"Error\":{\"message\":\"Not\\nallowed \\u202ehere\"}}", "r").single())

    @Test
    fun `what we send is one line and has no place for a link`() {
        for (line in listOf(SyncplayMessages.hello("a\n", "r"), SyncplayMessages.file("x\r\ny", 1), SyncplayMessages.ready(true), SyncplayMessages.list())) {
            assertTrue(line.endsWith("\r\n"))
            assertFalse(line.dropLast(2).any { it == '\n' || it == '\r' })
        }
        assertEquals("{\"Set\":{\"file\":{\"name\":\"a\",\"duration\":1.5,\"size\":0}}}\r\n", SyncplayMessages.file("a", 1_500))
    }
}
