package ani.dantotsu.media.manga.mangareader

import android.graphics.Bitmap
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import java.security.MessageDigest

class RemoveBordersTransformation(private val white: Boolean, private val threshHold: Int) :
    BitmapTransformation() {

    override fun transform(
        pool: BitmapPool,
        toTransform: Bitmap,
        outWidth: Int,
        outHeight: Int
    ): Bitmap {
        val width = toTransform.width
        val pixels = IntArray(width * toTransform.height).also { toTransform.getPixels(it, 0, width, 0, 0, width, toTransform.height) }
        val edges = PageBorders.find(width, toTransform.height, white, threshHold) { x, y -> pixels[y * width + x] }
        return Bitmap.createBitmap(toTransform, edges.left, edges.top, edges.width, edges.height)
    }

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update(
            "RemoveBordersTransformation2(${white}_$threshHold)".toByteArray()
        )
    }
}
