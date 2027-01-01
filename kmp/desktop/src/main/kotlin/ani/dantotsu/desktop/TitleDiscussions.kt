package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Media
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Refresh replaces the old page only after success. A failed next page can be retried in place. */
internal class DiscussionPages<T>(initial: List<T>, private val id: (T) -> Int) {
    var rows by mutableStateOf(initial.distinctBy(id))
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    var more by mutableStateOf(true)
        private set
    var request by mutableIntStateOf(1)
        private set
    private var page = 1

    fun ask(refresh: Boolean = false) {
        if (loading || !refresh && !more && !failed) return
        if (refresh) page = 1
        failed = false
        loading = true
        request++
    }

    suspend fun load(fetch: suspend (Int) -> Batch<T>?) {
        val result = try {
            withContext(Dispatchers.IO) { fetch(page) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) { null }
        if (result != null) {
            rows = (if (page == 1) result.items else rows + result.items).distinctBy(id)
            more = result.more
            page++
        }
        failed = result == null
        loading = false
    }
}

@Composable
internal fun <T> discussionPages(key: Any, initial: List<T>, id: (T) -> Int, fetch: suspend (Int) -> Batch<T>?): DiscussionPages<T> {
    val pages = remember(key) { DiscussionPages(initial, id) }
    LaunchedEffect(pages, pages.request) { pages.load(fetch) }
    return pages
}

@Composable
internal fun DiscussionFooter(pages: DiscussionPages<*>) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    when {
        pages.loading -> CircularProgressIndicator(Modifier.size(24.dp))
        pages.failed -> Capsule(text(R.string.retry), true) { pages.ask() }
        pages.more -> Capsule(text(R.string.show_more), true) { pages.ask() }
        pages.rows.isEmpty() -> Text(text(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.weight(1f))
    if (!pages.loading) Round(Icons.Refresh, text(R.string.refresh)) { pages.ask(refresh = true) }
}

@Composable
internal fun rememberReviews(media: Media) = discussionPages(media.id, media.review.orEmpty(), Query.Review::id) { page ->
    Anilist.query.getReviews(media.id, page)?.data?.page?.let { result ->
        result.reviews?.let { Batch(it, result.pageInfo.hasNextPage == true) }
    }
}

internal fun LazyListScope.reviews(pages: DiscussionPages<Query.Review>, state: AppState) {
    items(pages.rows, { "review ${it.id}" }) { review -> ReviewCard(review, state) }
    item("reviews footer") { Box(Modifier.padding(start = pageStart, end = pageEnd)) { DiscussionFooter(pages) } }
}

/** The review endpoint sends HTML, while thread bodies and replies use markdown. */
internal fun reviewText(html: String): String {
    if ('<' !in html) return html
    val body = org.jsoup.Jsoup.parseBodyFragment(html).body()
    body.ownerDocument()?.outputSettings()?.prettyPrint(false)
    body.select("[class*=spoiler]").forEach { node ->
        if (node.parents().none { "spoiler" in it.className() }) node.prependText("~!").appendText("!~")
    }
    body.select("p, blockquote, li, h1, h2, h3").forEach { it.after("<br><br>") }
    return body.html()
}
