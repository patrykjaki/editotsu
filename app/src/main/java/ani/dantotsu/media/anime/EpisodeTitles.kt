package ani.dantotsu.media.anime

import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.anime.player.PlayerDisplayFormat

/**
 * Episode titles as the app shows them: the episode list, the player and Discord.
 * The episode list and one-tap play both go through here so a source's raw
 * "Episode 12 - Title" never reaches the player or Discord.
 */
object EpisodeTitles {
    // "Episode 12 - ", "Ep. 12: ", "EP12 | ", "E12. "
    private val NUMBER_PREFIX =
        Regex("""^\s*(?:episode|ep\.?|e)\s*\d+(?:\.\d+)?\s*(?:[-–—:|.]\s*)?""", RegexOption.IGNORE_CASE)

    /** AniDB writes an apostrophe as a backtick ("The Journey`s End"). */
    fun clean(value: String?): String? = value?.replace('`', '\'')?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    /** Title order: AniZip English -> Kitsu -> Jikan/MAL. */
    fun fromMetadata(anime: Anime?, epNum: String): String? {
        fun Map<String, Episode>?.title() = this?.let { clean((it[epNum] ?: it.getEpisode(epNum))?.title) }
        return anime?.anifyEpisodes.title() ?: anime?.kitsuEpisodes.title() ?: anime?.fillerEpisodes.title()
    }

    /** "Episode 12", whole numbers without ".0". */
    fun fallback(key: String, episode: Episode): String {
        val parsed = MediaNameAdapter.findEpisodeNumber(episode.number)
            ?: MediaNameAdapter.findEpisodeNumber(key)
            ?: episode.number
        return "Episode ${PlayerDisplayFormat.episodeNumber(parsed.toString())}"
    }

    /** A source's own title without its leading episode number; null when nothing else is left. */
    fun sourceTitle(raw: String?): String? {
        val title = clean(raw) ?: return null
        val rest = title.replaceFirst(NUMBER_PREFIX, "").trim()
        return rest.takeIf { it.isNotEmpty() && it.any(Char::isLetter) }
    }

    /** One-tap play: metadata when loaded, else the source title without its number, else "Episode N". */
    fun forPlayback(anime: Anime?, key: String, episode: Episode): String =
        fromMetadata(anime, episode.number) ?: sourceTitle(episode.title) ?: fallback(key, episode)
}
