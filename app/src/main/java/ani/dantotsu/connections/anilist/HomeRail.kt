package ani.dantotsu.connections.anilist

import androidx.annotation.StringRes
import ani.dantotsu.R

/** A row of titles on the Anime or Manga page: its name in AniList's answer and MyAnimeList's ranking for it. */
enum class HomeRail(val key: String, val malRanking: String, @StringRes val title: Int) {
    UPDATED("recentUpdates", "airing", R.string.updated),
    MOVIES("trendingMovies", "bypopularity", R.string.trending_movies),
    MANGA("trendingManga", "manga", R.string.trending_manga),
    MANHWA("trendingManhwa", "manhwa", R.string.trending_manhwa),
    NOVEL("trendingNovel", "novels", R.string.trending_novel),
    TOP_RATED("topRated", "all", R.string.top_rated),
    MOST_FAVOURITE("mostFav", "favorite", R.string.most_favourite),
}
