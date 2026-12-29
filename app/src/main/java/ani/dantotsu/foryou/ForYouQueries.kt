package ani.dantotsu.foryou

/** What "For you" asks AniList. Every aliased field counts as one request against its limit. */
object ForYouQueries {
    /** The most entries AniList gives in one part of a list. */
    private const val LIST_PART = 500

    private const val TITLE =
        "id idMal isAdult type format status(version: 2) episodes chapters volumes nextAiringEpisode { episode } " +
            "popularity meanScore isFavourite title { english romaji userPreferred } bannerImage coverImage { large } " +
            "description genres tags { name rank isMediaSpoiler } " +
            "mediaListEntry { progress progressVolumes private score(format: POINT_100) status } " +
            "relations { edges { relationType(version: 3) node { id type mediaListEntry { status } } } }"

    private fun listPart(userId: Int, type: String) =
        "MediaListCollection(userId: $userId, type: $type, chunk: 1, perChunk: $LIST_PART, sort: UPDATED_TIME_DESC) { lists { entries { " +
            "status score(format: POINT_100) progress repeat private updatedAt completedAt { year month day } " +
            "media { id type isAdult isFavourite episodes chapters title { romaji userPreferred } genres tags { name rank } } } } }"

    /** The latest 500 anime and 500 manga of the list: 2 requests. */
    fun taste(userId: Int): String = "{ anime: ${listPart(userId, "ANIME")} manga: ${listPart(userId, "MANGA")} }"

    private fun forTheList(sort: String, page: Int) =
        "Page(page: $page, perPage: 50) { pageInfo { hasNextPage } recommendations(sort: $sort, onList: true) { " +
            "rating media { id } mediaRecommendation { $TITLE } } }"

    /** The best and the newest recommendations for anything on the list: 2 requests. */
    fun more(page: Int): String =
        "{ recRating: ${forTheList("RATING_DESC", page)} recNew: ${forTheList("ID_DESC", page)} }"

    /** The first page of [more], and the best recommendations for each of [seeds]: 3 requests, 2 without seeds. */
    fun candidates(seeds: List<Int>): String {
        val forSeeds = if (seeds.isEmpty()) "" else
            " seeds: Page(page: 1, perPage: ${seeds.size}) { media(id_in: [${seeds.joinToString()}]) { id " +
                "recommendations(sort: RATING_DESC, perPage: 10) { nodes { rating mediaRecommendation { $TITLE } } } } }"
        return more(1).removeSuffix("}") + forSeeds + " }"
    }
}
