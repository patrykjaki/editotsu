package ani.dantotsu.media

import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.DynamicMangaParser
import java.util.Locale

/**
 * The language a source with several of them starts in. Their first entry is usually "Multi",
 * which mixes every translation in one list, so the first chapter could be in any language.
 */
internal object DefaultLanguage {
    /** English like the app itself, else the phone's language, else whatever the source lists first. */
    fun indexIn(languages: List<String>, phone: Locale = Locale.getDefault()): Int {
        val wanted = listOf("en", phone.toLanguageTag(), phone.language)
        return wanted.firstNotNullOfOrNull { code ->
            languages.indexOfFirst { it.equals(code, ignoreCase = true) }.takeIf { it >= 0 }
        } ?: 0
    }

    fun of(parser: BaseParser?): Int = indexIn(
        when (parser) {
            is DynamicAnimeParser -> parser.extension.sources.map { it.lang }
            is DynamicMangaParser -> parser.extension.sources.map { it.lang }
            else -> emptyList()
        },
    )
}
