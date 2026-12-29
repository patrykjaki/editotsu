package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AniMarkdownTest {
    private fun html(raw: String) = AniMarkdown.getBasicAniHTML(raw)

    @Test
    fun `italics keep the spaces around them`() {
        assertEquals("printed in <em>Monthly Flowers</em> magazine", html("printed in _Monthly Flowers_ magazine"))
        assertEquals("of <em>Leo-kun</em>", html("of _Leo-kun_"))
        assertEquals("<em>first</em> word", html("_first_ word"))
    }

    @Test
    fun `bold text stays on its line`() {
        assertEquals("a <strong>bold</strong> word", html("a __bold__ word"))
    }

    @Test
    fun `underscores in links and names are left alone`() {
        assertEquals("https://example.org/some_page_name/", html("https://example.org/some_page_name/"))
        assertEquals("my_file_name", html("my_file_name"))
    }

    @Test
    fun `a line break from AniList counts once`() {
        assertEquals("one<br>two", html("one<br>\ntwo"))
        assertEquals("one<br>two", html("one<br />\ntwo"))
    }

    @Test
    fun `paragraphs keep an empty line between them`() {
        assertEquals("<p>one</p><br><p>two</p>", AniMarkdown.spaceParagraphs("<p>one</p>\n<p>two</p>"))
    }

    @Test
    fun `paragraphs with an alignment are spaced too`() {
        assertEquals(
            "<p align=\"justify\">one</p><br><p align=\"justify\">two</p>",
            AniMarkdown.spaceParagraphs("<p align=\"justify\">one</p>\n<p align=\"justify\">two</p>")
        )
    }

    @Test
    fun `markdown the server left in its html is finished`() {
        assertEquals(
            "<p align=\"justify\"><strong>I was sceptical about <em>Frieren</em>.</strong> See " +
                "<a href=\"https://example.org/a?sort=POPULARITY_DESC\">more</a>, <strong>they infuse <em>it</em></strong></p>",
            AniMarkdown.finishServerHtml(
                "<p align=\"justify\">**I was sceptical about _Frieren_.** See " +
                    "[more](https://example.org/a?sort=POPULARITY_DESC), __they infuse _it___</p>"
            )
        )
        val done = "<p>5 * 3 ** 2 and <strong>bold</strong> <img src=\"https://example.org/a__b__c_d_.png\"></p>"
        assertEquals(done, AniMarkdown.finishServerHtml(done))
    }

    /** Forum posts and bios are written by strangers. */
    @Test
    fun `a script in a text is not allowed to run, only our own`() {
        val page = AniMarkdown.getFullAniHTML("&lt;script&gt;steal()&lt;/script&gt;", 0)
        val nonce = Regex("script-src 'nonce-([^']+)'").find(page)!!.groupValues[1]
        assertEquals(1, Regex("<script nonce=\"$nonce\">").findAll(page).count())
        assertEquals(2, Regex("<script").findAll(page).count())
    }
}
