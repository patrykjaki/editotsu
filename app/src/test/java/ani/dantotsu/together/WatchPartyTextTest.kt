package ani.dantotsu.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchPartyTextTest {
    private val server = RoomServer("watch.example.org", 8999)

    @Test
    fun `a link brings back its room and server`() {
        val room = WatchPartyText.newRoomName { it - 1 }
        assertEquals(16, room.length)
        val invite = WatchPartyText.parseInvite(WatchPartyText.inviteLink(room, server))
        assertEquals(WatchPartyText.Invite(room, server), invite)
        assertEquals("dartotsu://together?room=$room&server=watch.example.org%3A8999", WatchPartyText.inviteLink(room, server))
        val odd = "a&b=c%d+é"
        assertEquals(odd, WatchPartyText.parseInvite(WatchPartyText.inviteLink(odd, server))?.room)
    }

    @Test
    fun `a link without a server means the usual one, a bare name none`() {
        for (text in listOf("abc", " abc\n")) assertEquals(WatchPartyText.Invite("abc", null), WatchPartyText.parseInvite(text))
        assertEquals("dartotsu://together?room=abc", WatchPartyText.inviteLink("abc", RoomServer.LINK_DEFAULT))
        val expected = WatchPartyText.Invite("abc", RoomServer.LINK_DEFAULT)
        for (text in listOf("dantotsu://together?room=abc", "DARTOTSU://Together/abc", "editotsu://together/?room=abc&server="))
            assertEquals(text, expected, WatchPartyText.parseInvite(text))
    }

    @Test
    fun `broken and foreign links are refused`() {
        for (text in listOf(null, "", "a  b", "a\u202Eb", "x".repeat(65), "https://together?room=abc", "editotsu://other?room=abc",
            "editotsu://together", "editotsu://together?room=%zz", "editotsu://together?room=a%2", "editotsu://together?room=%0A",
            "editotsu://together?room=abc&server=a:b:c", "editotsu://together?room=" + "a".repeat(5000)))
            assertNull(text, WatchPartyText.parseInvite(text))
    }

    @Test
    fun `a link can't point into the local network`() {
        for (host in listOf("localhost", "router", "nas.local", "x.lan", "127.0.0.1", "127.1", "2130706433", "0x7f.1", "0177.0.0.1", "10.0.0.1",
            "172.20.1.1", "192.168.1.1", "169.254.1.1", "100.64.0.1", "224.0.0.1", "256.1.1.1", "[::1]", "[::ffff:10.0.0.1]", "[fe80::1]", "[fd00::1]"))
            assertNull(host, WatchPartyText.parseInvite("editotsu://together?room=abc&server=$host"))
        for (host in listOf("watch.example.org", "8.8.8.8", "[2001:db8::1]"))
            assertTrue(host, WatchPartyText.parseInvite("editotsu://together?room=abc&server=$host:1234") != null)
    }

    @Test
    fun `servers are read with and without a port`() {
        assertEquals(server, RoomServer.parse(" Watch.Example.org "))
        assertEquals(RoomServer("192.168.1.5", 80), RoomServer.parse("192.168.1.5:80"))
        assertEquals("[2001:db8::1]:8999", RoomServer.parse("[2001:db8::1]").toString())
        for (text in listOf(null, "", "a b", "a:0", "a:70000", "a:x", "a:1:2", "[::1", "-a", "a@b", "ex\u0430mple.org"))
            assertNull(text, RoomServer.parse(text))
    }

    @Test
    fun `episode numbers are normalised`() {
        val key = EpisodeKey(1, "5")
        assertEquals(key, EpisodeKey.of(1, "05"))
        assertEquals(key, EpisodeKey.of(1, " 5.0 "))
        assertEquals("12.5", EpisodeKey.of(1, "12.50")?.episode)
        assertEquals("0", EpisodeKey.of(1, "00")?.episode)
        for (bad in listOf("five", "5/6", "", "-1", "٥", "123456")) assertNull(bad, EpisodeKey.of(1, bad))
        assertNull(EpisodeKey.of(0, "5"))
    }

    @Test
    fun `the file name carries title and tag, never more`() {
        val key = EpisodeKey(21, "5")
        val name = WatchPartyText.fileName("One\nPiece", "5", key)
        assertEquals("One Piece - Episode 5 [al:21 ep:5]", name)
        assertEquals(key, WatchPartyText.parseTag(name))
        assertEquals("One Piece - Episode 5", WatchPartyText.describe(name))
        assertEquals("Episode 5", WatchPartyText.fileName("", "5", null))
        assertEquals(key, WatchPartyText.parseTag(WatchPartyText.fileName("[al:9 ep:9]", "5", key)))
        assertNull(WatchPartyText.parseTag("[al:0 ep:5]"))
        assertEquals("Show - Episode 2", WatchPartyText.describe("Show - Episode 2 [dt|h|a1B2]"))
        assertNull(WatchPartyText.describe("[al:1 ep:2]"))
    }

    @Test
    fun `remote text is one clean line`() {
        assertEquals("a b", WatchPartyText.cleanText(" a\n\t\u202Eb\u0000 ", 10))
        assertEquals("ab", WatchPartyText.cleanText("a\u200B\u2066b", 10))
        assertEquals("abc", WatchPartyText.cleanText("abcdef", 3))
        assertEquals("ab", WatchPartyText.cleanText("ab😀", 3))
        assertEquals("", WatchPartyText.cleanText("\n \u200B", 3))
        assertFalse(WatchPartyText.cleanText("x".repeat(1_000_000), 20).length > 20)
    }
}
