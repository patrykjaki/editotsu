package ani.dantotsu.guards

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DiscordLinkGuardTest {

    /** The app, the README and the GitHub replies all lead to the same server. */
    @Test
    fun `every invite is ours`() {
        val invite = Regex("""https://discord\.(?:gg|com/invite)/\w+""")
        val ours = invite.find(File("src/main/res/values/strings.xml").readText())!!.value
        val files = File("../.github").walkTopDown().filter { it.extension in setOf("yml", "md") } + File("../README.md")
        val found = files.flatMap { invite.findAll(it.readText()).map { link -> link.value } }.toList()
        assertEquals(setOf(ours), found.toSet())
    }
}
