package ani.dantotsu.media.anime

import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.Media
import ani.dantotsu.others.Anify
import ani.dantotsu.others.IdMappers
import ani.dantotsu.others.TmdbService
import ani.dantotsu.others.suspendNullOnError

/** What AniZip, Kitsu and MyAnimeList know about episodes, added to the ones a source lists. */
object EpisodeMetadata {
    /** Titles, stories and pictures from AniZip, or from TMDB while AniZip doesn't know the title yet. */
    suspend fun aniZip(media: Media): Map<String, Episode> {
        val episodes = Anify.fetchAndParseMetadata(anilistId = media.id.takeIf { it != 0 }, malId = media.idMAL)
        if (episodes.isNotEmpty()) return episodes
        // MAX MERGE M5 correction 3 (upstream 36d57c56 TMDB
        // fallback, fixed): resolve every relevant local episode
        // through EpisodeMapper, fetch each required TMDB season
        // once, and translate rows back to local keys AND local
        // Episode.number. Local domain: authoritative total when
        // known, else already-known local episode keys; with
        // neither, omit rather than inject unverified S1 data.
        val tmdbId = media.idTMDB?.toIntOrNull() ?: suspendNullOnError { IdMappers.getIds(media.id)?.tmdbId }
        if (tmdbId != null && tmdbId > 0) {
            val total = media.anime?.totalEpisodes ?: 0
            val localKeys = if (total > 0) (1..total).map { it.toString() } else media.anime?.episodes?.keys?.toList().orEmpty()
            if (localKeys.isEmpty()) return emptyMap()
            return TmdbService.resolveTmdbEpisodes(
                localKeys,
                mapEpisode = { key -> EpisodeMapper.mapEpisode(media, key.toIntOrNull() ?: 1) },
                fetchSeason = { season -> TmdbService.getEpisodeDetails(tmdbId, season) },
            )
        }
        // no id mapping yet (a new season, usually): find the
        // season by title and the show's own start date
        val start = media.startDate?.let { date ->
            val (year, month, day) = Triple(date.year, date.month, date.day)
            if (year != null && month != null && day != null) "%04d-%02d-%02d".format(year, month, day) else null
        } ?: return emptyMap()
        return TmdbService.findEpisodesByAirDate(listOf(media.name, media.nameRomaji), start).orEmpty()
    }

    /** Fills [episodes] with what [anime] has from the three. With [kitsuWins], Kitsu's words and pictures go before AniZip's. */
    fun addTo(episodes: Map<String, Episode>, anime: Anime?, kitsuWins: Boolean) {
        fun Map<String, Episode>?.of(number: String) = this?.let { it[number] ?: it.getEpisode(number) }
        episodes.forEach { (key, episode) ->
            val number = episode.number
            // Jikan: lowest for metadata, primary source for the filler flag
            anime?.fillerEpisodes.of(number)?.let {
                episode.filler = episode.filler || it.filler
                episode.date = it.date ?: episode.date
            }
            val kitsu = {
                anime?.kitsuEpisodes.of(number)?.let {
                    episode.desc = it.desc ?: episode.desc
                    episode.thumb = it.thumb ?: episode.thumb
                }
            }
            val aniZip = {
                anime?.anifyEpisodes.of(number)?.let {
                    episode.desc = it.desc ?: episode.desc
                    episode.thumb = it.thumb ?: episode.thumb
                    episode.rating = it.extra?.get("rating") ?: episode.rating
                    it.extra?.get("airDate")?.takeIf(String::isNotBlank)?.let { date -> episode.date = date.substringBefore("T") }
                }
            }
            if (kitsuWins) { aniZip(); kitsu() } else { kitsu(); aniZip() }
            // Title fallback order: AniZip English -> Kitsu -> Jikan/MAL -> "Episode X"
            episode.title = EpisodeTitles.fromMetadata(anime, number) ?: EpisodeTitles.fallback(key, episode)
        }
    }
}
