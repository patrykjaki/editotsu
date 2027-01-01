package ani.dantotsu.media.manga

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import ani.dantotsu.media.manga.mangareader.BaseImageAdapter
import ani.dantotsu.media.manga.mangareader.MAX_PAGE_DIMENSION
import ani.dantotsu.media.manga.mangareader.pageInSampleSize
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.ByteArrayInputStream

data class ImageData(
    val page: Page,
    val source: HttpSource
) {
    /**
     * Downloads the page once through the source's own client (its
     * interceptors, referer and cookies) and decodes those bytes. Formats
     * BitmapFactory cannot read (JXL, AVIF before Android 12) are decoded from
     * the same bytes with libvips. Out-of-memory is not caught here, so the
     * reader can log it and show the page error state.
     */
    suspend fun fetchAndProcessImage(
        page: Page,
        httpSource: HttpSource
    ): Bitmap? {
        return fetchPage(page, httpSource, ::decodePageBytes)
    }
}

/**
 * BitmapFactory first; libvips on the same bytes when BitmapFactory cannot
 * read the format. Long strips are sampled down while decoding and then
 * scaled to [MAX_PAGE_DIMENSION]; ordinary pages decode at full size.
 */
fun decodePageBytes(bytes: ByteArray): Bitmap? = decodeWithFallback(
    bytes,
    primary = { decodeWithBitmapFactory(it) },
    fallback = { BaseImageAdapter.decodeWithLibvips(ByteArrayInputStream(it)) },
)

private fun decodeWithBitmapFactory(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.RGB_565
        inSampleSize = pageInSampleSize(bounds.outWidth, bounds.outHeight)
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        ?.let { BaseImageAdapter.capPageBitmap(it) }
}

/** Tries [primary], then [fallback] on the same bytes; nothing is downloaded twice. */
inline fun <T : Any> decodeWithFallback(
    bytes: ByteArray,
    primary: (ByteArray) -> T?,
    fallback: (ByteArray) -> T?,
): T? = primary(bytes) ?: fallback(bytes)
