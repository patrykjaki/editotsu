package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownFormatTest {
    @Test fun linesKeepTheirOrder() {
        assertEquals("1. One\n2. Two", MarkdownFormat.ORDERED_LIST.wrap("One\nTwo"))
        assertEquals("- One\n- Two", MarkdownFormat.UNORDERED_LIST.wrap("One\nTwo"))
    }

    @Test fun wrapsSelectionWithoutChangingContent() {
        assertEquals("**100%**", MarkdownFormat.BOLD.wrap("100%"))
        assertEquals("~!ending!~", MarkdownFormat.SPOILER.wrap("ending"))
        assertEquals("img(path%20name)", MarkdownFormat.IMAGE.wrap("path%20name"))
        assertEquals("****", MarkdownFormat.BOLD.wrap(""))
    }
}
