package ani.dantotsu

import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.Headers

/**
 * Two of them for the same picture are equal, so one still in memory is shown at once; with a lambda
 * for the headers it was loaded and faded in again on every redraw.
 */
fun FileUrl.toGlideUrl() = GlideUrl(url, PictureHeaders(headers))

private data class PictureHeaders(private val values: Map<String, String>) : Headers {
    override fun getHeaders() = values
}
