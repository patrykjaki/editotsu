package ani.dantotsu.media.manga

import ani.dantotsu.util.Logger
import ani.dantotsu.util.createDataSaver
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Downloads [page] through the source's own client (its interceptors, referer and cookies), smaller where the data saver is on,
 * and hands the bytes to [decode]. What the data saver sends and [decode] can't read is asked for once more as it is.
 */
suspend fun <T : Any> fetchPage(page: Page, source: HttpSource, decode: (ByteArray) -> T?): T? = withContext(Dispatchers.IO) {
    try {
        val original = page.imageUrl
        val compressed = createDataSaver().compress(original ?: "")
        if (compressed != original) {
            val saved = try {
                page.imageUrl = compressed
                fetchOnce(page, source, "DataSaver", decode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("DataSaver failed, falling back to original: ${e.message}")
                null
            } finally {
                page.imageUrl = original
            }
            if (saved != null) return@withContext saved
            Logger.log("DataSaver failed or was blocked; falling back to the original URL")
        }
        fetchOnce(page, source, "Page", decode)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.log("MangaCache image fetch error: ${e.message}")
        null
    }
}

private suspend fun <T : Any> fetchOnce(page: Page, source: HttpSource, label: String, decode: (ByteArray) -> T?): T? =
    source.getImage(page).use { response ->
        Logger.log("$label response: ${response.code} - ${response.message}")
        if (!response.isSuccessful) return@use null
        decode(response.body.bytes())
    }
