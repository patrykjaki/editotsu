package ani.dantotsu.media.novel.novelreader

import java.io.IOException
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What a dictionary says about a word: how it sounds, and what it means as each [Part] of speech. */
class WordMeaning(val phonetic: String, val parts: List<Part>) {
    class Part(val name: String, val definitions: List<Definition>)
    class Definition(val text: String, val example: String?)

    companion object {
        private const val DEFINITIONS = 3

        /** The word in [selected], or nothing when there is none. */
        fun word(selected: String): String = selected.trim().filter { it.isLetterOrDigit() || it == '-' || it == '\'' }

        fun address(word: String): String = "https://api.dictionaryapi.dev/api/v2/entries/en/${URLEncoder.encode(word.lowercase(), "UTF-8")}"

        fun read(answer: String): WordMeaning {
            val first = Json.parseToJsonElement(answer).jsonArray.firstOrNull()?.jsonObject ?: throw IOException("Empty result")
            fun JsonObject.words(name: String) = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()
            fun JsonObject.list(name: String) = (this[name] as? JsonArray).orEmpty().map { it.jsonObject }
            return WordMeaning(first.words("phonetic"), first.list("meanings").map { part ->
                Part(part.words("partOfSpeech"), part.list("definitions").take(DEFINITIONS).map { Definition(it.words("definition"), it.words("example").ifBlank { null }) }.filter { it.text.isNotBlank() })
            }.filter { it.definitions.isNotEmpty() })
        }
    }
}
