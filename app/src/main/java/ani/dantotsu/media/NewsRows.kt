package ani.dantotsu.media

import ani.dantotsu.client
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.tryWithSuspend
import java.io.Serializable
import java.util.Calendar
import java.util.Date

data class NewsItem(
    val title: String,
    val url: String,
    val date: Date?
) : Serializable

suspend fun mediaNews(media: Media): List<NewsItem> {
    val isAnime = media.anime != null || media.format in listOf("TV", "TV_SHORT", "MOVIE", "SPECIAL", "OVA", "ONA", "MUSIC")
    return if (isAnime) getAnimeNews(media) else getMangaNovelNews(media)
}

suspend fun getAnimeNews(media: Media): List<NewsItem> {
    return tryWithSuspend {
        var malId = media.idMAL
        if (malId == null || malId == 0) {
            malId = ani.dantotsu.others.IdMappers.getMalId(media.id)
        }
        if (malId == null || malId == 0) {
            malId = runCatching {
                Anilist.query.getMedia(media.id)?.idMAL
            }.getOrNull()
            if (malId != null && malId != 0) {
                media.idMAL = malId
            }
        }
        val targetId = malId?.takeIf { it != 0 } ?: return@tryWithSuspend emptyList()

        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            "Accept" to "application/json, text/plain, */*"
        )

        suspend fun fetchKuroiruNews(id: Int): List<NewsItem> {
            val jsonStr = runCatching {
                val res = client.get("https://kuroiru.co/api/anime/$id", headers = headers)
                if (res.isSuccessful) res.text else null
            }.getOrNull() ?: return emptyList()

            val root = runCatching { org.json.JSONObject(jsonStr) }.getOrNull()
                ?: return emptyList()
            val newsArr = root.optJSONArray("news") ?: return emptyList()
            val list = mutableListOf<NewsItem>()
            for (i in 0 until newsArr.length()) {
                val itemObj = newsArr.getJSONObject(i)
                val timeMs = itemObj.optLong("time", 0L)
                val rawTitle = itemObj.optString("title", "")
                val title = org.jsoup.parser.Parser.unescapeEntities(rawTitle, false)
                val rawLink = itemObj.optString("link", "")
                val link = normalizeKuroiruLink(rawLink)
                if (title.isNotEmpty() && link.isNotEmpty()) {
                    list.add(
                        NewsItem(
                            title = title,
                            url = link,
                            date = if (timeMs > 0) Date(timeMs * 1000L) else null
                        )
                    )
                }
            }
            return list
        }

        var result = fetchKuroiruNews(targetId)
        if (result.isEmpty()) {
            val candidateIds = mutableListOf<Int>()
            media.prequel?.idMAL?.let { candidateIds.add(it) }
            media.relations?.forEach { rel ->
                rel.idMAL?.let { candidateIds.add(it) }
            }
            for (candId in candidateIds) {
                if (candId != targetId && candId != 0) {
                    result = fetchKuroiruNews(candId)
                    if (result.isNotEmpty()) break
                }
            }
        }

        result.sortedByDescending { it.date }
    } ?: emptyList()
}

private fun normalizeKuroiruLink(rawLink: String): String {
    val link = rawLink.trim()
    if (link.isEmpty()) return ""
    if (link.startsWith("http://", ignoreCase = true) ||
        link.startsWith("https://", ignoreCase = true)
    ) return link

    if (link.all { it.isDigit() }) {
        return "https://www.animenewsnetwork.com/news/.$link"
    }
    return link
}

