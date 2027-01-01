package ani.dantotsu.media

import ani.dantotsu.R
import ani.dantotsu.client
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger

data class WatchOrderItem(
    val id: String,
    val anilistId: String,
    val image: String,
    val name: String,
    val relationType: String,
    val isCurrent: Boolean = false,
    val airDate: String = "",
    val mediaType: String = "",
    val episodes: String = "",
    val rating: String = "",
    /** AniList says it has not started; the start date parts are AniList's, any of them may be missing */
    val upcoming: Boolean = false,
    val startYear: Int? = null,
    val startMonth: Int? = null,
    val startDay: Int? = null,
    /** the user's AniList list status for this entry ("COMPLETED", "CURRENT", ...), when on their list */
    val listStatus: String? = null,
    /**
     * true when AniList joins this entry to the open title through prequel/sequel links only,
     * false when it doesn't; null when that couldn't be checked (the format/relation guess is used)
     */
    val mainStory: Boolean? = null,
    /** AniList id of the main entry this one replaces (a recap movie of a season); placed right after it */
    val alternativeTo: String? = null,
    /** false when the order only names it in its notes, so its place there means nothing */
    val placed: Boolean = true,
    /** AniList id of the entry it belongs with (a short or OVA that ran with a film); placed after it */
    val sideOf: String? = null,
) : java.io.Serializable

/** One named order of a franchise ("Airing Order", "Novel Release Order"); the name is empty for a single order. */
data class WatchOrder(val name: String, val items: List<WatchOrderItem>) : java.io.Serializable

/**
 * Hand-written orders first (AniList ids, optional entries marked by people),
 * the order site for anything the wiki doesn't cover. Empty: no order exists. Null: nothing could be loaded.
 */
suspend fun watchOrders(media: Media): List<WatchOrder>? {
    val wiki = try {
        WatchOrderWiki.ordersFor(media.id, ani.dantotsu.currContext()?.cacheDir ?: java.io.File(System.getProperty("java.io.tmpdir") ?: "/tmp"))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.log("watch order wiki failed: ${e.message}")
        null
    }
    if (!wiki.isNullOrEmpty()) {
        val orders = wiki.map { WatchOrder(it.name, watchOrderWikiItems(it, media.id)) }.filter { it.items.isNotEmpty() }
        if (orders.isNotEmpty()) {
            // one AniList request for every entry in every order
            val all = withAnilistState(orders.flatMap { it.items })
            var at = 0
            return orders.map { o -> o.copy(items = all.subList(at, at + o.items.size).also { at += o.items.size }) }
        }
    }
    val site = siteWatchOrder(media) ?: return null
    return if (site.isEmpty()) emptyList() else listOf(WatchOrder("", site))
}

