package ani.dantotsu.media.anime

import ani.dantotsu.media.Author
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.Studio
import java.io.Serializable

data class Anime(
    var totalEpisodes: Int? = null,

    var episodeDuration: Int? = null,
    var season: String? = null,
    var seasonYear: Int? = null,

    var op: ArrayList<String> = arrayListOf(),
    var ed: ArrayList<String> = arrayListOf(),

    var mainStudio: Studio? = null,
    var producers: ArrayList<Studio>? = null,
    var author: Author? = null,

    var youtube: String? = null,
    var nextAiringEpisode: Int? = null,
    var nextAiringEpisodeTime: Long? = null,

    var selectedEpisode: String? = null,
    var episodes: MutableMap<String, Episode>? = null,
    var slug: String? = null,
    var kitsuEpisodes: Map<String, Episode>? = null,
    var fillerEpisodes: Map<String, Episode>? = null,
    var anifyEpisodes: Map<String, Episode>? = null,
) : Serializable

fun Map<String, Episode>.getEpisode(key: String?): Episode? {
    if (key == null) return null
    this[key]?.let { return it }
    values.firstOrNull { it.number == key }?.let { return it }
    val normalized = normalizeEpisodeLookupKey(key) ?: return null
    this[normalized]?.let { return it }
    return values.firstOrNull { normalizeEpisodeLookupKey(it.number) == normalized }
}

internal fun normalizeEpisodeLookupKey(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val num = raw.trim().toFloatOrNull() ?: MediaNameAdapter.findEpisodeNumber(raw) ?: return null
    return if (num % 1f == 0f) num.toInt().toString() else num.toString()
}

fun Map<String, Episode>.getEpisodeKey(keyOrNumber: String?): String? {
    if (keyOrNumber == null) return null
    if (this.containsKey(keyOrNumber)) return keyOrNumber
    return entries.firstOrNull { it.value.number == keyOrNumber }?.key
}