suspend fun getMangaNovelNews(media: Media): List<NewsItem> {
    return tryWithSuspend {
        val bakaBase = "https://api.mangabaka.org/v1"
        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            "Accept" to "application/json, text/plain, */*"
        )
        suspend fun getBakaId(): Int? {
            if (media.id > 0) {
                val id = runCatching {
                    val res = client.get("$bakaBase/source/anilist/${media.id}", headers = headers)
                    if (!res.isSuccessful) return@runCatching null
                    val root = org.json.JSONObject(res.text)
                    val seriesArr = root.optJSONObject("data")?.optJSONArray("series")
                    if (seriesArr != null && seriesArr.length() > 0) {
                        seriesArr.getJSONObject(0).optInt("id").takeIf { it != 0 }
                    } else null
                }.getOrNull()
                if (id != null && id != 0) return id
            }

            if (media.idMAL != null && media.idMAL != 0) {
                val id = runCatching {
                    val res = client.get("$bakaBase/source/my-anime-list/${media.idMAL}", headers = headers)
                    if (!res.isSuccessful) return@runCatching null
                    val root = org.json.JSONObject(res.text)
                    val seriesArr = root.optJSONObject("data")?.optJSONArray("series")
                    if (seriesArr != null && seriesArr.length() > 0) {
                        seriesArr.getJSONObject(0).optInt("id").takeIf { it != 0 }
                    } else null
                }.getOrNull()
                if (id != null && id != 0) return id
            }

            val titleToSearch = media.userPreferredName.ifEmpty { media.mainName() }
            if (titleToSearch.isNotEmpty()) {
                val encodedTitle = java.net.URLEncoder.encode(titleToSearch, "UTF-8")
                val id = runCatching {
                    val res = client.get("$bakaBase/series/search?q=$encodedTitle", headers = headers)
                    if (!res.isSuccessful) return@runCatching null
                    val root = org.json.JSONObject(res.text)
                    val seriesArr = root.optJSONArray("data")
                    if (seriesArr != null && seriesArr.length() > 0) {
                        seriesArr.getJSONObject(0).optInt("id").takeIf { it != 0 }
                    } else null
                }.getOrNull()
                if (id != null && id != 0) return id
            }

            return null
        }

        val bakaId = getBakaId() ?: return@tryWithSuspend emptyList()

        val jsonStr = runCatching {
            val res = client.get("$bakaBase/series/$bakaId/news", headers = headers)
            if (res.isSuccessful) res.text else null
        }.getOrNull() ?: return@tryWithSuspend emptyList()

        val root = runCatching { org.json.JSONObject(jsonStr) }.getOrNull()
            ?: return@tryWithSuspend emptyList()
        val newsArr = root.optJSONArray("data") ?: return@tryWithSuspend emptyList()
        val result = mutableListOf<NewsItem>()

        fun parseDate(dateStr: String): Date? {
            if (dateStr.isEmpty()) return null
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd"
            )
            for (fmt in formats) {
                val parsed = runCatching {
                    val sdf = java.text.SimpleDateFormat(fmt, java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }
                    sdf.parse(dateStr)
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return runCatching { Date(java.time.Instant.parse(dateStr).toEpochMilli()) }.getOrNull()
        }

        for (i in 0 until newsArr.length()) {
            val itemObj = newsArr.getJSONObject(i)
            val pubAt = itemObj.optString("published_at", "")
            val date = parseDate(pubAt)
            val rawTitle = itemObj.optString("title", "")
            val title = org.jsoup.parser.Parser.unescapeEntities(rawTitle, false)
            val url = itemObj.optString("url", "")
            if (title.isNotEmpty() && url.isNotEmpty()) {
                result.add(
                    NewsItem(
                        title = title,
                        url = url,
                        date = date
                    )
                )
            }
        }
        result.sortByDescending { it.date }
        result
    } ?: emptyList()
}

/** What a news link opens: a video gets its thumbnail, the rest an icon. */
enum class NewsKind { VIDEO, POST, ARTICLE }

fun newsHost(url: String): String =
    runCatching { java.net.URI(url.trim()).host }.getOrNull().orEmpty()
        .lowercase().removePrefix("www.").removePrefix("m.")

fun newsKind(url: String): NewsKind = when (newsHost(url)) {
    "youtube.com", "youtu.be", "music.youtube.com" -> NewsKind.VIDEO
    "x.com", "twitter.com", "bsky.app", "threads.net" -> NewsKind.POST
    else -> NewsKind.ARTICLE
}

/** Site name under the title; the two common ones by their own name, others by host. */
fun newsSite(url: String): String = when (val host = newsHost(url)) {
    "youtube.com", "youtu.be", "music.youtube.com" -> "YouTube"
    "x.com", "twitter.com" -> "X"
    else -> host
}

/** The video id of a watch, short or youtu.be link; null for anything else. */
fun youtubeId(url: String): String? {
    val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
    val host = newsHost(url)
    val path = uri.path.orEmpty()
    val id = when {
        host == "youtu.be" -> path.trim('/').substringBefore('/')
        host.endsWith("youtube.com") && path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
        host.endsWith("youtube.com") && path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
        host.endsWith("youtube.com") -> uri.rawQuery.orEmpty().split('&')
            .firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
        else -> null
    }
    return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,20}")) }
}

