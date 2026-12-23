package ani.dantotsu.media

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTabsOpeningTest {
    @Test
    fun `by default a title opens on the tab it was left on`() {
        val default = PrefName.TitleOpensOn.data.default as Int
        listOf(MediaTabs.INFO, MediaTabs.MAIN, MediaTabs.COMMENTS, MediaTabs.THEMES).forEach {
            assertEquals(it, MediaTabs.opening(default, saved = it))
        }
    }

    @Test
    fun `a chosen tab wins over the one it was left on`() {
        assertEquals(MediaTabs.INFO, MediaTabs.opening(1, saved = MediaTabs.THEMES))
        assertEquals(MediaTabs.MAIN, MediaTabs.opening(2, saved = MediaTabs.INFO))
    }
}
