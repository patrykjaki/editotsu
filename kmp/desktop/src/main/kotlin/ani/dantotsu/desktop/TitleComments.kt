package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.Job
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.comments.Comment
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val sorts = listOf("newest" to R.string.newest, "oldest" to R.string.oldest,
    "highest_rated" to R.string.highest_rated, "lowest_rated" to R.string.lowest_rated)

internal class CommentsState(val media: Media, private val scope: CoroutineScope) {
    var enabled by mutableStateOf(CommentsOptIn.isEnabled())
    var sortIndex by mutableIntStateOf(sorts.indexOfFirst { it.first == PrefManager.getVal<String>(PrefName.CommentSortOrder) }.coerceAtLeast(0))
    var filter by mutableStateOf<Int?>(null)
    var load by mutableStateOf<Load<Unit>>(Load.Loading)
    val comments = mutableStateListOf<Comment>()
    val replies = mutableStateMapOf<Int, List<Comment>>()
    val nextReply = mutableStateMapOf<Int, Int>()
    private val threads = mutableMapOf<Int, Job>()
    private var request: Job? = null
    var next by mutableIntStateOf(0)
    var loadingMore by mutableStateOf(false)
    var sending by mutableStateOf(false)
    var draft by mutableStateOf("")
    var spoiler by mutableStateOf(false)
    var tag by mutableStateOf("")
    var responding by mutableStateOf<Comment?>(null)
    var editing by mutableStateOf(false)
    var response by mutableStateOf("")
    val anime get() = media.anime != null
    private val allowed get() = enabled && CommentsOptIn.isEnabled() && !PrefManager.getVal<Boolean>(PrefName.OfflineMode)

    fun enable() {
        CommentsOptIn.setEnabled(true)
        enabled = CommentsOptIn.isEnabled()
    }

    fun refresh(page: Int = 1) {
        if (!allowed) return
        if (page == 1) {
            request?.cancel()
            threads.values.forEach { it.cancel() }
            threads.clear()
            replies.clear()
            nextReply.clear()
            load = Load.Loading
        } else if (loadingMore || page != next) return
        loadingMore = page > 1
        val order = sorts[sortIndex].first
        val number = filter
        request = scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    if (CommentsAPI.authToken == null) CommentsAPI.fetchAuthToken(checkNotNull(currContext()))
                    check(allowed)
                    checkNotNull(CommentsAPI.getCommentsForId(media.id, page, number, order))
                }
                if (page == 1) comments.clear()
                val seen = comments.mapTo(hashSetOf()) { it.commentId }
                comments.addAll(res.comments.filter { it.deleted != true && seen.add(it.commentId) })
                next = if (page < res.totalPages) page + 1 else 0
                load = Load.Done(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (page == 1) load = Load.Failed(text(R.string.failed_to_load)) else snackString(R.string.failed_to_load)
            }
            loadingMore = false
        }
    }

    fun loadReplies(id: Int, page: Int = 1) {
        if (!allowed) return
        if (page == 1 && id in replies) {
            threads.remove(id)?.cancel()
            replies.remove(id)
            nextReply.remove(id)
            return
        }
        if (threads[id]?.isActive == true) return
        threads[id] = scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { CommentsAPI.getRepliesFromId(id, page) }.getOrNull() }
            if (result == null) return@launch snackString(R.string.replies_load_failed)
            replies[id] = (replies[id].orEmpty() + result.comments).filterNot { it.deleted == true }.distinctBy { it.commentId }
            if (page < result.totalPages) nextReply[id] = page + 1 else nextReply.remove(id)
        }
    }

    fun respond(to: Comment, edit: Boolean) {
        responding = to
        editing = edit
        response = if (edit) to.content else ""
    }

    private fun change(action: suspend () -> Boolean, done: () -> Unit) {
        if (!allowed || sending) return
        sending = true
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { allowed && action() }
                if (ok) done() else snackString(R.string.failed_to_load)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snackString(R.string.failed_to_load)
            } finally { sending = false }
        }
    }

    private fun replace(old: Comment, new: Comment?) {
        fun updated(list: List<Comment>) = list.mapNotNull { if (it.commentId == old.commentId) new else it }
        val index = comments.indexOfFirst { it.commentId == old.commentId }
        if (index >= 0) {
            if (new == null) comments.removeAt(index) else comments[index] = new
        }
        replies.keys.toList().forEach { id -> replies[id] = updated(replies[id].orEmpty()) }
    }

    fun submit(parent: Comment? = null) {
        val raw = (if (parent == null) draft else response).trim()
        if (raw.isEmpty()) return
        val body = if (parent == null && spoiler) "||$raw||" else raw
        val number = if (parent == null) tag.toIntOrNull()?.takeIf { it > 0 } else null
        val edit = parent != null && editing
        var created: Comment? = null
        change({
            if (edit) CommentsAPI.editComment(checkNotNull(parent).commentId, body)
            else {
                created = CommentsAPI.comment(media.id, parent?.commentId, body, number)
                created != null
            }
        }) {
            if (parent == null) {
                draft = ""
                spoiler = false
                tag = ""
                refresh()
            } else {
                responding = null
                response = ""
                if (edit) replace(parent, parent.copy(content = body))
                else {
                    val id = parent.commentId
                    replace(parent, parent.copy(replyCount = (parent.replyCount ?: 0) + 1))
                    if (id in replies) replies[id] = replies[id].orEmpty() + checkNotNull(created) else loadReplies(id)
                }
            }
        }
    }

    fun vote(comment: Comment, type: Int) {
        val old = comment.userVoteType ?: 0
        val next = if (old == type) 0 else type
        change({ CommentsAPI.vote(comment.commentId, next) }) {
            replace(comment, comment.copy(userVoteType = next,
                upvotes = comment.upvotes + maxOf(next, 0) - maxOf(old, 0),
                downvotes = comment.downvotes + maxOf(-next, 0) - maxOf(-old, 0)))
        }
    }

    fun delete(comment: Comment) = change({ CommentsAPI.deleteComment(comment.commentId) }) {
        replace(comment, null)
        snackString(R.string.comment_deleted)
    }

    fun report(comment: Comment) = change({
        CommentsAPI.reportComment(comment.commentId, comment.username, media.userPreferredName, comment.userId)
    }) { snackString(R.string.comment_reported) }
}

