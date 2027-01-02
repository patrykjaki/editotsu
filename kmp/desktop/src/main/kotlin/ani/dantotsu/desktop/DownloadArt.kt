package ani.dantotsu.desktop

import ani.dantotsu.desktop.reader.isPicture
import ani.dantotsu.media.Media
import ani.dantotsu.okHttpClient
import eu.kanade.tachiyomi.network.awaitSuccess
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONObject

/** The addresses live only for the transfer. Each completed folder owns a link to the artwork. */
internal data class DownloadArt(val cover: String?, val banner: String?, val score: Int, val mean: Int?, val total: Int?, val progress: Int?, val ongoing: Boolean) {
    constructor(media: Media) : this(media.cover, media.banner, media.userScore, media.meanScore,
        media.anime?.totalEpisodes ?: media.manga?.totalChapters, media.userProgress, media.status == "RELEASING" || media.status == text(ani.dantotsu.R.string.status_releasing))

    suspend fun save(folder: File, previous: Saved?) {
        val fields = JSONObject().put("score", score).put("mean", mean).put("total", total).put("progress", progress).put("ongoing", ongoing)
        try {
            folder.resolve("title.json").writeText(fields.toString())
            picture(folder.resolve("cover"), previous?.cover, cover)
            picture(folder.resolve("banner"), previous?.banner, banner?.takeUnless { it == cover })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // An unavailable cover must never lose a completed episode.
        }
    }

    private suspend fun picture(file: File, previous: File?, url: String?) {
        if (previous != null && runCatching { Files.createLink(file.toPath(), previous.toPath()) }.isSuccess) return
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return
        try {
            withTimeoutOrNull(8000) {
                val request = Request.Builder().url(url).build()
                okHttpClient.newCall(request).awaitSuccess().use { response ->
                    val bytes = response.body.byteStream().readNBytes(8 * 1024 * 1024 + 1)
                    if (bytes.size <= 8 * 1024 * 1024 && isPicture(bytes)) file.writeBytes(bytes)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            file.delete()
        }
    }

    fun json(): JSONObject = JSONObject()
        .put("cover", cover)
        .put("banner", banner)
        .put("score", score)
        .put("mean", mean)
        .put("total", total)
        .put("progress", progress)
        .put("ongoing", ongoing)

    companion object {
        fun read(folder: File): DownloadArt? = runCatching {
            val data = JSONObject(folder.resolve("title.json").readText())
            fun number(key: String) = if (data.has(key) && !data.isNull(key)) data.getInt(key) else null
            DownloadArt(null, null, data.getInt("score"), number("mean"), number("total"), number("progress"), data.getBoolean("ongoing"))
        }.getOrNull()

        fun fromJson(data: JSONObject): DownloadArt? = runCatching {
            fun number(key: String) = if (data.has(key) && !data.isNull(key)) data.getInt(key) else null
            fun string(key: String) = if (data.has(key) && !data.isNull(key)) data.getString(key) else null
            DownloadArt(string("cover"), string("banner"), data.getInt("score"), number("mean"), number("total"), number("progress"), data.getBoolean("ongoing"))
        }.getOrNull()
    }
}