/** The order site's order; null when it didn't answer (rate limit, network). */
private suspend fun siteWatchOrder(media: Media): List<WatchOrderItem>? {
    return tryWithSuspend(snackbar = false) {
        val headers = mapOf(
            "Referer" to "https://chiaki.site/?/tools/watch_order",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            "X-Requested-With" to "XMLHttpRequest"
        )

        val malId = media.idMAL ?: ani.dantotsu.others.IdMappers.getMalId(media.id)
        if (media.idMAL == null && malId != null) {
            media.idMAL = malId
        }
        var targetId = malId?.toString()

        if (targetId == null) {
            val searchName = media.userPreferredName.ifEmpty { media.mainName() }
            val encodedTerm = java.net.URLEncoder.encode(searchName, "UTF-8")
            val searchUrl = "https://chiaki.site/?/tools/autocomplete_series&term=$encodedTerm"
            val res = client.get(searchUrl, headers = headers).text
            val json = org.json.JSONArray(res)
            if (json.length() > 0) {
                targetId = json.getJSONObject(0).opt("id")?.toString()
            }
        }

        if (targetId == null) return@tryWithSuspend emptyList()

        val orderUrl = "https://chiaki.site/?/tools/watch_order/id/$targetId"
        val response = client.get(orderUrl, headers = headers)
        // a rate limit answers 429 with a page that has no rows: that is "couldn't load", not "no order"
        if (response.code !in 200..299) throw java.io.IOException("watch order site: HTTP ${response.code}")
        val html = response.text
        val doc = org.jsoup.Jsoup.parse(html)

        val rows = doc.select("tr[data-id]")
        val relationsMap = media.relations?.associateBy { it.id.toString() } ?: emptyMap()

        rows.mapNotNull { row ->
            val title = row.select("span.wo_title").text().trim()
                .ifEmpty { row.select(".wo_title").text().trim() }
            if (title.isEmpty() || title.equals("Unknown title", ignoreCase = true)) return@mapNotNull null

            val id = row.attr("data-id").ifEmpty { targetId }
            val anilistId = row.attr("data-anilist-id")

            // 1. Cover image from style background-image
            val style = row.select("div.wo_avatar_big").attr("style")
            val imgMatch = Regex("""url\(['"]?([^'")]+)['"]?\)""").find(style)
            var imageUrl = imgMatch?.groupValues?.get(1)?.let { path ->
                when {
                    path.startsWith("http") -> path
                    path.startsWith("/") -> "https://chiaki.site$path"
                    else -> "https://chiaki.site/$path"
                }
            } ?: ""

            if (imageUrl.isEmpty()) {
                if (anilistId == media.id.toString()) {
                    imageUrl = media.cover ?: ""
                } else if (relationsMap.containsKey(anilistId)) {
                    imageUrl = relationsMap[anilistId]?.cover ?: ""
                }
            }

            // 2. Metadata text: Air Date | Media Type | Episodes | Rating
            val metaText = row.select("span.uk-text-muted.uk-text-small").text().trim()
                .ifEmpty { row.select(".wo_meta").text().trim() }
            val parts = metaText.split('|').map { it.trim() }
            val airDate = if (parts.isNotEmpty()) parts[0] else ""
            val format = if (parts.size > 1) parts[1] else ""
            val eps = if (parts.size > 2) parts[2].substringBefore("★").substringBefore("(").trim() else ""
            val rating = ""

            // 3. Is current anime
            val cleanId = id.trim()
            val cleanAnilistId = anilistId.trim()
            val currentMalId = media.idMAL ?: malId
            val isCurrent = (cleanAnilistId.isNotEmpty() && cleanAnilistId == media.id.toString()) ||
                    (cleanId.isNotEmpty() && currentMalId != null && cleanId == currentMalId.toString()) ||
                    (cleanId.isNotEmpty() && targetId != null && cleanId == targetId.trim() && (currentMalId == null || currentMalId.toString() == targetId.trim())) ||
                    (title.isNotEmpty() && (title.equals(media.userPreferredName, ignoreCase = true) ||
                            title.equals(media.mainName(), ignoreCase = true) ||
                            title.equals(media.name, ignoreCase = true) ||
                            title.equals(media.nameRomaji, ignoreCase = true)))

            // 4. How the entry relates to the open title. Only AniList's own relation is
            // used; the order itself says what comes before and after, and a guessed word
            // ("Sequel" for any TV entry) was wrong more often than right.
            val relationType = if (isCurrent) "" else watchOrderRelation(relationsMap[anilistId]?.relation)


            WatchOrderItem(
                id = id,
                anilistId = anilistId,
                image = imageUrl,
                name = title,
                relationType = relationType,
                isCurrent = isCurrent,
                airDate = airDate,
                mediaType = format,
                episodes = eps,
                rating = rating,
            )
        }.let { withAnilistState(it) }
    }
}

/**
 * One AniList request for every row: release status, start date and the user's list entry.
 * Raw API values (the app's Media.status is a translated label). Rows stay as they are when
 * it fails.
 */
