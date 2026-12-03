package ani.dantotsu.others

import ani.dantotsu.client
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.tryWithSuspend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap

object Jikan {

    private data class CachedEpisodes(
        val episodes: Map<String, Episode>,
        val fetchedAtMs: Long,
    )

    private const val CACHE_TTL_MS = 6L * 60 * 60 * 1000 // 6 hours
    private const val PAGE_DELAY_MS = 380L
    private val episodeCache = ConcurrentHashMap<Int, CachedEpisodes>()

    // Upstream 5ffa682b: fallback mirrors against rate-limit/outage.
    val apiUrls = listOf(
        "https://api.jikan.moe/v4/",
        "https://jikanfortheweebs.midnightignite.me/v4/",
        "https://api.tenrai.org/v1/"
    )

    suspend inline fun <reified T : Any> query(endpoint: String): T? {
        val cleanEndpoint = endpoint.removePrefix("/")
        for (base in apiUrls) {
            val res = tryWithSuspend {
                val response = client.get("$base$cleanEndpoint")
                if (response.code in 200..299) {
                    response.parsed<T>()
                } else null
            }
            if (res != null) return res
        }
        return null
    }

    suspend fun getEpisodes(
        malId: Int,
        onPage: ((Map<String, Episode>) -> Unit)? = null,
    ): Map<String, Episode> {
        val now = System.currentTimeMillis()
        episodeCache[malId]?.let { cached ->
            if (now - cached.fetchedAtMs < CACHE_TTL_MS && cached.episodes.isNotEmpty()) {
                onPage?.invoke(cached.episodes)
                return cached.episodes
            }
        }
        var hasNextPage = true
        var page = 0
        val eps = mutableMapOf<String, Episode>()
        while (hasNextPage) {
            if (page > 0) kotlinx.coroutines.delay(PAGE_DELAY_MS)
            page++
            val res = query<EpisodeResponse>("anime/$malId/episodes?page=$page")
            val pageData = res?.data
            if (!pageData.isNullOrEmpty()) {
                pageData.forEach {
                    val ep = it.malID.toString()
                    eps[ep] = Episode(
                        ep, title = it.title,
                        filler = it.filler,
                        date = it.aired?.substringBefore("T")
                    )
                }
                onPage?.invoke(eps.toMap())
            }
            hasNextPage = res?.pagination?.hasNextPage == true
        }
        if (eps.isNotEmpty()) {
            val snapshot = eps.toMap()
            episodeCache[malId] = CachedEpisodes(snapshot, System.currentTimeMillis())
            return snapshot
        }
        return eps
    }

    @Serializable
    data class EpisodeResponse(
        val pagination: Pagination? = null,
        val data: List<Datum>? = null
    ) {
        @Serializable
        data class Datum(
            @SerialName("mal_id")
            val malID: Int,
            val title: String? = null,
            val filler: Boolean,
            val aired: String? = null,
            //            val recap: Boolean,
        )

        @Serializable
        data class Pagination(
            @SerialName("has_next_page")
            val hasNextPage: Boolean? = null
        )
    }

}


