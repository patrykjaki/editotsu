package ani.dantotsu.media

import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.MediaRank
import java.lang.Character.UnicodeScript

/** Another name of a title; [kind] is the text that says which one it is. */
class OtherTitle(val name: String, val kind: Int)

private val NATIVE_SCRIPTS = setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL)

/** Every name besides the one on the page. */
fun otherTitles(media: Media): List<OtherTitle> {
    val english = media.name?.trim()
    val romaji = media.nameRomaji.trim()
    return (listOf(media.name, media.nameRomaji) + media.synonyms)
        .mapNotNull { it?.trim()?.takeIf { t -> t.isNotEmpty() && t != "null" } }
        .distinctBy { it.lowercase() }
        .filterNot { it.equals(media.userPreferredName, ignoreCase = true) }
        .map { title ->
            OtherTitle(
                title,
                when {
                    title == english && english != romaji -> R.string.title_kind_english
                    title == romaji -> R.string.title_kind_romaji
                    title.any { UnicodeScript.of(it.code) in NATIVE_SCRIPTS } -> R.string.title_kind_native
                    else -> R.string.title_kind_alternative
                },
            )
        }
}

/** "Most popular 2023", "Highest rated all time": what the rank counts, without the rank itself. */
fun rankingWords(rank: MediaRank): String {
    val counted = (rank.context?.takeIf { it.isNotBlank() } ?: when (rank.type) {
        "POPULAR" -> "most popular"
        "RATED" -> "highest rated"
        else -> ""
    }).split(" ").filter { it.isNotBlank() }.joinToString(" ") { it.lowercase() }.replaceFirstChar(Char::titlecase)
    val saysAllTime = counted.contains("All Time", ignoreCase = true)
    val season = rank.season?.name?.lowercase()?.replaceFirstChar(Char::titlecase)
    val time = if (rank.allTime == true || saysAllTime) "all time".takeIf { !saysAllTime }
    else listOfNotNull(season, rank.year?.toString()).joinToString(" ")
    return listOfNotNull(counted, time?.ifEmpty { null }).joinToString(" ")
}
