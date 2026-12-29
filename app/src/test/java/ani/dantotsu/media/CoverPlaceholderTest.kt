package ani.dantotsu.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoverPlaceholderTest {
    private val adapter = File("src/main/java/ani/dantotsu/media/MediaAdaptor.kt").readText()

    @Test
    fun `tiles and rows show the grey block until the cover is there`() {
        val lists = adapter.substringAfter("override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {")
            .substringBefore("            2 -> {")
        assertTrue("itemCompactImage.loadCover(media.cover)" in lists)
        assertFalse("itemCompactImage.loadImage(" in lists)
    }

    @Test
    fun `the grey block never colours a title's page`() {
        val bitmap = adapter.substringAfter("fun getBitmapFromImageView(").substringBefore("createBitmap(")
        assertTrue("is GradientDrawable) return null" in bitmap)
    }
}
