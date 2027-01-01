package ani.dantotsu.connections.subtitles

import ani.dantotsu.client
import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.others.IdMappers
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Locale

/** One subtitle found online, whichever service it is from. */
class OnlineSubtitle(val id: String, val title: String, val provider: String, val language: String, val format: String, private val load: suspend () -> SubtitleText?) {
    suspend fun fetch(): SubtitleText? = load()
}

/** All the services at once. */
object OnlineSubtitles {
    const val WYZIE = "Wyzie"
    const val OPEN = "OpenSubtitles"
    const val SUBSOURCE = "SubSource"
    val PROVIDERS = listOf(WYZIE, OPEN, SUBSOURCE)

    /** What every service has, in the order of the services. One that fails has nothing. */
    suspend fun search(media: Media, imdbId: String?, place: EpisodeMapper.SeasonEpisode, episode: Int, words: String): List<Any> {
        if (imdbId == null) return emptyList()
        val (wyzie, subSource, open, stremio) = coroutineScope {
            listOf<suspend () -> List<Any>>(
                { WyzieSubtitles.getWyzieSubtitles(imdbId, place.season, place.episode) },
                { SubSourceSubtitles.getSubtitles(imdbId, episode, place.season) },
                { OpenSubtitlesRestApi.search(imdbId, episode, place.season, words) },
                { StremioSubtitles.getSubtitles(media, place.season, place.episode) },
            ).map { ask ->
                async {
                    try {
                        ask()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.log("online subtitles: ${e::class.simpleName}")
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        // The last one also brings what the first has, and for an episode it doesn't know the very first episode's.
        val known = wyzie.mapTo(HashSet()) { (it as WyzieSub).url }
        return wyzie + subSource + open + stremio.filter { it is StremioSub && it.url !in known && (!it.id.contains(":1:1") || episode == 1) }
    }

    /** For [episode] of [media]; [words] can name another episode or another title. */
    suspend fun find(media: Media, episode: Episode, words: String): List<OnlineSubtitle> {
        val imdb = media.idIMDB ?: IdMappers.getImdbId(media.id)?.also { media.idIMDB = it }
        val number = MediaNameAdapter.findEpisodeNumber(words)?.toInt() ?: MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt()
            ?: episode.number.filter { it.isDigit() }.toIntOrNull() ?: 1
        return search(media, imdb, EpisodeMapper.mapEpisode(media, number, episode), number, words).mapNotNull(::of)
    }

    private fun of(found: Any): OnlineSubtitle? = when (found) {
        is WyzieSub -> OnlineSubtitle(found.url, found.displayLabel.ifBlank { mapLanguageCode(found.language) }, WYZIE, mapLanguageCode(found.language), found.format.uppercase(Locale.ROOT)) { at(found.url) }
        is SubSourceSub -> OnlineSubtitle(found.id, found.releaseName.ifBlank { mapLanguageCode(found.lang) }, SUBSOURCE, mapLanguageCode(found.lang), "SRT") {
            SubSourceSubtitles.downloadSubtitleContent(found.id)?.let { (name, content) -> SubtitleText.of(content, name) }
        }
        is OpenSubRestItem -> OnlineSubtitle("${found.fileId}", found.fileName.ifBlank { mapLanguageCode(found.language) }, OPEN, mapLanguageCode(found.language), "SRT") {
            OpenSubtitlesRestApi.getDownloadUrl(found.fileId)?.let { at(it) }
        }
        is StremioSub -> OnlineSubtitle(found.id.ifBlank { found.url }, mapLanguageCode(found.lang), OPEN, mapLanguageCode(found.lang), "SRT") { at(found.url) }
        else -> null
    }

    private suspend fun at(url: String): SubtitleText? = client.get(url).takeIf { it.isSuccessful }?.text?.takeIf { it.isNotBlank() }?.let { SubtitleText.of(it) }
}

/** The name of a language the services send as a code. */
fun mapLanguageCode(isoCode: String): String = when (isoCode.lowercase(Locale.ROOT)) {
    "eng", "en", "en-us", "en-gb" -> "English"
    "spa", "es", "es-es", "es-419", "es-la" -> "Spanish"
    "fra", "fr", "fr-fr" -> "French"
    "deu", "de", "de-de" -> "German"
    "ita", "it", "it-it" -> "Italian"
    "por", "pt", "pt-br", "pt-pt" -> "Portuguese"
    "rus", "ru", "ru-ru" -> "Russian"
    "jpn", "ja", "ja-jp" -> "Japanese"
    "zho", "chi", "zh", "zh-cn", "zh-tw" -> "Chinese"
    "ara", "ar", "ar-me", "ar-sa" -> "Arabic"
    "hin", "hi" -> "Hindi"
    "kor", "ko", "ko-kr" -> "Korean"
    "pol", "pl", "pl-pl" -> "Polish"
    "tur", "tr", "tr-tr" -> "Turkish"
    "hun", "hu" -> "Hungarian"
    "ron", "ro", "ro-ro" -> "Romanian"
    "ell", "el", "el-gr" -> "Greek"
    "cze", "cs" -> "Czech"
    "swe", "sv", "sv-se" -> "Swedish"
    "dan", "da" -> "Danish"
    "fin", "fi" -> "Finnish"
    "nor", "no" -> "Norwegian"
    "nld", "nl" -> "Dutch"
    "tha", "th" -> "Thai"
    "vie", "vi" -> "Vietnamese"
    "ind", "id" -> "Indonesian"
    "ukr", "uk", "uk-uk" -> "Ukrainian"
    "heb", "he", "he-il" -> "Hebrew"
    "bul", "bg" -> "Bulgarian"
    "hrv", "hr" -> "Croatian"
    "slk", "sk" -> "Slovak"
    "slv", "sl" -> "Slovenian"
    "mon", "mn" -> "Mongolian"
    "srp", "sr" -> "Serbian"
    else -> isoCode
}

/** Whether [langText], a code or a name, is [filterLanguage], an English name or "All". */
fun matchesLanguage(langText: String, filterLanguage: String): Boolean {
    if (filterLanguage.equals("All", ignoreCase = true)) return true
    val mapped = mapLanguageCode(langText)
    if (mapped.contains(filterLanguage, ignoreCase = true)) return true
    if (langText.contains(filterLanguage, ignoreCase = true)) return true

    val matchCodes = when (filterLanguage.lowercase(Locale.ROOT)) {
        "english" -> listOf("eng", "en", "en-us", "en-gb")
        "spanish" -> listOf("spa", "es", "es-es", "es-419", "es-la")
        "french" -> listOf("fra", "fre", "fr", "fr-fr")
        "german" -> listOf("deu", "ger", "de", "de-de")
        "portuguese" -> listOf("por", "pt", "pt-br", "pt-pt")
        "arabic" -> listOf("ara", "ar", "ar-me", "ar-sa")
        "russian" -> listOf("rus", "ru", "ru-ru")
        "japanese" -> listOf("jpn", "ja", "ja-jp")
        "chinese" -> listOf("zho", "chi", "zh", "zh-cn", "zh-tw")
        "hindi" -> listOf("hin", "hi")
        "korean" -> listOf("kor", "ko", "ko-kr")
        "polish" -> listOf("pol", "pl")
        "turkish" -> listOf("tur", "tr")
        "indonesian" -> listOf("ind", "id")
        "vietnamese" -> listOf("vie", "vi")
        "thai" -> listOf("tha", "th")
        "italian" -> listOf("ita", "it")
        else -> listOf(filterLanguage.lowercase(Locale.ROOT))
    }
    val lower = langText.lowercase(Locale.ROOT)
    return matchCodes.any { lower.contains(it) }
}
