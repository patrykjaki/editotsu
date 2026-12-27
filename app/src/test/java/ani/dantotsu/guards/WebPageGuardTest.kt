package ani.dantotsu.guards

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class WebPageGuardTest {

    /** With any other client the app ends when Android ends the process that draws the page. */
    @Test
    fun `web pages use the shared client`() {
        val plain = Regex("""\bWebViewClient\(\)""")
        val root = File("src/main/java")
        assertEquals(
            listOf("ani/dantotsu/others/webview/PageClient.kt"),
            root.resolve("ani").walkTopDown().filter { it.extension == "kt" && plain.containsMatchIn(it.readText()) }
                .map { it.relativeTo(root).invariantSeparatorsPath }.toList(),
        )
    }

    /** A page without a client has the same problem. */
    @Test
    fun `every web page has a client`() {
        val root = File("src/main/java/ani")
        val without = root.walkTopDown().filter { it.extension == "kt" }.filter { file ->
            val text = file.readText()
            "javaScriptEnabled = true" in text && "webViewClient = " !in text
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), without)
    }
}
