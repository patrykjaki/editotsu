package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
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
import ani.dantotsu.media.Media
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.shared.plainText
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FeedPage(state: AppState) {
    if (state.account == null) {
        var forum by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Choice(
                listOf(text(R.string.feed), text(R.string.forum)),
                if (forum) 1 else 0,
                { forum = it == 1 },
                Modifier.padding(start = pageStart, top = 12.dp),
            )
            if (forum) ForumPage() else SignInPage(Tab.FEED, state)
        }
        return
    }
    FeedContent(state, state.feed)
}

@Composable
internal fun FeedContent(
    state: AppState,
    feed: Listing<Activity>?,
    initialComposer: Boolean = false,
    initialKind: FeedKind = FeedKind.ALL,
    writer: SocialWriter? = null,
) {
    val activeWriter = writer ?: socialWriter(state)
    var composing by remember { mutableStateOf(initialComposer) }
    var forum by remember { mutableStateOf(false) }
    var kind by remember(state.everyone) { mutableStateOf(initialKind) }
    val draft = remember(state.account?.name) { PostDraft() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 12.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            val selected = if (forum) 2 else if (state.everyone) 1 else 0
            val change: (Int) -> Unit = {
                forum = it == 2
                if (!forum) state.everyone = it == 1
            }
            Choice(
                listOf(text(R.string.following), text(R.string.global), text(R.string.forum)),
                selected,
                change,
                Modifier.pageSelector(selected, 3, change),
            )
            if (!forum) Round(
                if (composing) Icons.Close else Icons.Add,
                text(if (composing) R.string.cancel else R.string.composer_title_new_status),
            ) {
                if (!draft.sending) composing = !composing
            }
        }
        if (forum) return@Column ForumPage()
        Pills(
            FeedKind.entries.map { text(it.label) to null },
            kind.ordinal,
            Modifier.padding(start = pageStart, end = pageEnd, bottom = 8.dp),
        ) { kind = FeedKind.entries[it] }
        if (composing) Box(Modifier.padding(start = pageStart, end = pageEnd, bottom = 12.dp)) {
            PostEditor(draft, R.string.composer_hint_status, { activeWriter.postActivity(it) }) {
                composing = false
                state.loadFeed()
            }
        }
        LaunchedEffect(state.everyone) { if (feed == null) state.loadFeed() }
        feed?.let { listing ->
            Cards(
                heading = text(R.string.feed),
                listing = listing,
                key = { post -> post.id },
                retry = state::loadFeed,
                filter = kind::matches,
                emptyText = kind.empty,
            ) { post ->
                PostCard(post, state, writer = activeWriter) { state.openPost(post.id, post) }
            }
        }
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
fun <T> Cards(
    heading: String,
    listing: Listing<T>,
    key: (T) -> Any,
    retry: () -> Unit,
    filter: (T) -> Boolean = { true },
    emptyText: Int = R.string.nothing_here,
    card: @Composable (T) -> Unit,
) = Loaded(listing.load, retry) { all ->
    val shown = all.filter(filter)
    var autoPages by remember(listing, emptyText) { mutableIntStateOf(0) }
    LaunchedEffect(listing, shown.size, listing.more, emptyText) {
        if (shown.isEmpty() && listing.more && autoPages < 5) {
            autoPages++
            listing.next()
        }
    }
    if (shown.isEmpty()) {
        return@Loaded Middle {
            if (listing.more && autoPages < 5) Working()
            else Text(text(emptyText), style = MaterialTheme.typography.titleMedium)
        }
    }
    val grid = rememberLazyStaggeredGridState()
    RefreshScroll(grid)
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Adaptive(CARD_WIDTH),
        Modifier.fillMaxSize(),
        grid,
        PaddingValues(start = pageStart, end = pageEnd, top = PAGE_TOP, bottom = 24.dp),
        verticalItemSpacing = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("heading", span = StaggeredGridItemSpan.FullLine) { Text(heading, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.headlineMedium) }
        // Only those of the first screen come one after another; what is scrolled to just is there.
        itemsIndexed(shown, { _, it -> key(it) }) { index, it -> Box(if (index < 8) Modifier.arrives(index) else Modifier) { card(it) } }
    }
    LaunchedEffect(listing, shown.size) {
        snapshotFlow { grid.layoutInfo.run { totalItemsCount - (visibleItemsInfo.lastOrNull()?.index ?: 0) } }.collect { left -> if (left < 10) listing.next() }
    }
}

