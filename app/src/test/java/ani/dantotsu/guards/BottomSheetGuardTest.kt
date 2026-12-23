package ani.dantotsu.guards

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class BottomSheetGuardTest {

    /** Made anywhere else, a sheet leaves copies of itself behind on some phones when it slides away. */
    @Test
    fun `sheets are only made by the shared helper`() {
        val made = Regex("""(?<![\w.])BottomSheetDialog\(""")
        val root = File("src/main/java")
        assertEquals(
            listOf("ani/dantotsu/Functions.kt"),
            root.walkTopDown().filter { it.extension == "kt" && made.containsMatchIn(it.readText()) }
                .map { it.relativeTo(root).invariantSeparatorsPath }.toList(),
        )
    }
}
