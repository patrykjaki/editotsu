package ani.dantotsu.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class OverwriteStreamTest {
    @Test
    fun `the old content goes first, the plain mode is only the fallback`() {
        val modes = mutableListOf<String>()
        openForOverwrite { modes += it; ByteArrayOutputStream() }
        assertEquals(listOf("wt"), modes)
        modes.clear()
        openForOverwrite { modes += it; if (it == "wt") throw IllegalArgumentException(it) else ByteArrayOutputStream() }
        assertEquals(listOf("wt", "w"), modes)
    }
}
