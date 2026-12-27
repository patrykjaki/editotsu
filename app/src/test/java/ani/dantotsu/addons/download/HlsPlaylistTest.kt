package ani.dantotsu.addons.download

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HlsPlaylistTest {
    private val url = "https://cdn.test/show/2/video.m3u8?token=a/b"

    private fun parse(text: String) = HlsPlaylist.parse(text.trimIndent().lines(), url)

    /** One key was used for the whole episode, so a stream that changes it could not be saved. */
    @Test
    fun `every segment keeps the key it was locked with`() {
        val parsed = parse(
            """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:7
            #EXT-X-KEY:METHOD=AES-128,URI="k0.key",IV=0x00000000000000000000000000000001
            #EXTINF:4.0,
            0.ts
            #EXT-X-KEY:METHOD=AES-128,URI="/keys/k1.key"
            #EXTINF:3.5,
            1.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:2.5,
            https://other.test/2.ts
            """
        )
        assertEquals(
            listOf("https://cdn.test/show/2/0.ts", "https://cdn.test/show/2/1.ts", "https://other.test/2.ts"),
            parsed.segments.map { it.url },
        )
        assertEquals(
            listOf("https://cdn.test/show/2/k0.key", "https://cdn.test/keys/k1.key", null),
            parsed.segments.map { it.key?.url },
        )
        assertEquals(1, parsed.segments[0].key!!.ivFor(7)[15].toInt())
        // No IV: the segment's own number, 8 for the second one
        val second = parsed.segments[1]
        assertArrayEquals(ByteArray(16).also { it[15] = 8 }, second.key!!.ivFor(second.sequence))
        assertEquals(10.0, parsed.durationSeconds, 0.001)
    }

    @Test
    fun `fragmented mp4 keeps its header and byte ranges`() {
        val parsed = parse(
            """
            #EXTM3U
            #EXT-X-MAP:URI="all.mp4",BYTERANGE="800@0"
            #EXT-X-BYTERANGE:1000@800
            #EXTINF:4,
            all.mp4
            #EXT-X-BYTERANGE:500
            #EXTINF:4,
            all.mp4
            """
        )
        assertEquals(listOf("bytes=0-799", "bytes=800-1799", "bytes=1800-2299"), parsed.segments.map { it.range })
        assertEquals(listOf(0L, 0L, 1L), parsed.segments.map { it.sequence })
    }

    @Test
    fun `the best picture brings its own sound`() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",DEFAULT=NO,LANGUAGE="hi",URI="hi.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Japanese",DEFAULT=YES,LANGUAGE="ja",URI="ja.m3u8"
            #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9,BANDWIDTH=3476000,AUDIO="a"
            1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=946000,AUDIO="a"
            360.m3u8
        """.trimIndent().lines()
        val best = HlsPlaylist.bestVariant(master, url)!!
        assertEquals("https://cdn.test/show/2/1080.m3u8", best.url)
        assertEquals("https://cdn.test/show/2/ja.m3u8", best.audioUrl)
        assertEquals("ja", best.audioLanguage)

        val muxed = HlsPlaylist.bestVariant(listOf("#EXTM3U", "#EXT-X-STREAM-INF:BANDWIDTH=1", "v.m3u8"), url)!!
        assertNull(muxed.audioUrl)
        assertNull(HlsPlaylist.bestVariant(listOf("#EXTM3U", "#EXTINF:4,", "0.ts"), url))
    }

    @Test
    fun `a download starts with the sound the user watches with`() {
        val names = listOf("Hindi", "English (US)", "Japanese", "French")
        assertEquals(2, DownloadAudio.defaultTrack(names, preferDub = false))
        assertEquals(1, DownloadAudio.defaultTrack(names, preferDub = true))
        assertEquals(1, DownloadAudio.defaultTrack(listOf("fr", "ja"), preferDub = false))
        assertEquals(0, DownloadAudio.defaultTrack(listOf("French", "Hindi"), preferDub = true))
    }

    @Test
    fun `the header's range does not move the segments`() {
        val parsed = parse(
            """
            #EXTM3U
            #EXT-X-MAP:URI="v.mp4",BYTERANGE="700@0"
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:1000@700
            v.mp4
            #EXT-X-MAP:URI="v.mp4",BYTERANGE="700@0"
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:500
            v.mp4
            """
        )
        assertEquals(listOf("bytes=0-699", "bytes=700-1699", "bytes=0-699", "bytes=1700-2199"), parsed.segments.map { it.range })
    }

    @Test(expected = java.io.IOException::class)
    fun `a lock the app can't open is said, not saved`() {
        parse("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://k\"\n#EXTINF:4.0,\n0.ts")
    }

    @Test
    fun `sound without an address is in the picture's stream`() {
        val best = HlsPlaylist.bestVariant(
            listOf(
                "#EXTM3U", "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"x\",DEFAULT=YES,URI=\"\"",
                "#EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO=\"a\"", "v.m3u8",
            ),
            url,
        )
        assertNull(best!!.audioUrl)
    }

    @Test
    fun `a rewritten playlist keeps a key that is written into it`() {
        val text = "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"data:text/plain;base64,AAAA\"\n#EXTINF:4,\nseg|1.ts"
        val rewritten = ani.dantotsu.media.anime.player.HlsPlaylist.rewrite(text, url) { address, _ -> "relay?$address" }
        assertEquals(
            listOf("#EXT-X-KEY:METHOD=AES-128,URI=\"data:text/plain;base64,AAAA\"", "#EXTINF:4,", "relay?https://cdn.test/show/2/seg%7C1.ts"),
            rewritten.trim().lines().drop(1),
        )
    }
}
