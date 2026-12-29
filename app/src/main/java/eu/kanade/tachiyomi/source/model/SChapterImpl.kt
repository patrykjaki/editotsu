@file:Suppress("PropertyName")

package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.math.RoundingMode

class SChapterImpl : SChapter {

    override lateinit var url: String

    override lateinit var name: String

    override var volume: String? = "nan"

    override var date_upload: Long = 0

    // Stays a stored field: saved chapters from older versions only have this number.
    @Deprecated("Provide SChapter.number instead")
    override var chapter_number: Float = -1f
        set(value) {
            field = value
            _number = null
        }

    // What the source wrote, for numbers a float can't hold ("12a").
    private var _number: String? = null

    override var number: String?
        get() = _number ?: numberText(chapter_number)
        set(value) {
            chapter_number = numberValue(value)
            _number = value
        }

    @Deprecated("Provide SChapter.scanlators instead")
    override var scanlator: String?
        get() = scanlators.joinToString(", ").ifBlank { null }
        set(value) {
            scanlators = value?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
        }

    override var scanlators: List<String> = emptyList()

    override var language: String? = null

    // The next ones are only for the running app: their types can't be written to disk.
    @Transient
    private var _contentAccess: SChapter.ContentAccess? = null

    override var contentAccess: SChapter.ContentAccess
        get() = _contentAccess ?: SChapter.ContentAccess.Open
        set(value) {
            _contentAccess = value
        }

    @Transient
    private var _stats: SChapter.Stats? = null

    override var stats: SChapter.Stats
        get() = _stats ?: SChapter.Stats()
        set(value) {
            _stats = value
        }

    @Transient
    override var thumbnail: SChapter.Thumbnail? = null

    override var hasMusic: Boolean = false

    override var note: String? = null

    @Transient
    private var _memo: JsonObject? = JsonObject(emptyMap())

    override var memo: JsonObject
        get() = _memo ?: JsonObject(emptyMap())
        set(value) {
            _memo = value
        }

    private companion object {
        fun numberText(value: Float): String {
            val isKnown = value.isFinite() && (value > -1f || value == -2f)
            return if (isKnown) {
                value.toBigDecimal().setScale(3, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
            } else {
                "nan"
            }
        }

        /** "12.5" is 12.5 and "12a" is 12.1; -1 for no number. */
        fun numberValue(text: String?): Float {
            if (text.isNullOrEmpty()) return -1f
            val letter = text.last().takeIf { it.isLetter() }
            val value = text.removeSuffix(letter?.toString().orEmpty()).toFloatOrNull() ?: return -1f
            val tenths = letter?.let { it.lowercaseChar() - 'a' + 1 } ?: 0
            return if (tenths in 1..9 && '.' !in text) value + tenths / 10f else value
        }
    }
}
