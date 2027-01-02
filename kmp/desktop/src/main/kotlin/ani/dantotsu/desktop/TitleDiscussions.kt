package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Media
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.shared.plainText
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

    fun remove(predicate: (T) -> Boolean) {
        rows = rows.filterNot(predicate)
    }

    fun replace(item: T) {
        val target = id(item)
        rows = rows.map { if (id(it) == target) item else it }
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

internal class ReviewBoard(val mediaId: Int, val pages: DiscussionPages<Query.Review>) {
    var creating by mutableStateOf(false)
    var editing by mutableStateOf<Query.Review?>(null)
}

@Composable
internal fun rememberReviews(media: Media): ReviewBoard {
    val writer = socialWriter()
    val pages = discussionPages(media.id, media.review.orEmpty(), Query.Review::id) { page ->
        Anilist.query.getReviews(media.id, page)?.data?.page?.let { result ->
            result.reviews?.let { Batch(it, result.pageInfo.hasNextPage == true) }
        }
    }
    val board = remember(media.id, pages) { ReviewBoard(media.id, pages) }
    val editing = board.editing
    if ((board.creating || editing != null) && writer.canWrite) {
        val draft = remember(editing?.id) { PostDraft(editing?.body?.let(::editableMarkdown).orEmpty()) }
        val sheet = rememberSheet {
            board.creating = false
            board.editing = null
        }
        Sheet(sheet, {}, widest = 680.dp, back = { if (!draft.sending) sheet.leave() }) {
            ReviewComposer(
                mediaId = media.id,
                draft = draft,
                editing = editing,
                writer = writer,
                cancel = { if (!draft.sending) sheet.leave() },
            ) { updated ->
                if (updated != null) pages.replace(updated)
                sheet.leave()
                pages.ask(refresh = true)
            }
        }
    }
    return board
}

internal fun LazyListScope.reviews(
    board: ReviewBoard,
    state: AppState,
    writer: SocialWriter? = null,
) {
    item("reviews actions") {
        val activeWriter = writer ?: socialWriter(state)
        if (activeWriter.canWrite) {
            Row(
                Modifier.padding(start = pageStart, end = pageEnd, bottom = 10.dp).fillMaxWidth(),
                Arrangement.End,
                Alignment.CenterVertically,
            ) {
                Capsule(text(R.string.create_new_review), true, icon = Icons.Add) { board.creating = true }
            }
        }
    }
    items(board.pages.rows, { "review ${it.id}" }) { review ->
        val activeWriter = writer ?: socialWriter(state)
        ReviewItemCard(
            review = review,
            state = state,
            writer = activeWriter,
            onEdit = { board.editing = it },
            onDeleted = { board.pages.remove { it.id == review.id } },
        )
    }
    item("reviews footer") { Box(Modifier.padding(start = pageStart, end = pageEnd)) { DiscussionFooter(board.pages) } }
}

internal fun LazyListScope.reviews(
    pages: DiscussionPages<Query.Review>,
    state: AppState,
    writer: SocialWriter? = null,
) {
    items(pages.rows, { "review ${it.id}" }) { review ->
        val activeWriter = writer ?: socialWriter(state)
        ReviewItemCard(
            review = review,
            state = state,
            writer = activeWriter,
            onEdit = null,
            onDeleted = { pages.remove { it.id == review.id } },
        )
    }
    item("reviews footer") { Box(Modifier.padding(start = pageStart, end = pageEnd)) { DiscussionFooter(pages) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewComposer(
    mediaId: Int,
    draft: PostDraft,
    editing: Query.Review?,
    writer: SocialWriter,
    cancel: () -> Unit,
    onSaved: (Query.Review?) -> Unit,
) {
    var summary by remember(editing?.id) { mutableStateOf(editing?.summary.orEmpty()) }
    var scoreText by remember(editing?.id) { mutableStateOf(editing?.score?.takeIf { it > 0 }?.toString().orEmpty()) }
    var isPrivate by remember(editing?.id) { mutableStateOf(editing?.private == true) }
    var sentBody by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    SheetTitle(text(if (editing != null) R.string.edit else R.string.composer_title_new_review))
    PostEditor(
        draft = draft,
        hint = R.string.composer_hint_reply,
        write = { body ->
            sentBody = body
            writer.saveReview(
                mediaId = mediaId,
                summary = summary.trim(),
                body = body,
                score = scoreText.trim().toIntOrNull() ?: 0,
                isPrivate = isPrivate,
                edit = editing?.id,
            )
        },
        cancel = cancel,
        validate = { body -> validateReview(summary, scoreText, body) },
        tall = true,
        top = {
            SmallField(summary, text(R.string.review_summary), Modifier.fillMaxWidth(), Icons.Edit) {
                if (!draft.sending) summary = it
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                SmallField(scoreText, "${text(R.string.score)} (0–100)", Modifier.width(170.dp), Icons.Star) {
                    if (!draft.sending && it.length <= 3 && it.all(Char::isDigit)) scoreText = it
                }
                val count = draft.value.text.trim().length
                Text(
                    text(R.string.desktop_review_body_count, count),
                    color = if (count >= 2200) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
        extra = {
            if (!draft.sending) {
                Round(
                    icon = if (isPrivate) Icons.Lock else Icons.Unlock,
                    name = text(R.string.list_private),
                    on = isPrivate,
                ) { isPrivate = !isPrivate }
            }
        },
    ) {
        val updated = editing?.copy(
            summary = summary.trim(),
            body = sentBody,
            score = scoreText.trim().toIntOrNull() ?: editing.score,
            private = isPrivate,
        )
        onSaved(updated)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewItemCard(
    review: Query.Review,
    state: AppState,
    writer: SocialWriter = socialWriter(state),
    onEdit: ((Query.Review) -> Unit)? = null,
    onDeleted: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(review.id) { mutableStateOf(false) }
    val content = remember(review.body) { reviewText(review.body) }
    val body = remember(content) { plainText(commentBody(content, false)) }
    var clipped by remember(review.body) { mutableStateOf(false) }

    var rating by remember(review.id, review.rating) { mutableIntStateOf(review.rating) }
    var ratingAmount by remember(review.id, review.ratingAmount) { mutableIntStateOf(review.ratingAmount) }
    var userRating by remember(review.id, review.userRating) { mutableStateOf(review.userRating) }
    var voting by remember(review.id) { mutableStateOf(false) }
    var confirmDelete by remember(review.id) { mutableStateOf(false) }
    var deleting by remember(review.id) { mutableStateOf(false) }

    fun vote(target: String) {
        if (voting || !writer.canWrite) return
        val next = if (userRating == target) "NO_VOTE" else target
        voting = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { writer.rateReview(review.id, next) }.getOrNull()
            }
            voting = false
            if (res != null) {
                rating = res.rating
                ratingAmount = res.ratingAmount
                userRating = res.userRating
                review.rating = res.rating
                review.ratingAmount = res.ratingAmount
                review.userRating = res.userRating
            } else {
                snackString(R.string.vote_not_sent)
            }
        }
    }

    Column(
        Modifier.padding(start = pageStart, end = pageEnd, bottom = 10.dp).fillMaxWidth().card(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            review.user?.let { Small(it.avatar?.medium, 30.dp, 30.dp, CircleShape) }
            Column(Modifier.weight(1f)) {
                review.user?.let { user ->
                    Text(
                        user.name.orEmpty(),
                        Modifier.clip(controlShape).clickable(role = Role.Button) { state.openProfile(user.id, user.name.orEmpty()) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    ActivityItemBuilder.getDateTime(review.createdAt),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (review.private) {
                Icon(Icons.Lock, text(R.string.list_private), Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            }
            Box(Modifier.clip(controlShape).background(colors.primaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                Text("${review.score} / 100", color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        Text(review.summary, style = MaterialTheme.typography.titleSmall)
        if (body.isNotBlank()) {
            if (expanded) CommentText(content)
            else Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { clipped = it.hasVisualOverflow },
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (expanded || clipped || "••••" in body) {
                Text(
                    text(if (expanded) R.string.theme_show_less else R.string.show_more),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { expanded = !expanded }.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (writer.canWrite) {
                Round(Icons.Upvote, text(R.string.comment_upvote), userRating == "UP_VOTE") { vote("UP_VOTE") }
                Round(Icons.Downvote, text(R.string.comment_downvote), userRating == "DOWN_VOTE") { vote("DOWN_VOTE") }
            }
            Text(text(R.string.review_helpful_count, rating, ratingAmount), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            if (writer.canOwn(review.user?.id)) {
                if (onEdit != null) {
                    Round(Icons.Edit, text(R.string.edit)) { onEdit(review) }
                }
                Round(Icons.Delete, text(R.string.delete), confirmDelete) { confirmDelete = !confirmDelete }
            }
            if (review.siteUrl.isNotBlank()) {
                Text(
                    text(R.string.view_on_anilist),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { openLinkInBrowser(review.siteUrl) }.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (confirmDelete) {
            Text(text(R.string.delete_review_confirm), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            SheetButtons(R.string.delete, !deleting, { confirmDelete = false }) {
                deleting = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { writer.deleteReview(review.id) }.getOrDefault(false)
                    }
                    deleting = false
                    if (ok) {
                        confirmDelete = false
                        snackString(text(R.string.desktop_review_deleted))
                        onDeleted?.invoke()
                    } else {
                        snackString(R.string.delete_fail)
                    }
                }
            }
        }
    }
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
