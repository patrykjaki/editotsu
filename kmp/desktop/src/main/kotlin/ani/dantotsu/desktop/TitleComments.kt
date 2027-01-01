package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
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

private val COMMENT_SORTS = listOf("newest" to "Newest", "oldest" to "Oldest", "popular" to "Most liked")

internal class CommentsState(val media: Media, private val scope: CoroutineScope) {
    var enabled by mutableStateOf(CommentsOptIn.isEnabled())
    var sortIndex by mutableIntStateOf(0)
    var load by mutableStateOf<Load<Unit>>(Load.Loading)
    val comments = mutableStateListOf<Comment>()
    val replies = mutableStateMapOf<Int, List<Comment>>()
    var draft by mutableStateOf("")
    var sending by mutableStateOf(false)
    var replyTo by mutableStateOf<Comment?>(null)
    var replyDraft by mutableStateOf("")

    fun enable() {
        CommentsOptIn.setEnabled(true)
        enabled = true
        refresh()
    }

    fun refresh() {
        if (!enabled) return
        scope.launch {
            load = Load.Loading
            load = try {
                val ctx = currContext()
                if (ctx != null && CommentsAPI.authToken == null) {
                    withContext(Dispatchers.IO) { runCatching { CommentsAPI.fetchAuthToken(ctx) } }
                }
                val sort = COMMENT_SORTS.getOrNull(sortIndex)?.first
                val res = withContext(Dispatchers.IO) { CommentsAPI.getCommentsForId(media.id, page = 1, tag = null, sort = sort) }
                comments.clear()
                comments.addAll(res?.comments.orEmpty().filter { it.deleted != true })
                Load.Done(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Load.Failed(text(R.string.failed_to_load))
            }
        }
    }

    fun loadReplies(commentId: Int) {
        if (commentId in replies) {
            replies.remove(commentId)
            return
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { CommentsAPI.getRepliesFromId(commentId) }.getOrNull() }
            replies[commentId] = res?.comments.orEmpty().filter { it.deleted != true }
        }
    }

    fun post(parent: Comment? = null) {
        val body = (if (parent == null) draft else replyDraft).trim()
        if (body.isEmpty() || sending) return
        scope.launch {
            sending = true
            val created = withContext(Dispatchers.IO) {
                val ctx = currContext()
                if (ctx != null && CommentsAPI.authToken == null) runCatching { CommentsAPI.fetchAuthToken(ctx) }
                CommentsAPI.comment(media.id, parent?.commentId, body, null)
            }
            sending = false
            if (created != null) {
                if (parent == null) {
                    draft = ""
                    comments.add(0, created)
                } else {
                    replyDraft = ""
                    replyTo = null
                    replies[parent.commentId] = replies[parent.commentId].orEmpty() + created
                }
            }
        }
    }

    fun vote(comment: Comment, type: Int) {
        scope.launch {
            val next = if (comment.userVoteType == type) 0 else type
            val ok = withContext(Dispatchers.IO) { CommentsAPI.vote(comment.commentId, next) }
            if (ok) refresh()
        }
    }

    fun delete(comment: Comment) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { CommentsAPI.deleteComment(comment.commentId) }
            if (ok) {
                comments.removeAll { it.commentId == comment.commentId }
                replies.keys.toList().forEach { key ->
                    replies[key] = replies[key].orEmpty().filterNot { it.commentId == comment.commentId }
                }
            }
        }
    }
}

@Composable
internal fun rememberComments(media: Media): CommentsState {
    val scope = rememberCoroutineScope()
    val state = remember(media.id) { CommentsState(media, scope) }
    LaunchedEffect(media.id, state.enabled, state.sortIndex) {
        if (state.enabled) state.refresh()
    }
    return state
}