@Composable
internal fun rememberComments(media: Media): CommentsState {
    val scope = androidx.compose.runtime.key(media.id) { rememberCoroutineScope() }
    val state = remember(media.id) { CommentsState(media, scope) }
    LaunchedEffect(media.id, state.enabled, state.sortIndex, state.filter) {
        if (state.enabled && ani.dantotsu.connections.anilist.Anilist.token != null) state.refresh()
    }
    return state
}

@Composable
internal fun CommentsConsent(enable: () -> Unit) {
    Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text(R.string.comments_off_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(text(R.string.comments_off_info), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Capsule(text(R.string.comments_enable), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, onClick = enable)
    }
}

internal fun LazyListScope.comments(comments: CommentsState, app: AppState) {
    if (!comments.enabled) {
        item("comments-optin") {
            Box(Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp)) { CommentsConsent(comments::enable) }
        }
        return
    }

    val unavailable = when {
        PrefManager.getVal<Boolean>(PrefName.OfflineMode) -> R.string.comments_offline
        app.account == null -> R.string.comments_need_sign_in
        else -> null
    }
    if (unavailable != null) {
        item { Text(text(unavailable), Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp)) }
        return
    }
    item("comments-header") {
        Column(Modifier.padding(start = pageStart, end = pageEnd, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var rules by remember { mutableStateOf(false) }
            var number by remember(comments.filter) { mutableStateOf(comments.filter?.toString().orEmpty()) }
            fun filter() { comments.filter = number.toIntOrNull()?.takeIf { it > 0 } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Picker(sorts.map { text(it.second) }, comments.sortIndex) {
                    comments.sortIndex = it
                    PrefManager.setVal(PrefName.CommentSortOrder, sorts[it].first)
                }
                SmallField(number, text(if (comments.anime) R.string.comments_filter_episode else R.string.comments_filter_chapter),
                    Modifier.width(210.dp), Icons.Filter, enter = ::filter) {
                    if (it.length <= 6 && it.all(Char::isDigit)) number = it
                    if (it.isEmpty()) filter()
                }
                Round(Icons.Filter, text(R.string.filter), comments.filter != null, ::filter)
                Round(Icons.Info, text(R.string.comments_rules_title), rules) { rules = !rules }
                Round(Icons.Refresh, text(R.string.retry)) { comments.refresh() }
            }
            if (rules) Text(text(R.string.comments_rules), Modifier.card(), style = MaterialTheme.typography.bodyMedium)
            if (comments.load is Load.Done) Composer(comments)
        }
    }
    when (comments.load) {
        Load.Loading -> item { Box(Modifier.padding(start = pageStart)) { Working(28.dp) } }
        is Load.Failed -> item { Text(text(R.string.failed_to_load), Modifier.padding(start = pageStart)) }
        is Load.Done -> {
            if (comments.comments.isEmpty()) item { Nothing() }
            items(comments.comments, { it.commentId }) { comment ->
                CommentCard(comment, comments, false)
                comments.replies[comment.commentId]?.forEach { reply ->
                    androidx.compose.runtime.key(reply.commentId) { CommentCard(reply, comments, true) }
                }
                comments.nextReply[comment.commentId]?.let { page ->
                    Box(Modifier.padding(start = pageStart + 32.dp, bottom = 8.dp)) {
                        Capsule(text(R.string.show_more), true) { comments.loadReplies(comment.commentId, page) }
                    }
                }
            }
            if (comments.next > 0) item {
                Box(Modifier.padding(start = pageStart, bottom = 20.dp)) {
                    Capsule(text(R.string.show_more), !comments.loadingMore) { comments.refresh(comments.next) }
                }
            }
        }
    }
}

