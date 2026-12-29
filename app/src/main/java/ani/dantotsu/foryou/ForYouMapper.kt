package ani.dantotsu.foryou

import ani.dantotsu.connections.anilist.api.MediaListCollection
import ani.dantotsu.connections.anilist.api.MediaListStatus
import ani.dantotsu.connections.anilist.api.MediaRelation
import ani.dantotsu.connections.anilist.api.MediaStatus
import ani.dantotsu.connections.anilist.api.MediaTag
import ani.dantotsu.connections.anilist.api.MediaType
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.home.completedTimestampSec
import ani.dantotsu.connections.anilist.api.Media as ApiMedia

/** Turns AniList's answers into what [Recommender] works with. */
internal object ForYouMapper {

    fun listed(data: Query.TasteResponse.Data): List<ListedTitle> =
        (titles(data.anime) + titles(data.manga)).distinctBy { it.id }

    private fun titles(list: MediaListCollection?): List<ListedTitle> =
        list?.lists.orEmpty().flatMap { it.entries.orEmpty() }.mapNotNull { entry ->
            val media = entry.media ?: return@mapNotNull null
            ListedTitle(
                id = media.id,
                isAnime = media.type != MediaType.MANGA,
                title = media.title?.userPreferred.orEmpty(),
                status = status(entry.status) ?: return@mapNotNull null,
                score = entry.score?.toInt() ?: 0,
                progress = entry.progress ?: 0,
                total = media.episodes ?: media.chapters,
                repeats = entry.repeat ?: 0,
                favourite = media.isFavourite == true,
                lastSeenSec = completedTimestampSec(
                    entry.completedAt?.year, entry.completedAt?.month, entry.completedAt?.day, entry.updatedAt?.toLong(),
                ),
                genres = media.genres.orEmpty(),
                tags = tags(media.tags),
                isAdult = media.isAdult == true,
                isPrivate = entry.private == true,
            )
        }

    /** Every recommended title of the answer with the list title it is for; the same one can be there twice. */
    fun recommended(data: Query.RecommendationsResponse.Data): List<Pair<ApiMedia, Candidate>> {
        val general = (data.recRating?.recommendations.orEmpty() + data.recNew?.recommendations.orEmpty())
            .map { Triple(it.media?.id, it.rating, it.mediaRecommendation) }
        val forSeeds = data.seeds?.media.orEmpty().flatMap { seed ->
            seed.recommendations?.nodes.orEmpty().map { Triple(seed.id, it.rating, it.mediaRecommendation) }
        }
        return (forSeeds + general).mapNotNull { (from, votes, media) ->
            if (media == null || from == null) null else media to candidate(media, mapOf(from to (votes ?: 0)))
        }
    }

    private fun candidate(media: ApiMedia, from: Map<Int, Int>) = Candidate(
        id = media.id,
        isAnime = media.type != MediaType.MANGA,
        title = media.title?.userPreferred.orEmpty(),
        recommendedFrom = from,
        genres = media.genres.orEmpty(),
        tags = tags(media.tags),
        popularity = media.popularity ?: 0,
        meanScore = media.meanScore,
        released = media.status != MediaStatus.NOT_YET_RELEASED,
        isAdult = media.isAdult == true,
        listStatus = status(media.mediaListEntry?.status),
        related = media.relations?.edges.orEmpty().mapNotNull { edge ->
            val node = edge.node ?: return@mapNotNull null
            RelatedTitle(node.id, kind(edge.relationType), node.type != MediaType.MANGA, status(node.mediaListEntry?.status))
        },
    )

    private fun tags(tags: List<MediaTag>?): Map<String, Int> = tags.orEmpty().associate { it.name to (it.rank ?: 50) }

    private fun kind(relation: MediaRelation?): RelationKind = when (relation) {
        MediaRelation.PREQUEL, MediaRelation.PARENT -> RelationKind.PREVIOUS
        MediaRelation.CHARACTER, MediaRelation.OTHER, MediaRelation.SAME_UNIVERSE, null -> RelationKind.LOOSE
        else -> RelationKind.SAME_STORY
    }

    private fun status(status: MediaListStatus?): ListStatus? = when (status) {
        MediaListStatus.CURRENT -> ListStatus.CURRENT
        MediaListStatus.PLANNING -> ListStatus.PLANNING
        MediaListStatus.COMPLETED -> ListStatus.COMPLETED
        MediaListStatus.DROPPED -> ListStatus.DROPPED
        MediaListStatus.PAUSED -> ListStatus.PAUSED
        MediaListStatus.REPEATING -> ListStatus.REPEATING
        null -> null
    }
}
