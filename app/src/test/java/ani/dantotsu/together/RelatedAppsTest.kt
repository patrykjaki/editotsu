package ani.dantotsu.together

import ani.dantotsu.together.SyncplayMessages.Incoming
import ani.dantotsu.together.SyncplayMessages.parse
import ani.dantotsu.together.jvm.JvmUnpack
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lines, names and links as Dantotsu and Dartotsu write and read them (their code of December 2026). */
class RelatedAppsTest {
    // how they read a name
    private val dantotsuTag = Regex("""\[dt\|([hg])\|([a-fA-F0-9]+)]""")
    private val dartotsuTag = Regex("""\s*\[dt\|([hg])\|([0-9a-f]{8})\]\s*$""")

    private val dantotsuName = "Frieren - Episode 5 [dt|h|3fa9c01b]"
    private val dartotsuName = "Frieren - Episode 5 [dt|g|0cc175b9]"
    private val key = EpisodeKey(154587, "5")

    @Test
    fun `their members, with and without a length`() {
        val list = """{"List":{"dt-1a2b3c":{"Bo":{"position":0,"file":{"name":"$dantotsuName","size":1024},"controller":false,"isReady":true,"features":{"chat":true}},""" +
            """"Cy":{"position":0,"file":{"name":"$dartotsuName","duration":1440.021,"size":0},"controller":false,"isReady":null,"features":{}},""" +
            """"Di":{"position":0,"file":{},"controller":false,"isReady":null,"features":[]}}}}"""
        val members = (parse(list, "dt-1a2b3c").single() as Incoming.Members).members
        assertEquals(listOf("Bo", "Cy", "Di"), members.map { it.name })
        assertEquals(SyncplayMessages.File(dantotsuName, 0), members[0].file)
        assertEquals(1_440_021L, members[1].file?.durationMs)
        assertEquals(true, members[0].isReady)
        assertNull(members[1].isReady)
        val update = parse("""{"Set":{"user":{"Bo":{"room":{"name":"dt-1a2b3c"},"file":{"name":"$dantotsuName","size":1024}}}}}""", "dt-1a2b3c")
        assertEquals(Incoming.User("Bo", "dt-1a2b3c", SyncplayMessages.File(dantotsuName, 0), left = false), update.single())
    }

    @Test
    fun `our name reads well there and doesn't look like a host's`() {
        val name = WatchPartyText.fileName("Frieren", "5", key)
        assertNull(dantotsuTag.find(name))
        assertNull(dartotsuTag.find(name))
        assertTrue(name.startsWith("Frieren - Episode 5"))
        assertNull(WatchPartyText.parseHostTag(name))
    }

    @Test
    fun `their names tell who opened the room and which episode it is`() {
        assertEquals(true, WatchPartyText.parseHostTag(dantotsuName))
        assertEquals(false, WatchPartyText.parseHostTag(dartotsuName))
        assertNull(WatchPartyText.parseHostTag(null))
        for (name in listOf(dantotsuName, dartotsuName, "frieren - 5", "Frieren Ep 05: The one", "Frieren - E5", "Frieren: Episode 5 - 10 Years Later"))
            assertEquals(name, key, WatchPartyText.guessEpisode(name, "Frieren", 154587))
        for (name in listOf(null, "Frieren", "Sousou no Frieren - Episode 5", "Frieren 2 - Episode 5", "Frieren 2 - 5", "Frieren 2nd Season - 5", "Frieren - Episode five", "Browsing Dantotsu [dt|g|3fa9c01b]"))
            assertNull(name, WatchPartyText.guessEpisode(name, "Frieren", 154587))
        assertNull(WatchPartyText.guessEpisode("5", "", 154587))
        assertNull(WatchPartyText.describe("Browsing Dantotsu [dt|g|3fa9c01b]"))
    }

    @Test
    fun `states and readiness`() {
        val state = """{"State":{"ping":{"latencyCalculation":1798500000.12,"serverRtt":0.08,"clientLatencyCalculation":1.05},""" +
            """"playstate":{"position":301.5,"paused":true,"doSeek":false,"setBy":"Bo"},"ignoringOnTheFly":{"server":1}}}"""
        assertEquals(Incoming.State(301_500, true, false, "Bo", 1798500000.12, 1.05, 1, null), parse(state, "r").single())
        assertEquals(Incoming.Ready("Bo", true), parse("""{"Set":{"ready":{"username":"Bo","isReady":true,"manuallyInitiated":false}}}""", "r").single())
        // a member of an app that never says
        assertTrue(parse("""{"Set":{"ready":{"username":"Cy","isReady":null,"manuallyInitiated":false}}}""", "r").isEmpty())
    }

