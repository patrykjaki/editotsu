package ani.dantotsu.shared

import ani.dantotsu.together.WatchPartyText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AnilistBrowseTest {
    @Test
    fun `missing and unknown fields are no problem`() {
        val rows = AnilistBrowse.read<BrowseRows>(
            """{"data":{"trending":{"media":[{"id":1,"title":{"userPreferred":"Show"},"genres":null,"new":3}]},"popular":{"media":[]}}}"""
        )
        assertEquals("Show", rows.trending.media.single().name)
        assertEquals(emptyList(), rows.top.media)
    }

    @Test
    fun `an answer without data is an error`() {
        assertFailsWith<AnilistException> { AnilistBrowse.read<BrowseRows>("""{"data":null,"errors":[{}]}""") }
    }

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
