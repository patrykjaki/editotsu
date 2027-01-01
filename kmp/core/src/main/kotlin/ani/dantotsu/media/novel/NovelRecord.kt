package ani.dantotsu.media.novel

import ani.dantotsu.currContext
import ani.dantotsu.settings.CurrentNovelReaderSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import org.json.JSONException
import org.json.JSONObject

/** What is remembered about reading novels. The Android app's reader keeps the place in a book in the same form. */
object NovelRecord {
    /** Who was this far has read it, and begins again. */
    const val READ = 0.995

    /** [part] of [file], from 0 to 1. */
    data class Place(val file: String, val part: Double)

    fun place(key: String): Place? = PrefManager.getNullableCustomVal(key, null, String::class.java)?.let { saved ->
        try {
            val json = JSONObject(saved)
            Place(json.getString("href"), json.optJSONObject("locations")?.optDouble("progression", 0.0) ?: 0.0)
        } catch (_: JSONException) {
            null
        }
    }

    fun keep(key: String, place: Place, whole: Double) {
        val where = JSONObject().put("progression", place.part).put("totalProgression", whole)
        PrefManager.setCustomVal(key, JSONObject().put("href", place.file).put("type", "application/xhtml+xml").put("locations", where).toString())
    }

    private fun file(media: Int) = currContext()?.filesDir?.let { File(it, "${media}_current_novel_settings") }

    /** How this title is read: as it was set for it, else as the settings say. */
    fun settings(media: Int): CurrentNovelReaderSettings = file(media)?.takeIf(File::exists)?.let { file ->
        runCatching { ObjectInputStream(file.inputStream()).use { it.readObject() as? CurrentNovelReaderSettings } }.getOrNull()
    } ?: CurrentNovelReaderSettings()

    fun keep(media: Int, settings: CurrentNovelReaderSettings) {
        runCatching { ObjectOutputStream(file(media)?.outputStream() ?: return).use { it.writeObject(settings) } }.onFailure { Logger.log("novel settings: ${it::class.simpleName}") }
    }
}