internal fun LazyListScope.comments(comments: CommentsState, app: AppState) {
    if (!comments.enabled) {
        item("comments-optin") {
            Column(
                Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp).fillMaxWidth().card(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text(R.string.comments), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Comments are hosted on Dantotsu's third-party server and disabled until you opt in.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Capsule("Enable comments", true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                    comments.enable()
                }
            }
        }
        return
    }

    item("comments-header") {
        Column(Modifier.padding(start = pageStart, end = pageEnd, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Pills(COMMENT_SORTS.map { it.second to null }, comments.sortIndex) { comments.sortIndex = it }
            if (app.account != null) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = comments.draft,
                        onValueChange = { comments.draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Write a comment…") },
                        singleLine = false,
                        maxLines = 4,
                    )
                    Capsule("Post", !comments.sending && comments.draft.isNotBlank(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                        comments.post()
                    }
                }
            }
        }
    }

    when (comments.load) {
        Load.Loading -> item("comments-loading") {
            Box(Modifier.padding(start = pageStart, end = pageEnd, top = 24.dp)) { Working(32.dp) }
        }
        is Load.Failed -> item("comments-failed") {
            Row(Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(text(R.string.failed_to_load), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Capsule(text(R.string.retry), true) { comments.refresh() }
            }
        }
        is Load.Done -> {
            if (comments.comments.isEmpty()) {
                item("comments-empty") { Nothing() }
            } else {
                items(comments.comments, { it.commentId }) { comment ->
                    CommentCard(comment, comments, app, nested = false)
                }
            }
        }
    }
}

@Composable
private fun CommentCard(comment: Comment, state: CommentsState, app: AppState, nested: Boolean) {
    val startPad = if (nested) pageStart + 32.dp else pageStart
    Column(
        Modifier.padding(start = startPad, end = pageEnd, bottom = 8.dp).fillMaxWidth().card(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Small(comment.profilePictureUrl, 28.dp, 28.dp, CircleShape)
            Text(comment.username, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (comment.isAdmin == true) BadgeTag("Admin") else if (comment.isMod == true) BadgeTag("Mod")
            Spacer(Modifier.weight(1f))
            Text(comment.timestamp.take(10), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
        Text(comment.content, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            val score = comment.upvotes - comment.downvotes
            Text(
                "▲ ${if (score >= 0) "+$score" else "$score"}",
                Modifier.clip(controlShape).clickable(role = Role.Button) {
                    if (app.account == null) snackString("Sign in to vote") else state.vote(comment, 1)
                }.padding(horizontal = 6.dp, vertical = 2.dp),
                color = if (comment.userVoteType == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            if (!nested) {
                val replyCount = comment.replyCount ?: 0
                val shownReplies = state.replies[comment.commentId]
                if (replyCount > 0 || shownReplies != null) {
                    Text(
                        if (shownReplies != null) "Hide replies" else "$replyCount replies",
                        Modifier.clip(controlShape).clickable(role = Role.Button) { state.loadReplies(comment.commentId) }.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (app.account != null) {
                    Text(
                        "Reply",
                        Modifier.clip(controlShape).clickable(role = Role.Button) {
                            state.replyTo = if (state.replyTo?.commentId == comment.commentId) null else comment
                            state.replyDraft = ""
                        }.padding(horizontal = 6.dp, vertical = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (CommentsAPI.userId != null && comment.userId == CommentsAPI.userId) {
                Text(
                    text(R.string.delete),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { state.delete(comment) }.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (state.replyTo?.commentId == comment.commentId) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.replyDraft,
                    onValueChange = { state.replyDraft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Reply to ${comment.username}…") },
                    singleLine = true,
                )
                Capsule("Send", !state.sending && state.replyDraft.isNotBlank(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                    state.post(comment)
                }
            }
        }
    }
    if (!nested) {
        state.replies[comment.commentId]?.forEach { reply ->
            CommentCard(reply, state, app, nested = true)
        }
    }
}

@Composable
private fun BadgeTag(label: String) {
    Box(Modifier.clip(controlShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}
