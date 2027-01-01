package ani.dantotsu.media.anime

import ani.dantotsu.others.IdMappers
import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.Media
import ani.dantotsu.others.AniSkip
import ani.dantotsu.others.IntroDbService
import ani.dantotsu.others.firstNonEmptyProvider
import ani.dantotsu.others.sanitizedStamps
import ani.dantotsu.others.shouldQueryLiveSkip
import ani.dantotsu.others.suspendNullOnError

/** Where the opening, ending and recap of an episode are. [duration] in seconds, 0 when it isn't known. [csv] looks into the saved list. */
internal suspend fun loadSkipTimes(
    media: Media?, malId: Int?, episodeNum: Int, duration: Long, useProxy: Boolean, episode: Episode?,
    csv: suspend (malId: Int, episode: Int, durationSec: Long?) -> List<AniSkip.Stamp>?,
): List<AniSkip.Stamp>? {
    // Provider fallback chain (upstream 36d57c56): live AniSkip API →
    // offline CSV dump DB → IntroDB APIs. Live AniSkip needs a known
    // duration; CSV/IntroDB bounded ranges may run without one, while
    // open-ended credits still require duration (handled inside
    // IntroDbService). Cancellation aborts the chain via rethrow.
    val durationSec = duration.takeIf { it > 0 }
    val durationMs = durationSec?.times(1000)
    return firstNonEmptyProvider(
        {
            // Non-null asserted: shouldQueryLiveSkip is the single
            // definition of this gate (unit-proved).
            if (shouldQueryLiveSkip(malId, durationSec)) {
                AniSkip.getResult(malId!!, episodeNum, durationSec!!, useProxy)
                    ?.sanitizedStamps(durationSec)
            } else {
                null
            }
        },
        {
            if (malId != null) {
                csv(malId, episodeNum, durationSec)
            } else {
                null
            }
        },
        {
            val imdbId = media?.idIMDB
                ?: media?.id?.let { suspendNullOnError { IdMappers.getImdbId(it) } }
            // One mapper lookup serves both ids (TVDB is TheIntroDB v4's key).
            val mappedIds = media?.id?.let { suspendNullOnError { IdMappers.getIds(it) } }
            val tmdbId = media?.idTMDB?.toIntOrNull() ?: mappedIds?.tmdbId
            val tvdbId = mappedIds?.tvdbId
            // External season/episode via the existing mapper seam;
            // S1 + local number is the documented fallback when the
            // mapper cannot resolve (previous behavior).
            val mapped = if (media != null) {
                suspendNullOnError {
                    EpisodeMapper.mapEpisode(media, episodeNum, episode)
                }
            } else {
                null
            }
            val season = (mapped?.season ?: 1).toString()
            val ep = (mapped?.episode ?: episodeNum).toString()
            IntroDbService.getSkipTimes(
                imdbId = imdbId,
                tmdbId = tmdbId,
                tvdbId = tvdbId,
                season = season,
                episode = ep,
                durationMs = durationMs
            )
        }
    )?.sanitizedStamps(durationSec)
}

internal fun eu.kanade.tachiyomi.animesource.model.TimeStamp.toAniSkipStamp(): AniSkip.Stamp {
    val skipType = when (type) {
        eu.kanade.tachiyomi.animesource.model.ChapterType.Opening -> "op"
        eu.kanade.tachiyomi.animesource.model.ChapterType.Ending -> "ed"
        eu.kanade.tachiyomi.animesource.model.ChapterType.Recap -> "recap"
        eu.kanade.tachiyomi.animesource.model.ChapterType.MixedOp -> "mixed-op"
        eu.kanade.tachiyomi.animesource.model.ChapterType.Other ->
            name.lowercase().replace(" ", "-").ifEmpty { "other" }
    }
    return AniSkip.Stamp(
        interval = AniSkip.AniSkipInterval(start, end),
        skipType = skipType,
        skipId = name,
        // episodeLength represents total episode duration; use 0.0 as a sentinel since
        // extension timestamps don't carry the full episode length
        episodeLength = 0.0
    )
}
