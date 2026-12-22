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
}