/** Keep the existing press behaviour on rows with independent child actions. */
@Composable
internal fun Modifier.liftRow(): Modifier {
    val mouse = remember { MutableInteractionSource() }
    return lifts(mouse).hoverable(mouse)
}

@Composable
internal fun LinkedCover(media: Media?, title: String, address: String?, name: String, width: Dp, height: Dp, open: () -> Unit) {
    val picture = @Composable {
        AsyncImage(
            picture(address, 460, 657),
            title,
            Modifier.size(width, height).liftRow().travels(name).clip(cardShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(role = Role.Button, onClick = open),
            contentScale = ContentScale.Crop,
        )
    }
    // A feed excerpt does not say whether this title is already on the list or a favourite.
    if (media != null) TitleMenu(media, open, picture)
    else ActionMenu({
        listOfNotNull(
            Triple(text(R.string.theme_versions_open), "arrow.up.forward.square", open),
            title.takeIf { it.isNotBlank() }?.let { Triple(text(R.string.cover_hold_copy), "doc.on.doc") { windowSystem.copy(it) } },
        )
    }, picture)
}

@Composable
private fun ActivityCover(state: AppState, source: ani.dantotsu.connections.anilist.api.Media, name: String, width: Dp, height: Dp) {
    val known = (state.details[source.id] as? Load.Done)?.value
    LinkedCover(
        known,
        source.title?.userPreferred.orEmpty(),
        known?.cover ?: source.coverImage?.large ?: source.coverImage?.medium,
        name,
        width,
        height,
    ) { state.openTitle(source.id, name) }
}

private val CARD @Composable get() = cardShape(16.dp)

@Composable
internal fun Modifier.card(open: (() -> Unit)? = null) = fillMaxWidth().clip(CARD)
    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
    .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier).padding(16.dp)

@Composable
internal fun Small(address: String?, width: Dp, height: Dp, shape: Shape, modifier: Modifier = Modifier) = AsyncImage(
    picture(address, width.value.toInt() * 2, height.value.toInt() * 2),
    contentDescription = null,
    modifier.size(width, height).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    contentScale = ContentScale.Crop,
)

