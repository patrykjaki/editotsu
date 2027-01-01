package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.currContext
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.shared.plainText
import coil3.compose.AsyncImage

@Composable
fun FeedPage(state: AppState) {
    if (state.account == null) return SignInPage(Tab.FEED, state)
    var composing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 12.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Choice(listOf(text(R.string.following), text(R.string.global)), if (state.everyone) 1 else 0, { state.everyone = it == 1 })
            GlassButton({ composing = !composing }, main = !composing) {
                Icon(if (composing) Icons.Close else Icons.Add, contentDescription = null, Modifier.size(18.dp))
                Text(if (composing) text(R.string.cancel) else "New post")
            }
        }
        if (composing) {
            Row(
                Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, bottom = 12.dp).card(),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Share an update on AniList…") },
                    maxLines = 4,
                )
                Capsule("Post", !sending && draft.isNotBlank(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                    val body = draft.trim()
                    if (body.isEmpty()) return@Capsule
                    sending = true
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { Anilist.mutation.postActivity(body) }
                        sending = false
                        if (res.ok) {
                            draft = ""
                            composing = false
                            state.loadFeed()
                        } else {
                            snackString(res.message.ifBlank { text(R.string.failed_to_load) })
                        }
                    }
                }
            }
        }
        val feed = state.feed
        LaunchedEffect(state.everyone) { if (feed == null) state.loadFeed() }
        feed?.let { Cards(text(R.string.feed), it, { post -> post.id }, state::loadFeed) { post -> PostCard(post, state) { state.openPost(post.id, post) } } }
    }
}

@Composable
fun AlertsPage(state: AppState) {
    if (state.account == null) return SignInPage(Tab.ALERTS, state)
    Column(Modifier.fillMaxSize()) {
        state.alerts?.let { Cards(text(R.string.nav_notifications), it, { alert -> alert.id }, state::refresh) { alert -> AlertCard(alert, state) } }
    }
}

/** A card is at least this wide; as many as fit lie side by side, one on a phone. */
val CARD_WIDTH = 380.dp

@Composable
fun <T> Cards(heading: String, listing: Listing<T>, key: (T) -> Any, retry: () -> Unit, card: @Composable (T) -> Unit) = Loaded(listing.load, retry) { all ->
    if (all.isEmpty()) return@Loaded Middle { Text(text(R.string.nothing_here), style = MaterialTheme.typography.titleMedium) }
    val grid = rememberLazyStaggeredGridState()
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Adaptive(CARD_WIDTH), Modifier.fillMaxSize(), grid,
        PaddingValues(start = pageStart, end = pageEnd, top = PAGE_TOP, bottom = 24.dp), verticalItemSpacing = 12.dp, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("heading", span = StaggeredGridItemSpan.FullLine) { Text(heading, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.headlineMedium) }
        // Only those of the first screen come one after another; what is scrolled to just is there.
        itemsIndexed(all, { _, it -> key(it) }) { index, it -> Box(if (index < 8) Modifier.arrives(index) else Modifier) { card(it) } }
    }
    LaunchedEffect(listing) {
        snapshotFlow { grid.layoutInfo.run { totalItemsCount - (visibleItemsInfo.lastOrNull()?.index ?: 0) } }.collect { left -> if (left < 10) listing.next() }
    }
}

private val CARD @Composable get() = cardShape(16.dp)

@Composable
internal fun Modifier.card(open: (() -> Unit)? = null) = fillMaxWidth().clip(CARD)
    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
    .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier).padding(16.dp)

@Composable
internal fun Small(address: String?, width: Dp, height: Dp, shape: Shape, modifier: Modifier = Modifier) = AsyncImage(
    picture(address, width.value.toInt() * 2, height.value.toInt() * 2), contentDescription = null,
    modifier.size(width, height).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentScale = ContentScale.Crop,
)

