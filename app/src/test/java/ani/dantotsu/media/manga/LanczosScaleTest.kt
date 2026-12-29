package ani.dantotsu.media.manga

import android.graphics.Bitmap
import android.graphics.Color
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LanczosScaleTest {
    /** A tall page is scaled in bands of 256 rows; a smooth picture must stay smooth across them. */
    @Test
    fun bandsLeaveNoSeams() {
        val src = Bitmap.createBitmap(20, 1530, Bitmap.Config.ARGB_8888)
        for (y in 0 until src.height) for (x in 0 until src.width) {
            val v = y * 255 / (src.height - 1)
            src.setPixel(x, y, Color.rgb(v, v, v))
        }
        val out = BaseImageAdapter.scaleLanczos3(src, 10, 765)
        assertEquals(10, out.width)
        assertEquals(765, out.height)
        for (y in 0 until out.height) {
            val pixel = out.getPixel(5, y)
            assertEquals(255, Color.alpha(pixel))
            assertTrue("row $y", abs(Color.red(pixel) - y * 255 / 764) <= 2)
        }
    }
}
