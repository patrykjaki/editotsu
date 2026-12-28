package ani.dantotsu.guards

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LogoGuardTest {

    /** With circles of one size the colour shines through the soft edge of the dark one on top. */
    @Test
    fun `the colour of the logo ends inside its dark edge`() {
        val radius = Regex("""<clip-path android:pathData="M384,\d+A(\d+),""")
        for (variant in listOf("main", "beta", "alpha", "debug")) {
            val (colour, dark) = radius.findAll(File("src/$variant/res/drawable/anim_splash.xml").readText())
                .map { it.groupValues[1].toInt() }.toList()
            assertTrue("$variant: $colour and $dark", colour < dark)
        }
    }
}
