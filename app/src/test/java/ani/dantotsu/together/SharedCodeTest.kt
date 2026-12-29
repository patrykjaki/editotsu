package ani.dantotsu.together

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The room's logic is meant to be shared between platforms. */
class SharedCodeTest {
    @Test
    fun `the room logic knows no platform and one server only for links`() {
        val files = File("src/main/java/ani/dantotsu/together").listFiles { f -> f.extension == "kt" }!!.toList()
        assertTrue(files.size >= 8)
        val platform = Regex("""\b(android|androidx|java|javax|okhttp3|org\.json)\.[a-z]""")
        val address = Regex(""""[a-z0-9-]+\.(pl|com|org|net|io|me|tv)\b""")
        for (file in files) for (line in file.readLines()) {
            if (line == "        val LINK_DEFAULT = RoomServer(\"syncplay.pl\", DEFAULT_PORT)") continue
            assertEquals("${file.name}: $line", null, platform.find(line) ?: address.find(line))
        }
    }
}