private suspend fun withAnilistState(items: List<WatchOrderItem>): List<WatchOrderItem> {
    val ids = items.mapNotNull { it.anilistId.trim().toIntOrNull()?.takeIf { id -> id > 0 } }.distinct()
    if (ids.isEmpty()) return items
    val byId = try {
        ids.chunked(50).flatMap { chunk ->
            Anilist.executeQuery<ani.dantotsu.connections.anilist.api.Query.MediaList>(
                "{Page(page:1,perPage:50){media(id_in:[${chunk.joinToString(",")}]){id format title{romaji english native userPreferred} status(version:2) startDate{year month day} mediaListEntry{status} relations{edges{relationType(version:2) node{id idMal type format title{romaji english native userPreferred} coverImage{large} seasonYear episodes status(version:2) startDate{year month day} mediaListEntry{status}}}}}}}",
                force = true,
            )?.data?.page?.media.orEmpty()
        }.associateBy { it.id }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.log("watch order state lookup failed: ${e.message}")
        return items
    }
    val links = byId.mapValues { (_, m) ->
        m.relations?.edges.orEmpty().mapNotNull { edge ->
            val type = edge.relationType?.name
            if (type == "PREQUEL" || type == "SEQUEL") edge.node?.id else null
        }
    }
    // recaps and alternate versions of an entry in the list (see watchOrderAlternatives)
    // a hand-written order's main entries stay main: AniList only labels what the order calls extra
    val mainIds = items.filter { it.mainStory == true }.mapNotNull { it.anilistId.trim().toIntOrNull() }.toSet()
    val alternatives = watchOrderAlternatives(
        order = ids,
        format = byId.mapValues { it.value.format?.name },
        edges = byId.mapValues { (_, m) ->
            m.relations?.edges.orEmpty().mapNotNull { e ->
                val to = e.node?.id ?: return@mapNotNull null
                (e.relationType?.name ?: return@mapNotNull null) to to
            }
        },
    ).filterKeys { it !in mainIds }
    // recap films AniList ties to a season that the order leaves out (Attack on Titan's S1 films)
    val nodes = byId.values.flatMap { m -> m.relations?.edges.orEmpty().mapNotNull { it.node } }
        .filter { it.type?.name == "ANIME" }.associateBy { it.id }
    val missing = watchOrderMissingAlternatives(
        order = ids,
        format = byId.mapValues { it.value.format?.name },
        edges = byId.mapValues { (_, m) ->
            m.relations?.edges.orEmpty().mapNotNull { e ->
                val node = e.node?.takeIf { it.id in nodes } ?: return@mapNotNull null
                Triple(e.relationType?.name ?: return@mapNotNull null, node.id, node.format?.name)
            }
        },
        replaced = alternatives.keys,
    )
    val extra = missing.mapNotNull { (id, of) ->
        val m = nodes[id] ?: return@mapNotNull null
        WatchOrderItem(
            id = (m.idMal ?: 0).toString(),
            anilistId = id.toString(),
            image = m.coverImage?.large ?: "",
            name = m.title?.userPreferred ?: m.title?.romaji ?: return@mapNotNull null,
            relationType = "",
            airDate = m.seasonYear?.toString() ?: m.startDate?.year?.toString() ?: "",
            mediaType = watchOrderFormat(m.format?.name),
            episodes = m.episodes?.let { "$it eps" } ?: "",
            mainStory = false,
            alternativeTo = of.toString(),
            listStatus = m.mediaListEntry?.status?.name,
        )
    }
    // extras the order only names in its notes go next to what AniList ties them to
    val sides = watchOrderSides(
        order = ids,
        unplaced = items.filter { !it.placed && it.mainStory != true }.mapNotNull { it.anilistId.trim().toIntOrNull() }.toSet() - alternatives.keys,
        format = byId.mapValues { it.value.format?.name },
        edges = byId.mapValues { (_, m) ->
            m.relations?.edges.orEmpty().mapNotNull { e ->
                val to = e.node?.id ?: return@mapNotNull null
                (e.relationType?.name ?: return@mapNotNull null) to to
            }
        },
    )
    val start = items.firstOrNull { it.isCurrent }?.anilistId?.trim()?.toIntOrNull()
    val story = if (start != null && start in byId) watchOrderStory(start, links) else null
    return items.map { item ->
        val id = item.anilistId.trim().toIntOrNull()
        val m = byId[id] ?: return@map item
        val upcoming = m.status?.name == "NOT_YET_RELEASED"
        item.copy(
            // the title in the user's AniList title language, not the order site's romaji
            name = m.title?.userPreferred?.takeIf { it.isNotBlank() } ?: item.name,
            // a hand-written order's own optional mark wins over the prequel/sequel chain
            mainStory = if (id in alternatives) false else item.mainStory ?: story?.contains(id),
            alternativeTo = alternatives[id]?.toString(),
            sideOf = sides[id]?.toString(),
            upcoming = upcoming,
            startYear = if (upcoming) m.startDate?.year else null,
            startMonth = if (upcoming) m.startDate?.month else null,
            startDay = if (upcoming) m.startDate?.day else null,
            listStatus = m.mediaListEntry?.status?.name,
        )
    }.plus(extra).let { watchOrderPlaceAlternatives(it) }
}

