package ani.dantotsu.home

import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class HomeBannerTest {
    private fun show(id: Int, banner: String?) = Media(id = id, name = null, nameRomaji = "$id", userPreferredName = "$id", isAdult = false, banner = banner)
    private val lists = listOf(show(1, null), show(2, ""), show(3, "third"), show(4, "fourth"))

    @Test
    fun `the default is the AniList banner, as it always was`() {
        assertEquals(HomeBanner.PROFILE.ordinal, PrefName.HomeBanner.data.default)
        assertEquals("me", HomeBanner.source(HomeBanner.PROFILE, "me", lists, File("/p.jpg")))
    }

    @Test
    fun `watching uses the first show that has a banner`() {
        assertEquals("third", HomeBanner.source(HomeBanner.WATCHING, "me", lists, null))
    }

    @Test
    fun `nothing to show falls back to the AniList banner`() {
        assertEquals("me", HomeBanner.source(HomeBanner.WATCHING, "me", emptyList(), null))
        assertEquals("me", HomeBanner.source(HomeBanner.PICTURE, "me", lists, null))
        assertEquals("/p.jpg", HomeBanner.source(HomeBanner.PICTURE, "me", lists, File("/p.jpg")))
    }

    @Test
    fun `no banner means none`() {
        assertNull(HomeBanner.source(HomeBanner.NONE, "me", lists, File("/p.jpg")))
    }
}
