package ani.dantotsu.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.*
import ani.dantotsu.forum.ForumCategories
import ani.dantotsu.forum.threadSubtreeEnd
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.shared.plainText
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ForumFilter {
    var search by mutableStateOf("")
    var category by mutableIntStateOf(0)
    var selected by mutableStateOf<ForumThread?>(null)
    var creating by mutableStateOf(false)
}

@Composable
internal fun rememberForum(mediaId: Int? = null): Pair<ForumFilter, DiscussionPages<ForumThread>> {
    val filter = remember(mediaId) { ForumFilter() }
    val writer = socialWriter()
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
            ThreadBody(
                thread = thread,
                replies = replies,
                close = sheet::leave,
                writer = writer,
                onDeleted = {
                    pages.remove { it.id == thread.id }
                    sheet.leave()
                },
                onChanged = { updated ->
                    filter.selected = updated
                    pages.replace(updated)
                },
            )
        }
    }
    if (filter.creating && writer.canWrite) {
        val defaultCategoryId = category ?: ForumCategories.DEFAULT_CREATE_ID
        val draft = remember { PostDraft() }
        val sheet = rememberSheet { filter.creating = false }
        Sheet(sheet, {}, widest = 680.dp, back = { if (!draft.sending) sheet.leave() }) {
            ThreadComposer(
                draft = draft,
                initialTitle = "",
                initialCategoryId = defaultCategoryId,
                mediaId = mediaId,
                editingId = null,
                writer = writer,
                cancel = { if (!draft.sending) sheet.leave() },
            ) { _, _, _ ->
                sheet.leave()
                pages.ask(refresh = true)
            }
        }
    }
    return filter to pages
}

@Composable
internal fun ForumPage() {
    val (filter, pages) = rememberForum()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 12.dp)) { forum(filter, pages) }
}

