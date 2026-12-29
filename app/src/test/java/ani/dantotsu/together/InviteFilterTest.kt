package ani.dantotsu.together

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class InviteFilterTest {
    /** A link that can be pasted can be opened too, and no other filter answers to it. */
    @Test
    fun `invites of every related app open here`() {
        val manifest = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
        val filters = Regex("<intent-filter.*?</intent-filter>", RegexOption.DOT_MATCHES_ALL).findAll(manifest)
            .map { it.value }.filter { "android:host=\"together\"" in it }.toList()
        assertEquals(1, filters.size)
        val schemes = Regex("android:scheme=\"(\\w+)\"").findAll(filters.single()).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("editotsu", "dantotsu", "dartotsu"), schemes)
        for (scheme in schemes) {
            assertEquals(WatchPartyText.Invite("abc", RoomServer.LINK_DEFAULT), WatchPartyText.parseInvite("$scheme://together?room=abc"))
        }
    }
}