    @Test
    fun `the greeting has what a server and both apps look at, and the password only as its hash`() {
        val line = SyncplayMessages.hello("edi-ab12", "movie night", "5f4dcc3b5aa765d61d8327deb882cf99")
        for (part in listOf(""""username":"edi-ab12"""", """"room":{"name":"movie night"}""", """"password":"5f4dcc3b5aa765d61d8327deb882cf99"""",
            """"version":"1.2.255"""", """"realversion":"1.7.3"""", """"chat":true""", """"readiness":true""")) assertTrue(part, part in line)
        assertFalse("password" in SyncplayMessages.hello("a", "r"))
    }

    @Test
    fun `chat is a plain string`() {
        assertEquals("{\"Chat\":\"hi \\\"all\\\"\"}\r\n", SyncplayMessages.chat("hi \"all\""))
        assertEquals(Incoming.Chat("Bo", "hi"), parse("""{"Chat":{"message":"hi","username":"Bo"}}""", "r").single())
    }

    private fun packed(json: String) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(json.toByteArray()) } }.toByteArray()

    private fun ShareReader.pieces(payload: String, size: Int): ShareReader.Side? {
        val parts = payload.chunked(size)
        return parts.mapIndexed { i, part -> add("Bo", "~dt1|a1b2|$i|${parts.size}|$part", 0) }.last()
    }

    @Test
    fun `shares of both apps give the title and never the link`() {
        val noise = (1..400).joinToString("") { ('a' + (it * it * 7 + it / 3) % 26).toString() }
        val dantotsu = """{"i":"Frieren","n":"Episode 5","v":"https://video.example/$noise","h":{"Referer":"https://video.example"},"s":[{"f":"https://video.example/s.vtt","l":"en"}]}"""
        assertEquals(ShareReader.SharedTitle("Frieren", "Episode 5"),
            ShareReader(JvmUnpack).pieces("S:" + Base64.getUrlEncoder().withoutPadding().encodeToString(packed(dantotsu)), 180))
        val dartotsu = """{"i":"0cc175b9","n":"Frieren - Episode 5","v":{"title":"1080p","url":"https://video.example/$noise","quality":"1080","headers":{"Referer":"x"},"subtitles":null,"audios":null}}"""
        assertEquals(ShareReader.SharedTitle("", "Frieren - Episode 5"),
            ShareReader(JvmUnpack).pieces("S:" + Base64.getUrlEncoder().encodeToString(packed(dartotsu)), 110))
    }

    @Test
    fun `requests count, the rest of their side messages means nothing`() {
        val reader = ShareReader(JvmUnpack)
        assertEquals(ShareReader.Request(playing = false), reader.add("Cy", "~dt1|7f3a|0|1|R:pause", 0))
        assertEquals(ShareReader.Request(playing = true), reader.add("Cy", "~dt1|7f3b|0|1|R:resume", 0))
        for (other in listOf("X:close", "W:3fa9c01b", "N:3fa9c01b", "T:85", "R:", "R:stop")) {
            val line = "~dt1|7f3c|0|1|$other"
            assertTrue(ShareReader.isShare(line))
            assertNull(other, reader.add("Cy", line, 0))
        }
        assertEquals("~dt1|7f3a|0|1|R:pause", ShareReader.request(playing = false, id = 0x7f3a))
        assertEquals("~dt1|1|0|1|R:resume", ShareReader.request(playing = true, id = 1))
    }

    @Test
    fun `their links and ours`() {
        val usual = RoomServer.LINK_DEFAULT
        val own = RoomServer("watch.example.org", 9000)
        for ((link, invite) in listOf(
            "dantotsu://together?room=dt-1a2b3c" to WatchPartyText.Invite("dt-1a2b3c", usual),
            "dantotsu://together?room=movie+night" to WatchPartyText.Invite("movie night", usual),
            "dartotsu://together?room=movie%20night" to WatchPartyText.Invite("movie night", usual),
            "dartotsu://together?room=dartotsu-abcd2345&server=watch.example.org%3A9000" to WatchPartyText.Invite("dartotsu-abcd2345", own),
            "dartotsu://together/dt-1a2b3c" to WatchPartyText.Invite("dt-1a2b3c", usual),
            "editotsu://together?room=edi-abc&server=watch.example.org:9000" to WatchPartyText.Invite("edi-abc", own),
            "movie night" to WatchPartyText.Invite("movie night", null),
        )) assertEquals(link, invite, WatchPartyText.parseInvite(link))
        assertEquals("dartotsu://together?room=movie%20night", WatchPartyText.inviteLink("movie night", usual))
        assertEquals("dartotsu://together?room=movie%20night&server=watch.example.org%3A9000", WatchPartyText.inviteLink("movie night", own))
        assertNull(WatchPartyText.validRoom("movie  night"))
        assertNull(WatchPartyText.validRoom("movie\u00A0night"))
    }
}
