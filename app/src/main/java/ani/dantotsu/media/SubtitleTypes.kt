package ani.dantotsu.media

import android.net.Uri
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.network.NetworkHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What kind of subtitles lie behind a link that doesn't say so, from the first bytes of the file. */
object SubtitleTypes {
    suspend fun load(url: String): SubtitleType =
        withContext(Dispatchers.IO) {
            return@withContext try {
                if (!url.startsWith("file")) {
                    val networkHelper = Injekt.get<NetworkHelper>()
                    val request = Request.Builder()
                        .url(url)
                        .build()

                    networkHelper.client.newCall(request).execute().use { response ->
                        // Check if response is successful
                        if (response.isSuccessful) {
                            val responseBody = response.peekBody(8192).string()
                            getType(responseBody)
                        } else {
                            SubtitleType.UNKNOWN
                        }
                    }
                } else {
                    val file = File(checkNotNull(Uri.parse(url).path))
                    val fileBody = file.inputStream().use { stream ->
                        val buffer = ByteArray(8192)
                        val bytesRead = stream.read(buffer)
                        if (bytesRead > 0) String(buffer, 0, bytesRead) else ""
                    }
                    val subtitleType = getType(fileBody)
                    subtitleType
                }
            } catch (e: Exception) {
                Logger.log(e)
                SubtitleType.UNKNOWN
            }
        }

    private fun getType(content: String): SubtitleType {
        return when {
            content.contains("[Script Info]") -> SubtitleType.ASS
            content.contains("WEBVTT") -> SubtitleType.VTT
            content.contains("SRT") -> SubtitleType.SRT
            else -> SubtitleType.UNKNOWN
        }
    }
}