/** every entry reachable from [start] through prequel/sequel links: the story itself */
internal fun watchOrderStory(start: Int, links: Map<Int, List<Int>>): Set<Int> {
    val seen = mutableSetOf(start)
    val queue = ArrayDeque(listOf(start))
    while (queue.isNotEmpty()) {
        for (next in links[queue.removeFirst()].orEmpty()) {
            if (next in links && seen.add(next)) queue.addLast(next)
        }
    }
    return seen
}

/**
 * Each alternative moves to right after the entry it replaces, then each side entry after the entry it
 * belongs with, keeping their order; the rest stay put.
 */
internal fun watchOrderPlaceAlternatives(items: List<WatchOrderItem>): List<WatchOrderItem> {
    val ids = items.map { it.anilistId.trim() }.toSet()
    fun anchor(it: WatchOrderItem) = (it.alternativeTo ?: it.sideOf)
        ?.takeIf { a -> a in ids && a != it.anilistId.trim() }
    val moving = items.filter { anchor(it) != null }
    if (moving.isEmpty()) return items
    val rest = items.filter { it !in moving }
    val out = ArrayList<WatchOrderItem>(items.size)
    for (item in rest) {
        out += item
        val here = moving.filter { anchor(it) == item.anilistId.trim() }
        out += here.filter { it.alternativeTo != null } + here.filter { it.alternativeTo == null }
    }
    // an alternative of an alternative (or of a row that moved) lands at the end rather than vanishing
    out += moving.filter { it !in out }
    return out
}

/**
 * Which listed entry is a recap or alternate version of which (id -> the id it can replace).
 * AniList links them both ways, so the direction is decided here:
 *  - a season lists its recap as SUMMARY: the recap replaces the season
 *  - PARENT alone is not used: side-story films (Inuyasha, Hunter x Hunter) point at their show that way
 *  - ALTERNATIVE goes both ways: a movie/special/OVA replaces the TV series; two films, the later one
 *    replaces the earlier; two TV series are separate takes and replace nothing
 * An entry that is replaced is never itself an alternative, so there are no cycles.
 */
internal fun watchOrderAlternatives(
    order: List<Int>,
    format: Map<Int, String?>,
    edges: Map<Int, List<Pair<String, Int>>>,
): Map<Int, Int> {
    val listed = order.toSet()
    val position = order.withIndex().associate { it.value to it.index }
    fun series(id: Int) = format[id] in setOf("TV", "TV_SHORT", "ONA")
    val found = LinkedHashMap<Int, Int>()
    fun claim(alt: Int, of: Int) {
        if (alt == of || alt !in listed || of !in listed) return
        found.putIfAbsent(alt, of)
    }
    for (id in order) for ((type, to) in edges[id].orEmpty()) when (type) {
        "SUMMARY" -> claim(to, id)
        "ALTERNATIVE" -> when {
            series(id) && series(to) -> Unit // another TV take (FMA 2003, Cinderella Girls), not a recap
            series(to) && !series(id) -> claim(id, to)
            series(id) && !series(to) -> claim(to, id)
            (position[id] ?: 0) > (position[to] ?: 0) -> claim(id, to)
            else -> claim(to, id)
        }
    }
    val targets = found.values.toSet()
    return found.filterKeys { it !in targets }
}