@Composable
private fun Composer(state: CommentsState, parent: Comment? = null) {
    val value = if (parent == null) state.draft else state.response
    fun update(body: String) { if (parent == null) state.draft = body else state.response = body }
    var gif by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicTextField(value, { update(it) }, Modifier.fillMaxWidth().heightIn(min = 40.dp),
            enabled = !state.sending, maxLines = 6, cursorBrush = SolidColor(colors.primary),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface)) { field ->
            Box {
                if (value.isEmpty()) Text(text(if (parent == null) R.string.write_a_message else R.string.reply_hint), color = colors.onSurfaceVariant)
                field()
            }
        }
        if (gif) Row(verticalAlignment = Alignment.CenterVertically) {
            SmallField(link, text(R.string.composer_paste_link), Modifier.weight(1f), Icons.Picture) { link = it }
            Round(Icons.Add, text(R.string.comment_add_gif)) {
                if (gifUrl.matches(link.trim())) {
                    update((value + "\n![gif](${link.trim()})").trim())
                    gif = false
                    link = ""
                } else snackString(R.string.composer_paste_link)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (parent == null) {
                SmallField(state.tag, text(if (state.anime) R.string.comments_tag_episode else R.string.comments_tag_chapter),
                    Modifier.width(210.dp), Icons.Episodes) { if (it.length <= 6 && it.all(Char::isDigit)) state.tag = it }
                Round(Icons.Spoiler, text(R.string.comment_add_spoiler), state.spoiler) { state.spoiler = !state.spoiler }
            } else Round(Icons.Close, text(R.string.cancel)) { state.responding = null }
            Round(Icons.Picture, text(R.string.comment_add_gif), gif) { gif = !gif }
            if (state.sending) Working(28.dp) else if (value.isNotBlank()) Round(Icons.Send, text(R.string.comment_send)) { state.submit(parent) }
        }
    }
}

private val gifUrl = Regex("""https://[^\s()]+\.gif(?:\?[^\s()]*)?""", RegexOption.IGNORE_CASE)
private val gifs = Regex("""!\[gif]\((https://[^\s()]+)\)""", RegexOption.IGNORE_CASE)
private val spoilers = Regex("""\|\|([\s\S]+?)\|\||~!([\s\S]+?)!~|>!([\s\S]+?)!<""")

internal fun commentBody(content: String, reveal: Boolean): String =
    spoilers.replace(content) { if (reveal) it.groupValues.drop(1).first(String::isNotEmpty) else "••••" }

