package ani.dantotsu.shared

import ani.dantotsu.together.WatchPartyText
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedCodeTest {
    @Test
    fun `descriptions lose their markup`() {
        assertEquals("One\nTwo & \"three\"\n\nEnd", plainText("One<br>\nTwo &amp; <i>&quot;three&quot;</i><br><br><br>End "))
    }

    /** The rooms of the Android app, compiled here from the same files. */
    @Test
    fun `invites are read by the shared code`() {
        assertEquals("edi-room", WatchPartyText.parseInvite("dartotsu://together?room=edi-room")?.room)
    }
}
