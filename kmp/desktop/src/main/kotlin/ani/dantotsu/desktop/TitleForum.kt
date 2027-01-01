package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextOverflow
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.shared.plainText
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.*
import ani.dantotsu.forum.ForumCategories
import kotlinx.coroutines.delay

internal class ForumFilter {
    var search by mutableStateOf("")
    var category by mutableIntStateOf(0)
    var selected by mutableStateOf<ForumThread?>(null)
}

@Composable
internal fun rememberForum(mediaId: Int? = null): Pair<ForumFilter, DiscussionPages<ForumThread>> {
    val filter = remember(mediaId) { ForumFilter() }
    var query by remember(mediaId) { mutableStateOf("") }
    LaunchedEffect(filter.search) {
        if (filter.search.isNotBlank()) delay(350)
        query = filter.search.trim()
    }
    val category = ForumCategories.ENTRIES.getOrNull(filter.category - 1)?.id
    val pages = discussionPages(Triple(mediaId, category, query), emptyList(), ForumThread::id) { page ->
        Anilist.query.getThreads(category, mediaId, query, page = page)?.data?.page?.let {
            Batch(it.threads, it.pageInfo?.hasNextPage == true)
        }
    }
    filter.selected?.let { thread ->
        val sheet = rememberSheet { filter.selected = null }
        Sheet(sheet, {}, widest = 680.dp) {
            val replies = discussionPages(thread.id, emptyList(), ThreadComment::id) { page ->
                Anilist.query.getThreadComments(thread.id, page)?.data?.page?.let {
                    Batch(it.threadComments, it.pageInfo?.hasNextPage == true)
                }
            }
            ThreadBody(thread, replies, sheet::leave)
        }
    }
    return filter to pages
}

@Composable
internal fun ForumPage() {
    val (filter, pages) = rememberForum()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) { forum(filter, pages) }
}

internal fun LazyListScope.forum(filter: ForumFilter, pages: DiscussionPages<ForumThread>) {
    @Composable fun margin() = Modifier.padding(start = pageStart, end = pageEnd, bottom = 10.dp)
    item("forum filters") {
        Row(margin().fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SmallField(filter.search, text(R.string.search), Modifier.weight(1f)) { filter.search = it }
            Picker(listOf(text(R.string.all)) + ForumCategories.ENTRIES.map { it.label }, filter.category,
                name = text(R.string.forum_category)) { filter.category = it }
        }
    }
    items(pages.rows, { "thread ${it.id}" }) { thread ->
        Column(margin().liftRow().card { filter.selected = thread }, Arrangement.spacedBy(6.dp)) {
            ThreadHeading(thread)
            val preview = remember(thread.body) { plainText(commentBody(thread.body.orEmpty(), false)) }
            if (preview.isNotBlank()) Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item("forum footer") { Box(margin()) { DiscussionFooter(pages) } }
}

@Composable
private fun ThreadHeading(thread: ForumThread) {
    val colors = MaterialTheme.colorScheme
    val tags = thread.categories.orEmpty().mapNotNull { it.name } + listOfNotNull(
        text(R.string.pinned).takeIf { thread.isSticky == true },
        text(R.string.thread_locked).takeIf { thread.isLocked == true })
    if (tags.isNotEmpty()) Text(tags.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = colors.primary)
    Text(thread.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        thread.user?.avatar?.medium?.let { Small(it, 22.dp, 22.dp, CircleShape) }
        Text(listOfNotNull(thread.user?.name, thread.createdAt?.let { ActivityItemBuilder.getDateTime(it) }).joinToString("  ·  "),
            Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text("${text(R.string.replies)}  ${thread.replyCount ?: 0}", style = MaterialTheme.typography.labelMedium)
        thread.viewCount?.let { CountIcon(Icons.Seen, it) }
        thread.likeCount?.let { CountIcon(Icons.HeartOutline, it) }
    }
}

@Composable
private fun CountIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, amount: Int) {
    Icon(icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(amount.toString(), style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun ThreadBody(thread: ForumThread, replies: DiscussionPages<ThreadComment>, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Top) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { ThreadHeading(thread) }
        Round(Icons.Close, text(R.string.close), press = close)
    }
    CommentText(thread.body.orEmpty())
    val comments = remember(replies.rows) { flattenThreadCommentTree(replies.rows) }
    comments.forEach { (comment, depth) ->
        key(comment.id) {
            Column(Modifier.padding(start = 16.dp * depth.coerceAtMost(4)).card(), Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    comment.user?.avatar?.medium?.let { Small(it, 22.dp, 22.dp, CircleShape) }
                    Text(comment.user?.name.orEmpty(), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    comment.createdAt?.let { Text(ActivityItemBuilder.getDateTime(it), style = MaterialTheme.typography.labelSmall) }
                    comment.likeCount?.let { CountIcon(Icons.HeartOutline, it) }
                }
                CommentText(comment.comment.orEmpty())
            }
        }
    }
    DiscussionFooter(replies)
}
