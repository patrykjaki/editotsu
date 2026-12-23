package ani.dantotsu.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Text without a colour gets the theme's secondary one: fine for details, too dim for titles. */
class TitleColourGuardTest {
    @Test
    fun `bold titles name their colour`() {
        val textView = Regex("<TextView\\b[^>]*>")
        val bold = Regex("fontFamily=\"@font/poppins_(bold|semi_bold)\"")
        val coloured = Regex("textColor=|textAppearance=|style=")
        val dim = File("src/main/res").listFiles { f -> f.name.startsWith("layout") }.orEmpty()
            .flatMap { it.listFiles().orEmpty().toList() }
            .filterNot { "widget" in it.name || it.name.startsWith("notification_") }
            .flatMap { file ->
                textView.findAll(file.readText()).map { it.value }
                    .filter { bold.containsMatchIn(it) && !coloured.containsMatchIn(it) }.map { file.name }
            }
        assertEquals(emptyList<String>(), dim)
    }
}