/**
 * Recaps and retelling films AniList links to a season of the order that the order itself doesn't list:
 * new id -> the season it stands in for. Only films, specials and OVAs (a TV remake is its own show),
 * only off a series entry that isn't itself replaced, first link wins.
 */
internal fun watchOrderMissingAlternatives(
    order: List<Int>,
    format: Map<Int, String?>,
    edges: Map<Int, List<Triple<String, Int, String?>>>,
    replaced: Set<Int> = emptySet(),
): Map<Int, Int> {
    val listed = order.toSet()
    val found = LinkedHashMap<Int, Int>()
    for (id in order) {
        if (id in replaced || format[id] !in setOf("TV", "TV_SHORT", "ONA")) continue
        for ((type, to, toFormat) in edges[id].orEmpty()) {
            if (to in listed || type !in setOf("SUMMARY", "ALTERNATIVE")) continue
            // ALTERNATIVE also covers PVs, pilots and spin-off OVAs; only films are retellings there
            if (toFormat !in (if (type == "SUMMARY") setOf("MOVIE", "SPECIAL", "OVA") else setOf("MOVIE"))) continue
            found.putIfAbsent(to, id)
        }
    }
    return found
}

/**
 * Extras the order names only in its notes (Made in Abyss's Marulk shorts): id -> the listed entry they
 * belong with, from their own PARENT link or a listed entry's SIDE_STORY link to them. Whole TV/ONA
 * series stay where they are; they are shows of their own, not companions.
 */
internal fun watchOrderSides(
    order: List<Int>,
    unplaced: Set<Int>,
    format: Map<Int, String?>,
    edges: Map<Int, List<Pair<String, Int>>>,
): Map<Int, Int> {
    val listed = order.toSet()
    val out = LinkedHashMap<Int, Int>()
    for (id in order) {
        if (id !in unplaced || format[id] in setOf("TV", "ONA")) continue
        val anchor = edges[id].orEmpty().firstOrNull { (t, to) -> t == "PARENT" && to in listed && to != id }?.second
            ?: order.firstOrNull { o -> o != id && edges[o].orEmpty().any { (t, to) -> t == "SIDE_STORY" && to == id } }
        if (anchor != null && anchor !in unplaced) out[id] = anchor
    }
    return out
}

/** An entry as it is shown: optional ones have no number, a recap names the number it can replace. */
class WatchOrderRow(
    val item: WatchOrderItem,
    val optional: Boolean,
    val number: Int?,
    val alternativeOf: Int? = null,
)

fun watchOrderRows(items: List<WatchOrderItem>, hideOptional: Boolean): List<WatchOrderRow> {
    // AniList's prequel/sequel chain decides when it could be read; the format guess otherwise
    val optional = items.map {
        !it.isCurrent && (it.mainStory?.not() ?: watchOrderOptional(it.mediaType, it.relationType))
    }
    val numbers = watchOrderNumbers(optional)
    val numberById = items.indices.mapNotNull { i -> numbers[i]?.let { items[i].anilistId.trim() to it } }.toMap()
    return items.indices
        .filter { !(hideOptional && optional[it]) }
        .map { WatchOrderRow(items[it], optional[it], numbers[it], items[it].alternativeTo?.let(numberById::get)) }
}

/** What a row says besides its title: where you are, what it replaces, when it comes, or that it is done. Empty for a plain entry. */
fun watchOrderLabel(row: WatchOrderRow, words: (Int, Array<Any>) -> String): String {
    fun say(id: Int, vararg with: Any) = words(id, arrayOf(*with))
    val item = row.item
    val finished = watchOrderCompleted(item.listStatus)
    if (item.isCurrent) {
        val here = say(R.string.watch_order_here)
        // a check alone next to "You are here" doesn't say what is checked
        return if (finished) say(R.string.watch_order_here_completed, here, say(R.string.watch_order_completed)) else here
    }
    val upcoming = if (!item.upcoming || finished) null
    else watchOrderComingDate(item.startYear, item.startMonth, item.startDay)?.let { say(R.string.watch_order_coming, it) }
        ?: say(R.string.watch_order_coming_soon)
    val role = row.alternativeOf?.let { say(R.string.watch_order_alternative, it) }
        ?: if (row.optional) say(R.string.watch_order_optional) else null
    return when {
        role != null && upcoming != null -> say(R.string.watch_order_role_coming, role, upcoming.replaceFirstChar { it.lowercase() })
        role != null -> role
        upcoming != null -> upcoming
        finished -> say(R.string.watch_order_completed)
        else -> ""
    }
}

