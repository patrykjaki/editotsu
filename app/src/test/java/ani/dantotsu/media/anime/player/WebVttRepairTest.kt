package ani.dantotsu.media.anime.player

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WebVttRepairTest {

    @Test
    fun `text with empty lines stays one subtitle and the later ones follow`() {
        val file = """
            WEBVTT

            00:01.000 --> 00:03.000
            <b>Dear all,


            please check.

            Bye</b>

            00:04.000 --> 00:05.000
            Next
        """.trimIndent()
        assertEquals(
            """
            WEBVTT

            00:01.000 --> 00:03.000
            <b>Dear all,
            please check.
            Bye</b>

            00:04.000 --> 00:05.000
            Next

            """.trimIndent(),
            WebVttRepair.repair(file),
        )
    }

    @Test
    fun `a good file is left alone`() {
        val file = "WEBVTT - title\r\nKind: captions\r\n\r\nNOTE made by hand\r\n\r\nSTYLE\r\n::cue { color: red }\r\n\r\n" +
            "1\r\n00:00:01.000 --> 00:00:03.000 line:90%\r\nHello\r\n\r\n2\r\n00:00:04.000 --> 00:00:05.000\r\nm 1 is a word\r\n"
        assertSame(file, WebVttRepair.repair(file))
        val bytes = file.encodeToByteArray()
        assertSame(bytes, WebVttRepair.repair(bytes))
    }

    @Test
    fun `other formats are left alone`() {
        val srt = "1\n00:00:01,000 --> 00:00:03,000\nHello\n\n\nmore\n"
        assertSame(srt, WebVttRepair.repair(srt))
        val notText = byteArrayOf(0x1f, 0x8b.toByte(), 8, 0, 0)
        assertArrayEquals(notText, WebVttRepair.repair(notText))
        assertSame("", WebVttRepair.repair(""))
    }

    @Test
    fun `times with a comma get their dot, commas in the text stay`() {
        assertEquals(
            "WEBVTT\n\n00:00:01.000 --> 00:00:03.500 align:left\nAt 10:30,45 he left\n",
            WebVttRepair.repair("WEBVTT\n\n00:00:01,000 --> 00:00:03,500 align:left\nAt 10:30,45 he left\n"),
        )
    }

    @Test
    fun `shapes drawn in the original file are not shown as text`() {
        assertEquals(
            "WEBVTT\n\n00:00.000 --> 00:03.310\n<b>TITLE</b>\n",
            WebVttRepair.repair(
                "\uFEFFWEBVTT\n\n00:00.000 --> 00:03.310\n<b>m 0 0 l 0 102 32 102 b 3 75 3 32 32 0</b>\n\n" +
                    "00:00.000 --> 00:03.310\n<b>TITLE</b>\n"
            ),
        )
    }
}
