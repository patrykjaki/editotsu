package ani.dantotsu.others

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CountLabelTest {
    /** A count after a label is drawn by [labelWithCount], never written as "Media (3)". */
    @Test
    fun `no text puts a count in parentheses`() {
        val count = Regex("""\(%(\d+\$)?d\)""")
        val strings = File("src/main/res/values/strings.xml").readLines().filter { count.containsMatchIn(it) }
        assertEquals(emptyList<String>(), strings)

        val written = Regex("""text = .*\(\$\{?[\w.\[\]]*([cC]ount|size)[\w.\[\]]*}?\)"""")
        val code = File("src/main/java/ani/dantotsu").walk().filter { it.extension == "kt" }
            .flatMap { file -> file.readLines().filter(written::containsMatchIn).map { "${file.name}: ${it.trim()}" } }
            .toList()
        assertEquals(emptyList<String>(), code)
    }
}