/** Who wrote it and when; leads to their profile. */
@Composable
private fun Writer(user: User?, at: Int, place: String, state: AppState, face: String? = "face $place") = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Row(
        Modifier.weight(1f).clip(CAPSULE).clickable(user != null, role = Role.Button) { user?.let { state.openProfile(it.id, it.name.orEmpty(), face) } }.padding(end = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(if (face != null) Modifier.travels(face) else Modifier) { Small(user?.avatar?.medium, 32.dp, 32.dp, CircleShape) }
        Text(user?.name.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(ActivityItemBuilder.getDateTime(at), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

/**
 * Without [open] the post is shown in full. The title's colours lie behind it, strongest beside its cover. On
 * the page of its writer ([atWriter]) their picture stays put: the same posts can be on the page before, and then every single one would fly.
 */
@Composable
fun PostCard(post: Activity, state: AppState, atWriter: Boolean = false, open: (() -> Unit)? = null) = Box(Modifier.clip(CARD)) {
    val media = post.media
    val body = (post.text ?: post.message)?.let(::plainText)?.takeIf { it.isNotEmpty() }
    if (media != null) SoftColors(media.coverImage?.medium, Modifier.matchParentSize(), 0.45f, left = 0f, sideways = true)
    @Composable
    fun Actions() = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.End), Alignment.CenterVertically) {
        var liked by remember(post.id) { mutableStateOf(post.isLiked == true) }
        Like(liked, post.likeCount ?: 0) { working ->
            state.like(post.id, "ACTIVITY") { ok ->
                if (ok) {
                    post.likeCount = (post.likeCount ?: 0) + if (liked) -1 else 1
                    post.isLiked = !liked
                    liked = !liked
                }
                working(false)
            }
        }
        IconText(Icons.Feed, "${post.replyCount}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    }
    Column(Modifier.card(open), Arrangement.spacedBy(12.dp)) {
        Writer(post.user ?: post.messenger, post.createdAt, "post ${post.id}", state, if (atWriter) null else "face post ${post.id}")
        if (media != null) Row(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(16.dp), Alignment.Top,
        ) {
            Box(Modifier.clip(cardShape(10.dp)).clickable(role = Role.Button) { state.openTitle(media.id, "post ${post.id}") }) {
                Small(media.coverImage?.large ?: media.coverImage?.medium, 72.dp, 103.dp, cardShape(10.dp))
            }
            Column(Modifier.weight(1f).height(103.dp)) {
                Column(
                    Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { state.openTitle(media.id, "post ${post.id}") },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(ActivityItemBuilder.formatListActivityStatus(post.status, post.progress), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(media.title?.userPreferred.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (body == null) {
                    Spacer(Modifier.weight(1f))
                    Actions()
                }
            }
        }
        if (body != null) {
            if (open == null) SelectionContainer { Text(body, style = MaterialTheme.typography.bodyLarge) }
            else Text(body, style = MaterialTheme.typography.bodyLarge, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
        if (media == null || body != null) Actions()
    }
}

/** Fills, jumps and sends out a ring when it is given. */
@Composable
fun HeartIcon(given: Boolean, empty: Color) {
    val primary = MaterialTheme.colorScheme.primary
    Icon(if (given) Icons.Heart else Icons.HeartOutline, text(R.string.favourites), Modifier.glowsOnce(given, primary).pops(given, 0.4f).size(18.dp), tint = if (given) primary else empty)
}

@Composable
private fun Like(liked: Boolean, count: Int, toggle: (working: (Boolean) -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Shown at once; it goes back if AniList doesn't take it.
    var hoped by remember { mutableStateOf<Boolean?>(null) }
    val shown = hoped ?: liked
    Row(
        Modifier.clickable(hoped == null, role = Role.Checkbox) { hoped = !liked; toggle { if (!it) hoped = null } }.height(32.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        HeartIcon(shown, colors.onSurfaceVariant)
        val number = count + if (shown == liked) 0 else if (shown) 1 else -1
        Text("$number", Modifier.rolls(number), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    }
}

/** The post stays on the left while its replies scroll beside it; one below the other where there is no room for both. */
@Composable
fun PostPage(state: AppState, opened: Opened.Post) = Loaded(state.replies[opened.id], { state.loadPost(opened) }) { (post, answers) ->
    var replyDraft by remember(opened.id) { mutableStateOf("") }
    var sending by remember(opened.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BoxWithConstraints {
        val wide = maxWidth - pageStart - pageEnd >= CARD_WIDTH * 2
        val replies: LazyListScope.() -> Unit = {
            item("replies") { Text(text(R.string.replies), style = MaterialTheme.typography.titleLarge) }
            if (state.account != null) {
                item("reply-compose") {
                    Row(Modifier.fillMaxWidth().card(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = replyDraft,
                            onValueChange = { replyDraft = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Write a reply…") },
                            maxLines = 4,
                        )
                        Capsule("Reply", !sending && replyDraft.isNotBlank(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                            val body = replyDraft.trim()
                            if (body.isEmpty()) return@Capsule
                            sending = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { Anilist.mutation.postReply(post.id, body) }
                                sending = false
                                if (res.ok) {
                                    replyDraft = ""
                                    state.loadPost(opened)
                                } else {
                                    snackString(res.message.ifBlank { text(R.string.failed_to_load) })
                                }
                            }
                        }
                    }
                }
            }
            if (answers.isEmpty()) item("none") { Text(text(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(answers, { _, it -> it.id }) { index, it -> Box(Modifier.arrives(index + 1)) { ReplyCard(it, state) } }
        }
        val edges = PaddingValues(top = PAGE_TOP, bottom = 24.dp)
        val gaps = Arrangement.spacedBy(12.dp)
        if (wide) Row(Modifier.padding(start = pageStart, end = pageEnd), Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(edges)) { PostCard(post, state) }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = edges, verticalArrangement = gaps, content = replies)
        } else LazyColumn(Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd), contentPadding = edges, verticalArrangement = gaps) {
            item("post") { PostCard(post, state) }
            replies()
        }
    }
}

@Composable
private fun ReplyCard(reply: ActivityReply, state: AppState) = Column(Modifier.padding(start = 32.dp).card(), Arrangement.spacedBy(12.dp)) {
    Writer(reply.user, reply.createdAt, "reply ${reply.id}", state)
    SelectionContainer { Text(plainText(reply.text), style = MaterialTheme.typography.bodyLarge) }
    var liked by remember(reply.id) { mutableStateOf(reply.isLiked) }
    Like(liked, reply.likeCount) { working ->
        state.like(reply.id, "ACTIVITY_REPLY") { ok ->
            if (ok) {
                reply.likeCount += if (liked) -1 else 1
                reply.isLiked = !liked
                liked = !liked
            }
            working(false)
        }
    }
}

/** Opens what it is about: the title, the post, else the person or thread in the browser. */
@Composable
private fun AlertCard(alert: Notification, state: AppState) {
    val media = alert.media
    val post = alert.activityId
    val person = alert.user
    val open: (() -> Unit)? = when {
        media != null -> fun() = state.openTitle(media.id, "alert ${alert.id}")
        post != null -> fun() = state.openPost(post)
        alert.thread != null -> fun() = openLinkInBrowser("https://anilist.co/forum/thread/${alert.thread?.id}")
        person != null -> fun() = state.openProfile(person.id, person.name.orEmpty())
        else -> null
    }
    Row(Modifier.card(open), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        if (media != null) Small(media.coverImage?.medium, 48.dp, 68.dp, cardShape(10.dp)) else Small(person?.avatar?.medium, 48.dp, 48.dp, CircleShape)
        Column {
            val content = remember(alert) { ActivityItemBuilder.buildContent(checkNotNull(currContext()), alert) }
            Text(buildAnnotatedString {
                append(content.text)
                val start = content.highlight?.let(content.text::indexOf) ?: -1
                if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + content.highlight.orEmpty().length)
            }, style = MaterialTheme.typography.bodyLarge)
            Text(ActivityItemBuilder.getDateTime(alert.createdAt), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
    }
}
