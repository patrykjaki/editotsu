package ani.dantotsu.media

import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.MediaRank

/** The search behind a ranking ("#50 Most popular 2023"): the list in which the title holds that place. */
object RankingSearch {
    /** Extras for [SearchActivity]. A ranking counts one format only, so the search does too. */
    fun extras(rank: MediaRank, type: String): Map<String, String> = buildMap {
        put("type", type)
        put("sortBy", if (rank.type == "POPULAR") Anilist.sortBy[1] else Anilist.sortBy[0])
        rank.format?.let { put("format", it.toString()) }
        if (rank.allTime != true) {
            rank.year?.let { put("seasonYear", it.toString()) }
            rank.season?.let { put("season", it.name) }
        }
    }
}
