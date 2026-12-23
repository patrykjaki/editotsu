package com.lagradost.cloudstream3.syncproviders.providers

import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.syncproviders.SyncAPI

/** Shapes of AniList's answers that plugins read their own requests into. */
class AniListApi : SyncAPI() {

    data class Title(
        @JsonProperty("english") val english: String?,
        @JsonProperty("romaji") val romaji: String?,
    ) {
        companion object { @JvmField val `$stable` = 0 }
    }

    data class CoverImage(
        @JsonProperty("medium") val medium: String?,
        @JsonProperty("large") val large: String?,
        @JsonProperty("extraLarge") val extraLarge: String?,
    ) {
        companion object { @JvmField val `$stable` = 0 }
    }

    data class LikePageInfo(
        @JsonProperty("total") val total: Int?,
        @JsonProperty("currentPage") val currentPage: Int?,
        @JsonProperty("lastPage") val lastPage: Int?,
        @JsonProperty("perPage") val perPage: Int?,
        @JsonProperty("hasNextPage") val hasNextPage: Boolean?,
    ) {
        companion object { @JvmField val `$stable` = 0 }
    }

    data class SeasonNextAiringEpisode(
        @JsonProperty("episode") val episode: Int?,
        @JsonProperty("timeUntilAiring") val timeUntilAiring: Int?,
    ) {
        companion object { @JvmField val `$stable` = 0 }
    }

    data class RecommendationConnection(@JsonProperty("edges") val edges: List<RecommendationEdge> = emptyList()) {
        companion object { @JvmField val `$stable` = 0 }
    }

    data class RecommendationEdge(@JsonProperty("node") val node: Recommendation)
    data class Recommendation(@JsonProperty("mediaRecommendation") val mediaRecommendation: RecommendedMedia?)
    data class RecommendedMedia(
        @JsonProperty("id") val id: Int?,
        @JsonProperty("title") val title: MediaTitle?,
        @JsonProperty("coverImage") val coverImage: MediaCoverImage?,
    )
    data class MediaTitle(
        @JsonProperty("english") val english: String?,
        @JsonProperty("romaji") val romaji: String?,
    )
    data class MediaCoverImage(@JsonProperty("large") val large: String?)
}
