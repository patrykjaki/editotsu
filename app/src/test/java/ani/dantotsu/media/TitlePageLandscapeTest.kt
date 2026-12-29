package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TitlePageLandscapeTest {
    private val res = File("src/main/res")
    private val page = File(res, "layout-land/activity_media.xml").readText()

    @Test
    fun `the status button ends above the tabs on a phone on its side`() {
        val banner = Regex("title_banner_landscape\">(\\d+)dp").find(File(res, "values/dimens.xml").readText())!!
            .groupValues[1].toInt()
        assertEquals(2, page.split("@dimen/title_banner_landscape").size - 1)
        val screen = 360
        val statusBar = 24
        val tabs = 60 + 12 + 24 // the pill, its margin and the gesture bar
        assertTrue(banner + statusBar <= screen - tabs)
    }

    @Test
    fun `the cover follows the chosen shape on both layouts`() {
        val portrait = File(res, "layout/activity_media.xml").readText()
        listOf(page, portrait).forEach {
            assertTrue("?attr/coverCorner" in it)
            assertTrue("@style/coverImageView" in it)
        }
    }
}