sealed interface NewsRow {
    /** [month] is null for "this week", -1 with year -1 for undated items. */
    data class Header(val year: Int, val month: Int?) : NewsRow
    data class Entry(val item: NewsItem) : NewsRow
}

/**
 * Newest first, under headers: the last 7 days, then one per month, then undated items.
 */
fun newsRows(items: List<NewsItem>, nowMs: Long): List<NewsRow> {
    val weekAgo = nowMs - 7L * 24 * 60 * 60 * 1000
    val dated = items.filter { it.date != null }.sortedByDescending { it.date }
    val undated = items.filter { it.date == null }
    val rows = mutableListOf<NewsRow>()
    var last: NewsRow.Header? = null
    val cal = Calendar.getInstance()
    for (item in dated) {
        val t = item.date!!.time
        val header = if (t >= weekAgo) {
            NewsRow.Header(0, null)
        } else {
            cal.time = Date(t)
            NewsRow.Header(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }
        if (header != last) {
            rows += header
            last = header
        }
        rows += NewsRow.Entry(item)
    }
    if (undated.isNotEmpty()) {
        if (rows.isNotEmpty()) rows += NewsRow.Header(-1, -1)
        undated.forEach { rows += NewsRow.Entry(it) }
    }
    return rows
}

private fun lettersOnly(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

/**
 * Drops a leading quoted show name ("[OSHI NO KO]" Season 4 ...) when it is the show the sheet is
 * for; the sheet already says which show. Anything else is left as it is.
 */
fun newsTitleWithoutShow(title: String, showNames: List<String>): String {
    val t = title.trim()
    val open = t.firstOrNull() ?: return title
    val close = when (open) { '"' -> '"'; '\u201C' -> '\u201D'; '\u300C' -> '\u300D'; else -> return title }
    val end = t.indexOf(close, 1).takeIf { it in 1..80 } ?: return title
    val inner = lettersOnly(t.substring(1, end))
    if (inner.isEmpty()) return title
    val matches = showNames.map(::lettersOnly).filter { it.isNotEmpty() }
        .any { it.startsWith(inner) || inner.startsWith(it) }
    if (!matches) return title
    val rest = t.substring(end + 1).trim().trimStart(':', '-', '\u2013', '\u2014').trim()
    return rest.ifEmpty { title }.replaceFirstChar { it.titlecase() }
}

/** The page's own preview picture (og:image, then twitter:image), resolved against [pageUrl]. */
fun newsPreviewImage(html: String, pageUrl: String): String? {
    val metas = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).map { it.value }.toList()
    fun attr(tag: String, name: String) =
        Regex("\\b$name\\s*=\\s*([\"'])(.*?)\\1", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(2)
    for (key in listOf("og:image", "og:image:url", "twitter:image", "twitter:image:src")) {
        val tag = metas.firstOrNull { m ->
            (attr(m, "property") ?: attr(m, "name"))?.equals(key, ignoreCase = true) == true
        } ?: continue
        val raw = attr(tag, "content")?.trim()?.replace("&amp;", "&")?.takeIf { it.isNotEmpty() } ?: continue
        val abs = runCatching { java.net.URI(pageUrl).resolve(raw).toString() }.getOrNull() ?: continue
        if (abs.startsWith("https://") || abs.startsWith("http://")) return abs
    }
    return null
}

/** Fetches and remembers preview pictures for the news sheet; "" means the page has none. */
object NewsPreviews {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun cached(url: String): String? = cache[url]

    /** Reads at most the first 256 KB of the page; the meta tags are in the head. */
    fun fetch(url: String): String? {
        cache[url]?.let { return it.ifEmpty { null } }
        val found = runCatching {
            val request = okhttp3.Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
                .header("Accept", "text/html")
                .build()
            ani.dantotsu.okHttpClient.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val source = res.body?.source() ?: return@use null
                source.request(256L * 1024)
                val bytes = source.buffer.snapshot().let { s -> s.substring(0, minOf(s.size, 256 * 1024)) }
                newsPreviewImage(bytes.utf8(), url)
            }
        }.getOrNull()
        cache[url] = found.orEmpty()
        return found
    }
}