/** Who wrote it and when; leads to their profile. */
@Composable
private fun Writer(user: User?, at: Int, place: String, state: AppState, face: String? = "face $place") = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Row(
        Modifier.weight(1f).clip(CAPSULE).clickable(user != null, role = Role.Button) { user?.let { state.openProfile(it.id, it.name.orEmpty(), face) } }.padding(end = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostCard(
    post: Activity,
    state: AppState,
    atWriter: Boolean = false,
    writer: SocialWriter? = null,
    onDeleted: (() -> Unit)? = null,
    onEdited: ((Activity) -> Unit)? = null,
    open: (() -> Unit)? = null,
) = Box(Modifier.clip(CARD)) {
    val activeWriter = writer ?: socialWriter(state)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val media = post.media
    val body = (post.text ?: post.message)?.let(::plainText)?.takeIf { it.isNotEmpty() }

    val canEdit = when (post.typename) {
        "TextActivity" -> activeWriter.canOwn(post.userId)
        "MessageActivity" -> activeWriter.canOwn(post.messengerId ?: post.messenger?.id)
        else -> false
    }
    val canDelete = activeWriter.canDeleteActivity(post)
    val canPin = post.typename != "MessageActivity" && activeWriter.canOwn(post.userId)

    var liked by remember(post.id) { mutableStateOf(post.isLiked == true) }
    var likeCount by remember(post.id) { mutableIntStateOf(post.likeCount ?: 0) }
    var pinned by remember(post.id, post.isPinned) { mutableStateOf(post.isPinned == true) }
    var subscribed by remember(post.id, post.isSubscribed) { mutableStateOf(post.isSubscribed == true) }
    var editing by remember(post.id) { mutableStateOf(false) }
    var confirmingDelete by remember(post.id) { mutableStateOf(false) }
    var deleting by remember(post.id) { mutableStateOf(false) }

    if (media != null) SoftColors(media.coverImage?.medium, Modifier.matchParentSize(), 0.45f, left = 0f, sideways = true)

    @Composable
    fun Actions() = FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Like(liked, likeCount) { working ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { activeWriter.toggleLike(post.id, "ACTIVITY") }.getOrDefault(false)
                }
                if (ok) {
                    val nextLiked = !liked
                    val nextCount = (likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                    liked = nextLiked
                    likeCount = nextCount
                    post.isLiked = nextLiked
                    post.likeCount = nextCount
                } else {
                    snackString(R.string.activity_like_failed)
                }
                working(false)
            }
        }
        IconText(Icons.Feed, "${post.replyCount}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        if (activeWriter.canWrite) {
            Round(
                icon = if (subscribed) Icons.BellOn else Icons.BellOff,
                name = text(if (subscribed) R.string.feed_unsubscribe else R.string.feed_subscribe),
                on = subscribed,
            ) {
                val nextSub = !subscribed
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { activeWriter.toggleActivitySubscription(post.id, nextSub) }.getOrDefault(false)
                    }
                    if (ok) {
                        subscribed = nextSub
                        post.isSubscribed = nextSub
                        snackString(text(if (nextSub) R.string.desktop_activity_subscribed else R.string.desktop_activity_unsubscribed))
                    } else {
                        snackString(R.string.activity_subscription_failed)
                    }
                }
            }
        }
        if (canPin) {
            Round(
                icon = Icons.Pin,
                name = text(if (pinned) R.string.feed_unpin else R.string.feed_pin),
                on = pinned,
            ) {
                val nextPinned = !pinned
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { activeWriter.toggleActivityPin(post.id, nextPinned) }.getOrDefault(false)
                    }
                    if (ok) {
                        pinned = nextPinned
                        post.isPinned = nextPinned
                        snackString(text(if (nextPinned) R.string.desktop_activity_pinned else R.string.desktop_activity_unpinned))
                    } else {
                        snackString(R.string.activity_pin_failed)
                    }
                }
            }
        }
        if (canEdit) {
            Round(Icons.Edit, text(R.string.edit), editing) {
                editing = !editing
                confirmingDelete = false
            }
        }
        if (canDelete) {
            Round(Icons.Delete, text(R.string.delete), confirmingDelete) {
                confirmingDelete = !confirmingDelete
                editing = false
            }
        }
    }

    Column(Modifier.card(if (editing || confirmingDelete) null else open), Arrangement.spacedBy(12.dp)) {
        Writer(post.user ?: post.messenger, post.createdAt, "post ${post.id}", state, if (atWriter) null else "face post ${post.id}")
        if (post.typename == "MessageActivity" && post.isPrivate == true) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Lock, text(R.string.feed_private), Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Text(text(R.string.feed_private), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (media != null) Row(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(16.dp),
            Alignment.Top,
        ) {
            ActivityCover(state, media, "post ${post.id}", 72.dp, 103.dp)
            Column(Modifier.weight(1f).heightIn(min = 103.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column(
                    Modifier.fillMaxWidth().clip(cardShape(8.dp)).clickable(role = Role.Button) { state.openTitle(media.id, "post ${post.id}") },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(ActivityItemBuilder.formatListActivityStatus(post.status, post.progress), color = colors.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(media.title?.userPreferred.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (body == null && !editing) Actions()
            }
        }
        if (editing) {
            val editDraft = remember(post.id) { PostDraft(editableMarkdown(post.text ?: post.message.orEmpty())) }
            var savedBody by remember { mutableStateOf("") }
            PostEditor(
                draft = editDraft,
                hint = if (post.typename == "MessageActivity") R.string.composer_hint_reply else R.string.composer_hint_status,
                write = { textBody ->
                    savedBody = textBody
                    if (post.typename == "MessageActivity") {
                        activeWriter.postMessage(
                            userId = post.recipientId ?: post.recipient?.id ?: 0,
                            text = textBody,
                            edit = post.id,
                            isPrivate = post.isPrivate == true,
                        )
                    } else {
                        activeWriter.postActivity(textBody, edit = post.id)
                    }
                },
                cancel = { if (!editDraft.sending) editing = false },
            ) {
                val updated = if (post.typename == "MessageActivity") post.copy(message = savedBody) else post.copy(text = savedBody)
                state.replaceActivity(updated)
                onEdited?.invoke(updated)
                editing = false
            }
        } else if (body != null) {
            if (open == null) SelectionContainer { Text(body, style = MaterialTheme.typography.bodyLarge) }
            else Text(body, style = MaterialTheme.typography.bodyLarge, maxLines = 8, overflow = TextOverflow.Ellipsis)
        }
        if (media == null || body != null || editing) Actions()
        if (confirmingDelete) {
            Text(text(R.string.delete_activity_confirm), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            SheetButtons(R.string.delete, !deleting, { confirmingDelete = false }) {
                deleting = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { activeWriter.deleteActivity(post.id) }.getOrDefault(false)
                    }
                    deleting = false
                    if (ok) {
                        confirmingDelete = false
                        state.removeActivity(post.id)
                        snackString(R.string.activity_deleted)
                        onDeleted?.invoke()
                    } else {
                        snackString(R.string.activity_delete_failed)
                    }
                }
            }
        }
    }
}

/** Fills, jumps and sends out a ring when it is given. */
@Composable
fun HeartIcon(given: Boolean, empty: Color) {
    val primary = MaterialTheme.colorScheme.primary
    Icon(if (given) Icons.Heart else Icons.HeartOutline, text(R.string.favourites), Modifier.glowsOnce(given, primary).pops(given, 0.4f).size(18.dp), tint = if (given) primary else empty)
}

@Composable
internal fun Like(liked: Boolean, count: Int, toggle: (working: (Boolean) -> Unit) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Shown at once; it goes back if AniList doesn't take it.
    var hoped by remember { mutableStateOf<Boolean?>(null) }
    val shown = hoped ?: liked
    Row(
        Modifier.clickable(hoped == null, role = Role.Checkbox) { hoped = !liked; toggle { if (!it) hoped = null } }.height(32.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        HeartIcon(shown, colors.onSurfaceVariant)
        val number = count + if (shown == liked) 0 else if (shown) 1 else -1
        Text("$number", Modifier.rolls(number), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
    }
}

/** The post stays on the left while its replies scroll beside it; one below the other where there is no room for both. */
@Composable
fun PostPage(state: AppState, opened: Opened.Post) = Loaded(state.replies[opened.id], { state.loadPost(opened) }) { (post, answers) ->
    val writer = socialWriter(state)
    val replyDraft = remember(opened.id, state.account?.name) { PostDraft() }
    val canReply = (state.account != null || writer.canWrite) && post.isLocked != true
    BoxWithConstraints {
        val wide = maxWidth - pageStart - pageEnd >= CARD_WIDTH * 2
        val replies: LazyListScope.() -> Unit = {
            item("replies") { Text(text(R.string.replies), style = MaterialTheme.typography.titleLarge) }
            if (canReply) {
                item("reply-compose") {
                    PostEditor(replyDraft, R.string.composer_hint_reply, { writer.postReply(post.id, it) }) {
                        state.loadPost(opened)
                    }
                }
            }
            if (answers.isEmpty()) item("none") { Text(text(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(answers, { _, it -> it.id }) { index, it ->
                Box(Modifier.arrives(index + 1)) {
                    ReplyCard(
                        reply = it,
                        postId = post.id,
                        canReply = canReply,
                        state = state,
                        writer = writer,
                        onMention = { name -> replyDraft.insert("@$name ") },
                        onEdited = { updated ->
                            state.replies[opened.id] = Load.Done(post to answers.map { r -> if (r.id == updated.id) updated else r })
                        },
                        onDeleted = { removedId ->
                            val updatedPost = post.copy(replyCount = (post.replyCount - 1).coerceAtLeast(0))
                            state.replaceActivity(updatedPost)
                            state.replies[opened.id] = Load.Done(updatedPost to answers.filterNot { r -> r.id == removedId })
                        },
                    )
                }
            }
        }
        val edges = PaddingValues(top = PAGE_TOP, bottom = 24.dp)
        val gaps = Arrangement.spacedBy(12.dp)
        if (wide) Row(Modifier.padding(start = pageStart, end = pageEnd), Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(edges)) {
                PostCard(post, state, writer = writer, onDeleted = { state.back() })
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = edges, verticalArrangement = gaps, content = replies)
        } else LazyColumn(Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd), contentPadding = edges, verticalArrangement = gaps) {
            item("post") { PostCard(post, state, writer = writer, onDeleted = { state.back() }) }
            replies()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplyCard(
    reply: ActivityReply,
    postId: Int,
    canReply: Boolean,
    state: AppState,
    writer: SocialWriter,
    onMention: (String) -> Unit,
    onEdited: (ActivityReply) -> Unit,
    onDeleted: (Int) -> Unit,
) = Column(Modifier.padding(start = 32.dp).card(), Arrangement.spacedBy(12.dp)) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val isMine = writer.canOwn(reply.userId)
    var liked by remember(reply.id) { mutableStateOf(reply.isLiked) }
    var likeCount by remember(reply.id) { mutableIntStateOf(reply.likeCount) }
    var editing by remember(reply.id) { mutableStateOf(false) }
    var confirmingDelete by remember(reply.id) { mutableStateOf(false) }
    var deleting by remember(reply.id) { mutableStateOf(false) }

    Writer(reply.user, reply.createdAt, "reply ${reply.id}", state)
    if (editing) {
        val editDraft = remember(reply.id) { PostDraft(editableMarkdown(reply.text)) }
        var savedBody by remember { mutableStateOf("") }
        PostEditor(
            draft = editDraft,
            hint = R.string.composer_hint_reply,
            write = { textBody ->
                savedBody = textBody
                writer.postReply(postId, textBody, edit = reply.id)
            },
            cancel = { if (!editDraft.sending) editing = false },
        ) {
            editing = false
            onEdited(reply.copy(text = savedBody))
        }
    } else {
        SelectionContainer { Text(plainText(reply.text), style = MaterialTheme.typography.bodyLarge) }
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Like(liked, likeCount) { working ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { writer.toggleLike(reply.id, "ACTIVITY_REPLY") }.getOrDefault(false)
                }
                if (ok) {
                    val nextLiked = !liked
                    val nextCount = (likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                    liked = nextLiked
                    likeCount = nextCount
                    reply.isLiked = nextLiked
                    reply.likeCount = nextCount
                } else {
                    snackString(R.string.activity_like_failed)
                }
                working(false)
            }
        }
        if (canReply) {
            Round(Icons.Reply, text(R.string.reply)) {
                reply.user.name?.takeIf { it.isNotBlank() }?.let(onMention)
            }
        }
        if (isMine) {
            Round(Icons.Edit, text(R.string.edit), editing) {
                editing = !editing
                confirmingDelete = false
            }
            Round(Icons.Delete, text(R.string.delete), confirmingDelete) {
                confirmingDelete = !confirmingDelete
                editing = false
            }
        }
    }
    if (confirmingDelete) {
        Text(text(R.string.delete_reply_confirm), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        SheetButtons(R.string.delete, !deleting, { confirmingDelete = false }) {
            deleting = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { writer.deleteActivityReply(reply.id) }.getOrDefault(false)
                }
                deleting = false
                if (ok) {
                    confirmingDelete = false
                    snackString(R.string.reply_deleted)
                    onDeleted(reply.id)
                } else {
                    snackString(R.string.reply_delete_failed)
                }
            }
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
        if (media != null) ActivityCover(state, media, "alert ${alert.id}", 48.dp, 68.dp) else Small(person?.avatar?.medium, 48.dp, 48.dp, CircleShape)
        Column {
            val content = remember(alert) { ActivityItemBuilder.buildContent(checkNotNull(currContext()), alert) }
            Text(
                buildAnnotatedString {
                    append(content.text)
                    val start = content.highlight?.let(content.text::indexOf) ?: -1
                    if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + content.highlight.orEmpty().length)
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(ActivityItemBuilder.getDateTime(alert.createdAt), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
    }
}
