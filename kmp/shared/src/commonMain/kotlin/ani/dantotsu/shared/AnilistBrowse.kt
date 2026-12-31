package ani.dantotsu.shared

import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class MediaKind(val api: String) { ANIME("ANIME"), MANGA("MANGA") }

@Serializable
data class Title(val userPreferred: String? = null)

@Serializable
data class Cover(val extraLarge: String? = null, val large: String? = null)

@Serializable
data class MediaCard(
    val id: Int,
    val title: Title = Title(),
    val coverImage: Cover = Cover(),
    val bannerImage: String? = null,
    val meanScore: Int? = null,
    val status: String? = null,
    val format: String? = null,
    val episodes: Int? = null,
    val chapters: Int? = null,
    val genres: List<String> = emptyList(),
) {
    val name get() = title.userPreferred.orEmpty()
}

@Serializable
data class MediaDetails(
    val id: Int,
    val description: String? = null,
    val seasonYear: Int? = null,
    val duration: Int? = null,
    val siteUrl: String? = null,
    val relations: Relations = Relations(),
    val recommendations: Recommendations = Recommendations(),
) {
    val related get() = relations.edges.mapNotNull { it.node }.filter { it.format != "MUSIC" }.distinctBy { it.id }
    val recommended get() = recommendations.nodes.mapNotNull { it.mediaRecommendation }.distinctBy { it.id }
}

@Serializable
data class Relations(val edges: List<Edge> = emptyList()) {
    @Serializable
    data class Edge(val node: MediaCard? = null)
}

@Serializable
data class Recommendations(val nodes: List<Node> = emptyList()) {
    @Serializable
    data class Node(val mediaRecommendation: MediaCard? = null)
}

@Serializable
data class Page(val media: List<MediaCard> = emptyList())

@Serializable
data class BrowseRows(val trending: Page = Page(), val popular: Page = Page(), val top: Page = Page())

/** [seconds] is how long AniList asked to wait, when it said so. */
class AnilistException(val busy: Boolean, val seconds: Int? = null) : Exception()

/** What AniList shows without an account. One request per screen, for it allows few per minute. */
class AnilistBrowse(private val client: HttpClient = HttpClient()) {

    suspend fun rows(kind: MediaKind): BrowseRows = ask(ROWS, buildJsonObject { put("type", kind.api) })

    suspend fun search(kind: MediaKind, text: String): List<MediaCard> =
        ask<SearchAnswer>(SEARCH, buildJsonObject { put("type", kind.api); put("text", text) }).page.media

    suspend fun details(id: Int): MediaDetails? =
        ask<DetailsAnswer>(DETAILS, buildJsonObject { put("id", id) }).media

    private suspend inline fun <reified T> ask(query: String, variables: JsonObject): T {
        val answer = client.post(URL) {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("query", query); put("variables", variables) }.toString())
        }
        if (!answer.status.isSuccess()) {
            throw AnilistException(busy = answer.status.value == 429, answer.headers["Retry-After"]?.toIntOrNull())
        }
        return read<T>(answer.bodyAsText())
    }

    @Serializable
    private data class SearchAnswer(val page: Page = Page())

    @Serializable
    private data class DetailsAnswer(val media: MediaDetails? = null)

    @Serializable
    internal data class Answer<T>(val data: T? = null)

    companion object {
        private const val URL = "https://graphql.anilist.co"
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        private const val CARD = "id title{userPreferred}coverImage{extraLarge large}bannerImage meanScore status " +
            "format episodes chapters genres"
        private const val ROWS = "query(\$type:MediaType){" +
            "trending:Page(perPage:20){media(type:\$type,sort:TRENDING_DESC,isAdult:false){$CARD}}" +
            "popular:Page(perPage:20){media(type:\$type,sort:POPULARITY_DESC,isAdult:false,status:RELEASING){$CARD}}" +
            "top:Page(perPage:20){media(type:\$type,sort:SCORE_DESC,isAdult:false){$CARD}}}"
        private const val SEARCH = "query(\$type:MediaType,\$text:String){" +
            "page:Page(perPage:40){media(type:\$type,search:\$text,isAdult:false){$CARD}}}"
        private const val DETAILS = "query(\$id:Int){media:Media(id:\$id){id description(asHtml:false)seasonYear duration " +
            "siteUrl relations{edges{node{$CARD}}}" +
            "recommendations(perPage:20,sort:RATING_DESC){nodes{mediaRecommendation{$CARD}}}}}"

        internal inline fun <reified T> read(text: String): T =
            json.decodeFromString<Answer<T>>(text).data ?: throw AnilistException(busy = false)
    }
}

private val breaks = Regex("(?i)<br\\s*/?>\\s*")
private val tags = Regex("<[^>]*>")
private val gaps = Regex("\n{3,}")

/** AniList's descriptions carry a little HTML; this leaves the text. */
fun plainText(description: String): String = description
    .replace(breaks, "\n").replace(tags, "")
    .replace("&quot;", "\"").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    .replace(gaps, "\n\n").trim()