internal fun LazyListScope.forum(
    filter: ForumFilter,
    pages: DiscussionPages<ForumThread>,
    writer: SocialWriter? = null,
) {
    @Composable fun margin() = Modifier.padding(start = pageStart, end = pageEnd, bottom = 10.dp)
    item("forum filters") {
        val activeWriter = writer ?: socialWriter()
        Row(margin().fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            SmallField(filter.search, text(R.string.search), Modifier.weight(1f)) { filter.search = it }
            Picker(
                listOf(text(R.string.all)) + ForumCategories.ENTRIES.map { it.label },
                filter.category,
                name = text(R.string.forum_category),
            ) { filter.category = it }
            if (activeWriter.canWrite) {
                Round(Icons.Add, text(R.string.composer_title_new_thread)) { filter.creating = true }
            }
        }
    }
    items(pages.rows, { "thread ${it.id}" }) { thread ->
        Column(margin().liftRow().card { filter.selected = thread }, Arrangement.spacedBy(6.dp)) {
            ThreadHeading(thread)
            val preview = remember(thread.body) { plainText(commentBody(thread.body.orEmpty(), false)) }
            if (preview.isNotBlank()) Text(
                preview,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    item("forum footer") { Box(margin()) { DiscussionFooter(pages) } }
}

@Composable
internal fun ThreadComposer(
    draft: PostDraft,
    initialTitle: String,
    initialCategoryId: Int,
    mediaId: Int?,
    editingId: Int?,
    writer: SocialWriter,
    cancel: () -> Unit,
    onSaved: (title: String, body: String, categoryId: Int) -> Unit,
) {
    var title by remember(editingId, initialTitle) { mutableStateOf(initialTitle) }
    val defaultIndex = ForumCategories.ENTRIES.indexOfFirst { it.id == initialCategoryId }.coerceAtLeast(0)
    var categoryIndex by remember(editingId, initialCategoryId) { mutableIntStateOf(defaultIndex) }
    val categoryEntry = ForumCategories.ENTRIES.getOrElse(categoryIndex) { ForumCategories.ENTRIES.first() }
    var sentBody by remember { mutableStateOf("") }

    SheetTitle(text(if (editingId != null) R.string.edit else R.string.composer_title_new_thread))
    PostEditor(
        draft = draft,
        hint = R.string.composer_hint_reply,
        write = { body ->
            sentBody = body
            writer.saveThread(
                title = title.trim(),
                body = body,
                categories = listOf(categoryEntry.id),
                mediaCategories = mediaId?.let(::listOf),
                edit = editingId,
            )
        },
        cancel = cancel,
        validate = { body -> validateThread(title, body) },
        top = {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                SmallField(title, text(R.string.thread_title), Modifier.weight(1f), Icons.Edit) {
                    if (!draft.sending) title = it
                }
                Picker(
                    ForumCategories.ENTRIES.map { it.label },
                    categoryIndex,
                    name = text(R.string.forum_category),
                ) { if (!draft.sending) categoryIndex = it }
            }
        },
    ) {
        onSaved(title.trim(), sentBody, categoryEntry.id)
    }
}

@Composable
private fun ThreadHeading(thread: ForumThread, openProfile: ((Int, String) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val tags = thread.categories.orEmpty().mapNotNull { it.name } + listOfNotNull(
        text(R.string.pinned).takeIf { thread.isSticky == true },
        text(R.string.thread_locked).takeIf { thread.isLocked == true },
    )
    if (tags.isNotEmpty()) Text(tags.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = colors.primary)
    Text(thread.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        val author = thread.user
        val clickAuthor = if (openProfile != null && author != null && author.id > 0) {
            Modifier.clip(CAPSULE).clickable(role = Role.Button) { openProfile(author.id, author.name.orEmpty()) }
        } else Modifier
        Row(
            Modifier.weight(1f).then(clickAuthor),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            author?.avatar?.medium?.let { Small(it, 22.dp, 22.dp, CircleShape) }
            Text(
                listOfNotNull(author?.name, thread.createdAt?.let { ActivityItemBuilder.getDateTime(it) }).joinToString("  ·  "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThreadBody(
    thread: ForumThread,
    replies: DiscussionPages<ThreadComment>,
    close: () -> Unit,
    writer: SocialWriter? = null,
    onDeleted: (() -> Unit)? = null,
    onChanged: ((ForumThread) -> Unit)? = null,
) {
    val activeWriter = writer ?: socialWriter()
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    var current by remember(thread.id) { mutableStateOf(thread) }
    var liked by remember(thread.id) { mutableStateOf(thread.isLiked == true) }
    var likeCount by remember(thread.id) { mutableIntStateOf(thread.likeCount ?: 0) }
    var subscribed by remember(thread.id) { mutableStateOf(thread.isSubscribed == true) }
    var subscribing by remember(thread.id) { mutableStateOf(false) }
    var editingThread by remember(thread.id) { mutableStateOf(false) }
    var confirmDeleteThread by remember(thread.id) { mutableStateOf(false) }
    var deletingThread by remember(thread.id) { mutableStateOf(false) }

    val replyDraft = remember(thread.id) { PostDraft() }
    var replyingTo by remember(thread.id) { mutableStateOf<ThreadComment?>(null) }
    var editingComment by remember(thread.id) { mutableStateOf<ThreadComment?>(null) }
    var deletingCommentId by remember(thread.id) { mutableStateOf<Int?>(null) }
    var deletingCommentBusy by remember(thread.id) { mutableStateOf(false) }
    var hiddenCommentIds by remember(thread.id) { mutableStateOf(emptySet<Int>()) }
    var editedComments by remember(thread.id) { mutableStateOf(emptyMap<Int, String>()) }

    val openAuthor: ((Int, String) -> Unit)? = app?.let { state ->
        { id, name ->
            close()
            state.openProfile(id, name)
        }
    }

    if (editingThread) {
        val editDraft = remember(current.id) { PostDraft(editableMarkdown(current.body.orEmpty())) }
        ThreadComposer(
            draft = editDraft,
            initialTitle = current.title.orEmpty(),
            initialCategoryId = current.categories?.firstOrNull()?.id ?: ForumCategories.DEFAULT_CREATE_ID,
            mediaId = current.mediaCategories?.firstOrNull()?.id,
            editingId = current.id,
            writer = activeWriter,
            cancel = { if (!editDraft.sending) editingThread = false },
        ) { newTitle, newBody, newCategoryId ->
            val categoryLabel = ForumCategories.labelForId(newCategoryId)
            val updated = current.copy(
                title = newTitle,
                body = newBody,
                categories = categoryLabel?.let { listOf(ThreadCategory(newCategoryId, it)) } ?: current.categories,
            )
            current = updated
            editingThread = false
            onChanged?.invoke(updated)
        }
        return
    }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Top) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { ThreadHeading(current, openAuthor) }
        Round(Icons.Close, text(R.string.close), press = close)
    }
    CommentText(current.body.orEmpty())

    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (activeWriter.canWrite) {
            Like(liked, likeCount) { working ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { activeWriter.toggleLike(current.id, "THREAD") }.getOrDefault(false) }
                    if (ok) {
                        val nextLiked = !liked
                        val nextCount = (likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                        liked = nextLiked
                        likeCount = nextCount
                        current.isLiked = nextLiked
                        current.likeCount = nextCount
                        onChanged?.invoke(current)
                    } else {
                        snackString(R.string.activity_like_failed)
                    }
                    working(false)
                }
            }
            Round(
                icon = if (subscribed) Icons.BellOn else Icons.BellOff,
                name = text(if (subscribed) R.string.desktop_thread_unsubscribe else R.string.desktop_thread_subscribe),
                on = subscribed,
            ) {
                if (subscribing) return@Round
                subscribing = true
                val nextSub = !subscribed
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { activeWriter.toggleThreadSubscription(current.id, nextSub) }.getOrDefault(false)
                    }
                    subscribing = false
                    if (ok) {
                        subscribed = nextSub
                        current.isSubscribed = nextSub
                        onChanged?.invoke(current)
                        snackString(text(if (nextSub) R.string.desktop_thread_subscribed else R.string.desktop_thread_unsubscribed))
                    } else {
                        snackString(R.string.activity_subscription_failed)
                    }
                }
            }
        }
        if (activeWriter.canOwn(current.userId)) {
            if (current.isLocked != true) {
                Round(Icons.Edit, text(R.string.edit)) { editingThread = true }
            }
            Round(Icons.Delete, text(R.string.delete), confirmDeleteThread) {
                confirmDeleteThread = !confirmDeleteThread
            }
        }
    }

    if (confirmDeleteThread) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(text(R.string.delete_thread_confirm), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            SheetButtons(R.string.delete, !deletingThread, { confirmDeleteThread = false }) {
                deletingThread = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { activeWriter.deleteThread(current.id) }.getOrDefault(false)
                    }
                    deletingThread = false
                    if (ok) {
                        confirmDeleteThread = false
                        snackString(text(R.string.desktop_thread_deleted))
                        if (onDeleted != null) onDeleted() else close()
                    } else {
                        snackString(text(R.string.desktop_thread_delete_failed))
                    }
                }
            }
        }
    }

    if (activeWriter.canWrite && current.isLocked != true) {
        PostEditor(
            draft = replyDraft,
            hint = R.string.composer_hint_reply,
            write = { body -> activeWriter.saveThreadComment(current.id, body) },
        ) {
            current.replyCount = (current.replyCount ?: 0) + 1
            onChanged?.invoke(current)
            replies.ask(refresh = true)
        }
    }

    val allComments = remember(replies.rows) { flattenThreadCommentTree(replies.rows) }
    val visibleComments = remember(allComments, hiddenCommentIds) {
        allComments.filterNot { it.comment.id in hiddenCommentIds }
    }

    visibleComments.forEachIndexed { pos, (comment, depth) ->
        key(comment.id) {
            var commentLiked by remember(comment.id) { mutableStateOf(comment.isLiked == true) }
            var commentLikes by remember(comment.id) { mutableIntStateOf(comment.likeCount ?: 0) }
            val shownBody = editedComments[comment.id] ?: comment.comment.orEmpty()
            val isOwnComment = activeWriter.canOwn(comment.userId)
            val isDeletingThis = deletingCommentId == comment.id

            Column(Modifier.padding(start = 16.dp * depth.coerceAtMost(4)).card(), Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    val author = comment.user
                    val clickAuthor = if (openAuthor != null && author != null && author.id > 0) {
                        Modifier.clip(CAPSULE).clickable(role = Role.Button) { openAuthor(author.id, author.name.orEmpty()) }
                    } else Modifier
                    Row(
                        Modifier.weight(1f).then(clickAuthor),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        author?.avatar?.medium?.let { Small(it, 22.dp, 22.dp, CircleShape) }
                        Text(author?.name.orEmpty(), color = colors.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    comment.createdAt?.let { Text(ActivityItemBuilder.getDateTime(it), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant) }
                    if (!activeWriter.canWrite) {
                        CountIcon(Icons.HeartOutline, commentLikes)
                    }
                }
                if (editingComment?.id == comment.id) {
                    val editDraft = remember(comment.id) { PostDraft(editableMarkdown(shownBody)) }
                    var editedBody by remember { mutableStateOf("") }
                    PostEditor(
                        draft = editDraft,
                        hint = R.string.composer_hint_reply,
                        write = { body ->
                            editedBody = body
                            activeWriter.saveThreadComment(current.id, body, edit = comment.id)
                        },
                        cancel = { if (!editDraft.sending) editingComment = null },
                    ) {
                        editedComments = editedComments + (comment.id to editedBody)
                        editingComment = null
                    }
                } else {
                    CommentText(shownBody)
                }

                if (activeWriter.canWrite) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Like(commentLiked, commentLikes) { working ->
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    runCatching { activeWriter.toggleLike(comment.id, "THREAD_COMMENT") }.getOrDefault(false)
                                }
                                if (ok) {
                                    val nextLiked = !commentLiked
                                    val nextCount = (commentLikes + if (nextLiked) 1 else -1).coerceAtLeast(0)
                                    commentLiked = nextLiked
                                    commentLikes = nextCount
                                    comment.isLiked = nextLiked
                                    comment.likeCount = nextCount
                                } else {
                                    snackString(R.string.activity_like_failed)
                                }
                                working(false)
                            }
                        }
                        if (current.isLocked != true) {
                            Round(Icons.Reply, text(R.string.reply), replyingTo?.id == comment.id) {
                                editingComment = null
                                replyingTo = if (replyingTo?.id == comment.id) null else comment
                            }
                        }
                        if (isOwnComment && current.isLocked != true) {
                            Round(Icons.Edit, text(R.string.edit), editingComment?.id == comment.id) {
                                replyingTo = null
                                editingComment = if (editingComment?.id == comment.id) null else comment
                            }
                        }
                        if (isOwnComment) {
                            Round(Icons.Delete, text(R.string.delete_comment), isDeletingThis) {
                                deletingCommentId = if (isDeletingThis) null else comment.id
                            }
                        }
                    }
                }

                if (isDeletingThis) {
                    Text(text(R.string.delete_comment_confirm), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    SheetButtons(R.string.delete, !deletingCommentBusy, { deletingCommentId = null }) {
                        deletingCommentBusy = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching { activeWriter.deleteThreadComment(comment.id) }.getOrDefault(false)
                            }
                            deletingCommentBusy = false
                            if (ok) {
                                val end = threadSubtreeEnd(visibleComments.map { it.depth }, pos)
                                val removedIds = (pos until end).map { visibleComments[it].comment.id }.toSet()
                                hiddenCommentIds = hiddenCommentIds + removedIds
                                replies.remove { it.id in removedIds }
                                deletingCommentId = null
                                snackString(R.string.comment_deleted)
                            } else {
                                snackString(R.string.reply_delete_failed)
                            }
                        }
                    }
                }

                if (replyingTo?.id == comment.id) {
                    val mention = comment.user?.name?.takeIf { it.isNotBlank() }?.let { "@$it " }.orEmpty()
                    val nestedDraft = remember(comment.id) { PostDraft(mention) }
                    PostEditor(
                        draft = nestedDraft,
                        hint = R.string.composer_hint_reply,
                        write = { body -> activeWriter.saveThreadComment(current.id, body, parentCommentId = comment.id) },
                        cancel = { if (!nestedDraft.sending) replyingTo = null },
                    ) {
                        replyingTo = null
                        current.replyCount = (current.replyCount ?: 0) + 1
                        onChanged?.invoke(current)
                        replies.ask(refresh = true)
                    }
                }
            }
        }
    }
    DiscussionFooter(replies)
}