/** "12ep × 24min." -> 12; unknown or zero counts ("0ep × ? min.", "") -> null. */
fun watchOrderEpisodeCount(raw: String): Int? =
    Regex("""^\s*(\d+)\s*ep""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

/** One line: format, the year or years it aired ("Apr 12 – Jun 28, 2023" -> "2023"), episode count. */
fun watchOrderMeta(format: String, airDate: String, episodes: String?): String =
    listOf(format.trim(), watchOrderYears(airDate), episodes.orEmpty())
        .filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * AniList's start date as precise as it is known: "Jul 8, 2027", "Jul 2027", "2027";
 * null when there is no year (the row then says "Coming soon").
 */
internal fun watchOrderComingDate(
    year: Int?,
    month: Int?,
    day: Int?,
    locale: java.util.Locale = java.util.Locale.getDefault(),
): String? {
    if (year == null) return null
    if (month == null || month !in 1..12) return year.toString()
    val date = runCatching { java.time.LocalDate.of(year, month, day ?: 1) }.getOrNull()
        ?: return year.toString()
    val formatter = if (day == null) {
        java.time.format.DateTimeFormatter.ofPattern("MMM yyyy", locale)
    } else {
        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale)
    }
    return date.format(formatter)
}

/** on the user's list as seen: completed, or completed and being rewatched */
fun watchOrderCompleted(listStatus: String?): Boolean =
    listStatus == "COMPLETED" || listStatus == "REPEATING"

/** "Jul 3 – Oct 6, 2024" -> "2024", "Oct 2025 – Mar 2026" -> "2025–2026"; nothing when no year is known. */
internal fun watchOrderYears(airDate: String): String {
    val years = Regex("""\b(19|20)\d{2}\b""").findAll(airDate).map { it.value }.distinct().toList()
    return when (years.size) {
        0 -> ""
        1 -> years[0]
        else -> "${years.first()}–${years.last()}"
    }
}

/** AniList's relation as a label: "SIDE_STORY" -> "Side story"; nothing when there is none. */
internal fun watchOrderRelation(raw: String?): String =
    raw.orEmpty().replace('_', ' ').trim().lowercase().replaceFirstChar { it.uppercase() }

/** where a row sits against the open title; with no open title in the list every row is [LATER] */
enum class WatchOrderPlace { EARLIER, CURRENT, LATER }

fun watchOrderPlace(position: Int, currentIndex: Int): WatchOrderPlace = when {
    currentIndex < 0 || position > currentIndex -> WatchOrderPlace.LATER
    position == currentIndex -> WatchOrderPlace.CURRENT
    else -> WatchOrderPlace.EARLIER
}

/**
 * Entries the story doesn't need: extras by format (OVA, special, music video) or by what
 * AniList calls them (side story, spin-off, recap, alternative, other). A plain TV season or a
 * film with no such relation is part of the order.
 */
internal fun watchOrderOptional(format: String, relation: String): Boolean {
    val f = format.trim().lowercase()
    val r = relation.trim().lowercase().replace('_', ' ')
    return f in setOf("ova", "special", "tv special", "music", "pv", "cm") ||
        r in setOf("side story", "spin off", "summary", "alternative", "other", "character", "compilation")
}

/** the number on each stop: main entries count 1, 2, 3; optional ones (null) don't take a number */
internal fun watchOrderNumbers(optional: List<Boolean>): List<Int?> {
    var n = 0
    return optional.map { if (it) null else ++n }
}