@Composable
internal fun CommentText(content: String) {
    var reveal by remember(content) { mutableStateOf(false) }
    val visible = remember(content, reveal) { commentBody(content, reveal) }
    val words = remember(visible) {
        val plain = ani.dantotsu.shared.plainText(gifs.replace(visible, ""))
        androidx.compose.ui.text.buildAnnotatedString {
            var at = 0
            for (match in Regex("""\*\*(.+?)\*\*|\*(.+?)\*|~~(.+?)~~|\[([^]]+)]\((https?://[^\s()]+)\)""").findAll(plain)) {
                append(plain.substring(at, match.range.first))
                val parts = match.groupValues
                val mark = when {
                    parts[1].isNotEmpty() -> pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                    parts[2].isNotEmpty() -> pushStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                    parts[3].isNotEmpty() -> pushStyle(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough))
                    else -> pushLink(androidx.compose.ui.text.LinkAnnotation.Url(parts[5]))
                }
                append(parts.drop(1).first(String::isNotEmpty))
                pop(mark)
                at = match.range.last + 1
            }
            append(plain.substring(at))
        }
    }
    if (words.isNotBlank()) Text(words, style = MaterialTheme.typography.bodyMedium)
    if (spoilers.containsMatchIn(content)) Capsule(text(if (reveal) R.string.hide_spoilers else R.string.show_spoilers), true) { reveal = !reveal }
    gifs.findAll(visible).map { it.groupValues[1] }.filter(gifUrl::matches).take(4).forEach { url ->
        var show by remember(url) { mutableStateOf(false) }
        if (show) coil3.compose.AsyncImage(url, "GIF", Modifier.heightIn(max = 220.dp).clip(cardShape(12.dp)))
        else Capsule("GIF", true, icon = Icons.Picture) { show = true }
    }
}

@Composable
private fun CommentCard(comment: Comment, state: CommentsState, nested: Boolean) {
    var confirm by remember { mutableStateOf(false) }
    val mine = CommentsAPI.userId == comment.userId
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = pageStart + if (nested) 32.dp else 0.dp, end = pageEnd, bottom = 8.dp).card(),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Small(comment.profilePictureUrl, 28.dp, 28.dp, CircleShape)
            Text(comment.username, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            if (comment.isAdmin == true) BadgeTag("Admin") else if (comment.isMod == true) BadgeTag("Mod")
            BadgeTag(text(R.string.comment_level, kotlin.math.sqrt(comment.totalVotes.coerceAtLeast(0) / 0.8).toInt()))
            Text(comment.timestamp.take(10), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
        comment.tag?.let { tag ->
            Capsule(text(if (state.anime) R.string.episode_n else R.string.chapter_num, tag.toString()), true) { state.filter = tag }
        }
        CommentText(comment.content)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Round(Icons.Upvote, text(R.string.comment_upvote), comment.userVoteType == 1) { state.vote(comment, 1) }
            Text((comment.upvotes - comment.downvotes).toString(), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
            Round(Icons.Downvote, text(R.string.comment_downvote), comment.userVoteType == -1) { state.vote(comment, -1) }
            if (!nested) {
                Round(Icons.Reply, text(R.string.reply)) { state.respond(comment, false) }
                val open = comment.commentId in state.replies
                if (open || (comment.replyCount ?: 0) > 0) {
                    Capsule(if (open) text(R.string.hide_replies) else text(R.string.view_replies_count, comment.replyCount ?: 0), true) {
                        state.loadReplies(comment.commentId)
                    }
                }
            }
            if (mine) Round(Icons.Edit, text(R.string.edit)) { state.respond(comment, true) }
            Round(if (mine) Icons.Delete else Icons.Report, text(if (mine) R.string.delete_comment else R.string.report_comment)) { confirm = !confirm }
        }
        if (confirm) {
            Text(text(if (mine) R.string.delete_comment_confirm else R.string.report_comment_confirm))
            SheetButtons(if (mine) R.string.delete else R.string.report, !state.sending, { confirm = false }) {
                confirm = false
                if (mine) state.delete(comment) else state.report(comment)
            }
        }
        if (state.responding?.commentId == comment.commentId) Composer(state, comment)
    }
}

@Composable
private fun BadgeTag(label: String) {
    val colors = MaterialTheme.colorScheme
    Text(label, Modifier.background(colors.primaryContainer, controlShape).padding(horizontal = 8.dp, vertical = 3.dp),
        color = colors.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
}
