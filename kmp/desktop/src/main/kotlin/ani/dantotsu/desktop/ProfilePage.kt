package ani.dantotsu.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.media.Author
import ani.dantotsu.media.Character
import ani.dantotsu.media.Media
import ani.dantotsu.media.Studio
import ani.dantotsu.profile.ChartBuilder
import ani.dantotsu.profile.ChartBuilder.ChartKind
import ani.dantotsu.profile.ChartBuilder.MediaType
import ani.dantotsu.profile.ChartBuilder.SectionId
import ani.dantotsu.profile.ChartBuilder.StatType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.shared.plainText
import ani.dantotsu.snackString
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BOX @Composable get() = cardShape(16.dp)

@Composable
private fun Modifier.box() = clip(BOX).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)).padding(16.dp)

/** The three pages of the Android app's profile under one banner. */
@Composable
fun ProfilePage(state: AppState, opened: Opened.Profile) = Loaded(state.profiles[opened.id], { state.loadProfile(opened.id) }) { profile ->
    val user = profile.user
    val writer = socialWriter(state)
    var part by rememberSaveable { mutableIntStateOf(0) }
    var followList by remember(user.id) { mutableStateOf<Boolean?>(null) }
    var writingMessage by remember(user.id) { mutableStateOf(false) }
    var composingStatus by remember(user.id) { mutableStateOf(false) }
    var confirmingBlock by remember(user.id) { mutableStateOf(false) }
    var blocked by remember(user.id, user.isBlocked) { mutableStateOf(user.isBlocked) }
    var blocking by remember(user.id) { mutableStateOf(false) }
    var feedKind by remember(user.id) { mutableStateOf(FeedKind.ALL) }
    val statusDraft = remember(user.id) { PostDraft() }

    val list = rememberLazyListState()
    val watching = watching(user, state)
    val banner = user.bannerImage ?: (profile.anime + watching).firstNotNullOfOrNull { it.banner }
    // The part that comes slides in from the side its name is on.
    val change = remember { Animatable(1f) }
    var side by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val slides = Modifier.graphicsLayer {
        alpha = change.value.coerceIn(0f, 1f)
        if (!calm) translationX = side * (1f - change.value) * 24.dp.toPx()
    }
    LaunchedEffect(banner) { state.artwork = banner ?: user.avatar?.large }
    val choosePart: (Int) -> Unit = { next ->
        if (next != part) scope.launch {
            side = if (next > part) 1 else -1
            change.snapTo(0f)
            part = next
            change.animateTo(1f, moving())
        }
    }
    Choice(
        listOf(text(R.string.profile_overview), text(R.string.feed), text(R.string.stats)),
        part,
        choosePart,
        Modifier.padding(start = pageStart, top = 12.dp).pageSelector(part, 3, choosePart),
    )
    val posts = if (part == 1) state.postsOf(user.id) else null
    val isOwnProfile = writer.viewerId != null && user.id == writer.viewerId

    BoxWithConstraints {
        val room = maxWidth - pageStart - pageEnd
        LazyColumn(Modifier.fillMaxSize().tells(rememberHold(list)) { it.y }, list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item("header") {
                Banner(banner, if (banner == null) 200.dp else 300.dp, list) {
                    PersonHeader(user.name, user.avatar?.large ?: user.avatar?.medium, opened.face) {
                        Follows(
                            profile = profile,
                            state = state,
                            writer = writer,
                            blocked = blocked,
                            onOpenFollows = { following -> followList = following },
                            onWriteMessage = { writingMessage = true },
                            onBlock = { confirmingBlock = true },
                        )
                    }
                }
            }
            when (part) {
                0 -> item("overview") { Box(slides) { Overview(profile, watching, state, room >= WIDE) } }
                1 -> {
                    item("profile feed controls") {
                        Column(
                            slides.padding(start = pageStart, end = pageEnd, top = 16.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    Pills(FeedKind.entries.map { text(it.label) to null }, feedKind.ordinal) {
                                        feedKind = FeedKind.entries[it]
                                    }
                                }
                                if (writer.canWrite) {
                                    if (isOwnProfile) {
                                        Round(
                                            if (composingStatus) Icons.Close else Icons.Add,
                                            text(if (composingStatus) R.string.cancel else R.string.composer_title_new_status),
                                        ) { if (!statusDraft.sending) composingStatus = !composingStatus }
                                    } else {
                                        Round(Icons.Mail, text(R.string.write_a_message)) { writingMessage = true }
                                    }
                                }
                            }
                            if (composingStatus && isOwnProfile) {
                                PostEditor(statusDraft, R.string.composer_hint_status, { writer.postActivity(it) }) {
                                    composingStatus = false
                                    state.reloadPostsOf(user.id)
                                }
                            }
                        }
                    }
                    val known = (posts?.load as? Load.Done)?.value
                    if (known == null) {
                        item("waiting") { Box(Modifier.fillMaxWidth().height(320.dp)) { posts?.let { Loaded(it.load, it::next) {} } } }
                    } else {
                        val filtered = known.filter(feedKind::matches)
                        if (filtered.isEmpty()) {
                            item("profile feed empty") {
                                Box(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 32.dp), Alignment.Center) {
                                    Text(text(feedKind.empty), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        } else {
                            val columns = (room / CARD_WIDTH).toInt().coerceIn(1, 4)
                            items(filtered.chunked(columns), { it.first().id }) { line ->
                                Row(slides.padding(start = pageStart, end = pageEnd, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                                    line.forEach { post ->
                                        Box(Modifier.weight(1f)) {
                                            PostCard(post, state, atWriter = true, writer = writer) { state.openPost(post.id, post) }
                                        }
                                    }
                                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
                else -> item("stats") { Box(slides) { Stats(user.id, state, (room / 380.dp).toInt().coerceIn(1, 3)) } }
            }
        }
    }

    LaunchedEffect(posts) {
        posts ?: return@LaunchedEffect
        snapshotFlow { list.layoutInfo.run { totalItemsCount - (visibleItemsInfo.lastOrNull()?.index ?: 0) } }.collect { left -> if (left < 10) posts.next() }
    }
    var autoPages by remember(posts, feedKind) { mutableIntStateOf(0) }
    val loadedPosts = (posts?.load as? Load.Done)?.value
    val matchingCount = loadedPosts?.count(feedKind::matches) ?: -1
    LaunchedEffect(posts, feedKind, matchingCount, posts?.more) {
        if (posts != null && feedKind != FeedKind.ALL && matchingCount == 0 && posts.more && autoPages < 5) {
            autoPages++
            posts.next()
        }
    }

    followList?.let { following ->
        FollowListSheet(
            userId = user.id,
            following = following,
            state = state,
            writer = writer,
            close = { followList = null },
        )
    }

    if (writingMessage && writer.canWrite && !isOwnProfile) {
        val draft = remember(user.id) { PostDraft() }
        val sheet = rememberSheet { writingMessage = false }
        Sheet(sheet, {}, widest = 640.dp, back = { if (!draft.sending) sheet.leave() }) {
            WallMessageComposer(
                userId = user.id,
                userName = user.name,
                draft = draft,
                writer = writer,
                cancel = { if (!draft.sending) sheet.leave() },
            ) {
                sheet.leave()
                snackString(R.string.success)
                state.reloadPostsOf(user.id)
            }
        }
    }

    if (confirmingBlock && writer.canWrite && !isOwnProfile) {
        val sheet = rememberSheet { confirmingBlock = false }
        val actionWord = if (blocked) R.string.desktop_unblock_user else R.string.profile_block_user
        val messageWord = if (blocked) R.string.desktop_unblock_user_confirm else R.string.desktop_block_user_confirm
        Sheet(sheet, {}, widest = 420.dp, back = { if (!blocking) sheet.leave() }) {
            SheetTitle(text(actionWord))
            Text(text(messageWord, user.name), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            SheetButtons(actionWord, !blocking, { if (!blocking) sheet.leave() }) {
                blocking = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { writer.toggleBlock(user.id) }.getOrDefault(false)
                    }
                    blocking = false
                    if (ok) {
                        blocked = !blocked
                        sheet.leave()
                        snackString(text(if (blocked) R.string.desktop_user_blocked else R.string.desktop_user_unblocked, user.name))
                    } else {
                        snackString(text(R.string.desktop_block_failed))
                    }
                }
            }
        }
    }
}

@Composable
internal fun WallMessageComposer(
    userId: Int,
    userName: String,
    draft: PostDraft,
    writer: SocialWriter,
    cancel: () -> Unit,
    sent: () -> Unit,
) {
    var isPrivate by remember(userId) { mutableStateOf(false) }
    SheetTitle(text(R.string.composer_title_message_to, userName))
    PostEditor(
        draft = draft,
        hint = R.string.composer_hint_reply,
        write = { body -> writer.postMessage(userId, body, isPrivate = isPrivate) },
        cancel = cancel,
        extra = {
            if (!draft.sending) {
                Round(
                    icon = if (isPrivate) Icons.Lock else Icons.Unlock,
                    name = text(R.string.feed_private),
                    on = isPrivate,
                ) { isPrivate = !isPrivate }
            }
        },
        sent = sent,
    )
}

@Composable
internal fun FollowListSheet(
    userId: Int,
    following: Boolean,
    state: AppState,
    writer: SocialWriter = socialWriter(state),
    loadPage: suspend (Int) -> Batch<User>? = { page ->
        Anilist.query.userFollowPage(userId, following, page)?.let { result ->
            val people = (if (following) result.following else result.followers).orEmpty()
            Batch(people, result.pageInfo?.hasNextPage == true)
        }
    },
    close: () -> Unit,
) {
    val sheet = rememberSheet(close)
    var grid by remember { mutableStateOf(PrefManager.getVal<Int>(PrefName.FollowerLayout) == 1) }
    Sheet(sheet, {}, widest = 620.dp) {
        val pages = discussionPages(userId to following, emptyList(), User::id, loadPage)
        FollowListContent(
            following = following,
            pages = pages,
            grid = grid,
            onToggleGrid = { next ->
                grid = next
                PrefManager.setVal(PrefName.FollowerLayout, if (next) 1 else 0)
            },
            writer = writer,
            onOpenUser = { id, name ->
                sheet.leave()
                state.openProfile(id, name)
            },
            close = sheet::leave,
        )
    }
}

@Composable
internal fun FollowListContent(
    following: Boolean,
    pages: DiscussionPages<User>,
    grid: Boolean,
    onToggleGrid: (Boolean) -> Unit,
    writer: SocialWriter,
    onOpenUser: (Int, String) -> Unit,
    close: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            SheetTitle(text(if (following) R.string.following else R.string.followers))
        }
        Round(
            icon = if (grid) Icons.MangaList else Icons.Tiles,
            name = text(if (following) R.string.following else R.string.followers),
            on = grid,
        ) { onToggleGrid(!grid) }
        Round(Icons.Close, text(R.string.close), press = close)
    }
    if (pages.failed && pages.rows.isEmpty()) {
        Text(text(R.string.follow_load_failed), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    } else if (!pages.loading && pages.rows.isEmpty()) {
        Text(
            text(if (following) R.string.following_empty else R.string.followers_empty),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    } else if (grid) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth / 124.dp).toInt().coerceIn(2, 4)
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                pages.rows.chunked(columns).forEach { rowUsers ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        rowUsers.forEach { person ->
                            key(person.id) {
                                Column(
                                    Modifier.weight(1f).liftRow().card { onOpenUser(person.id, person.name.orEmpty()) },
                                    Arrangement.spacedBy(8.dp),
                                    Alignment.CenterHorizontally,
                                ) {
                                    Small(person.avatar?.medium, 56.dp, 56.dp, CircleShape)
                                    Text(
                                        person.name.orEmpty(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                        repeat(columns - rowUsers.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            pages.rows.forEach { person ->
                key(person.id) {
                    FollowUserRow(person, writer) { onOpenUser(person.id, person.name.orEmpty()) }
                }
            }
        }
    }
    DiscussionFooter(pages)
}

@Composable
private fun FollowUserRow(user: User, writer: SocialWriter, open: () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var isFollowing by remember(user.id, user.isFollowing) { mutableStateOf(user.isFollowing) }
    var toggling by remember(user.id) { mutableStateOf(false) }
    val showFollowChip = writer.canWrite && user.id != writer.viewerId && isFollowing != null && user.isFollower != null

    Box(Modifier.fillMaxWidth().clip(cardShape(14.dp))) {
        val art = user.bannerImage ?: user.avatar?.medium
        if (art != null) SoftColors(art, Modifier.matchParentSize(), 0.35f, left = 0f, sideways = true)
        Row(
            Modifier.liftRow().card(open),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Small(user.avatar?.medium, 40.dp, 40.dp, CircleShape)
            Text(
                user.name.orEmpty(),
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
            if (showFollowChip) {
                val followingNow = isFollowing == true
                val followerNow = user.isFollower == true
                val label = text(
                    when {
                        followingNow && followerNow -> R.string.mutual
                        followingNow -> R.string.unfollow
                        followerNow -> R.string.follows_you
                        else -> R.string.follow
                    },
                )
                val bg = if (followingNow) colors.secondaryContainer else colors.surfaceContainerLow
                val fg = if (followingNow) colors.onSecondaryContainer else colors.onSurface
                val border = if (followingNow) Modifier else Modifier.border(1.dp, colors.outlineVariant, controlShape)
                Box(
                    Modifier.height(32.dp).clip(controlShape).background(bg).then(border)
                        .clickable(!toggling, role = Role.Button) {
                            toggling = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching { writer.toggleFollow(user.id) }.getOrNull()
                                }
                                toggling = false
                                if (res != null) {
                                    isFollowing = res.isFollowing
                                    user.isFollowing = res.isFollowing
                                    snackString(R.string.success)
                                } else {
                                    snackString(R.string.post_failed)
                                }
                            }
                        }.padding(horizontal = 12.dp),
                    Alignment.Center,
                ) {
                    Text(label, color = fg, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Follows(
    profile: Profile,
    state: AppState,
    writer: SocialWriter,
    blocked: Boolean,
    onOpenFollows: (following: Boolean) -> Unit,
    onWriteMessage: () -> Unit,
    onBlock: () -> Unit,
) = FlowRow(Modifier.arrives(2), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
    val user = profile.user
    val browser = LocalUriHandler.current
    val isOtherUser = writer.canWrite && user.id != writer.viewerId
    profile.followers?.let {
        Capsule("%,d %s".format(it, text(R.string.followers).lowercase()), true) { onOpenFollows(false) }
    }
    profile.following?.let {
        Capsule("%,d %s".format(it, text(R.string.following).lowercase()), true) { onOpenFollows(true) }
    }
    if (isOtherUser) {
        var working by remember { mutableStateOf(false) }
        // Read again after each answer; the user object itself changes.
        key(working) {
            GlassButton({ if (!working) { working = true; state.follow(user) { working = false } } }, main = !user.isFollowing) {
                Icon(if (user.isFollowing || user.isFollowRequested == true) Icons.Check else Icons.Add, contentDescription = null, Modifier.size(18.dp))
                Text(text(when {
                    user.isFollowing && user.isFollower -> R.string.mutual
                    user.isFollowing -> R.string.following
                    user.isFollowRequested == true -> R.string.profile_follow_requested
                    user.isFollower -> R.string.profile_follow_back
                    else -> R.string.follow
                }))
            }
        }
        GlassButton(onWriteMessage) {
            Icon(Icons.Mail, contentDescription = null, Modifier.size(18.dp))
            Text(text(R.string.write_a_message))
        }
        GlassButton(onBlock) {
            Text(text(if (blocked) R.string.desktop_unblock_user else R.string.profile_block_user))
        }
    }
    GlassButton({
        windowSystem.copy(user.id.toString())
        snackString(text(R.string.copied_text, user.id.toString()))
    }) { Text(text(R.string.copy_user_id)) }
    GlassButton({
        val link = user.siteUrl?.takeIf(String::isNotBlank) ?: "https://anilist.co/user/${user.name.orEmpty()}"
        windowSystem.copy(link)
        snackString(text(R.string.copied_to_clipboard))
    }) { Text(text(R.string.share)) }
    GlassButton({ browser.openUri(user.siteUrl) }) {
        Icon(Icons.Browser, contentDescription = null, Modifier.size(18.dp))
        Text(text(R.string.view_on_anilist))
    }
}

/** From here on a page has room for a column beside its rows. */
private val WIDE = 760.dp

/** What the person signed in is watching. Of others the lists aren't asked for. */
@Composable
private fun watching(user: Query.UserProfile, state: AppState): List<Media> {
    if (user.id != Anilist.userid) return emptyList()
    val load = state.lists[Kind.ANIME]
    LaunchedEffect(user.id) { if (state.lists[Kind.ANIME] == null) state.loadList(Kind.ANIME) }
    return remember(load) { (load as? Load.Done)?.value.orEmpty().values.flatten().distinctBy { it.id }.filter { it.userStatus == "CURRENT" } }
}

/** Side by side when [wide], one below the other on a narrow window as on a phone. */
@Composable
private fun Beside(wide: Boolean, first: @Composable () -> Unit, share: Float, second: @Composable () -> Unit) {
    val place = Modifier.padding(start = pageStart, end = pageEnd)
    if (wide) Row(place, Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f)) { first() }
        Box(Modifier.weight(share)) { second() }
    } else Column(place, Arrangement.spacedBy(16.dp)) {
        first()
        second()
    }
}

@Composable
private fun Overview(profile: Profile, watching: List<Media>, state: AppState, wide: Boolean) = Column {
    val user = profile.user
    val anime = user.statistics.anime
    val manga = user.statistics.manga
    Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(16.dp)) {
        Beside(wide, {
            Numbers(text(R.string.anime), 0, listOf(
                Counted(R.string.profile_episodes) { ChartBuilder.formatInt((anime.episodesWatched * it).roundToInt()) },
                Counted(R.string.profile_days) { ChartBuilder.formatDays((anime.minutesWatched * it).roundToInt()) },
                Counted(R.string.profile_mean_score) { ChartBuilder.formatScore(anime.meanScore * it.coerceAtLeast(0.01f)) },
            ))
        }, 1f) {
            Numbers(text(R.string.manga), 2, listOf(
                Counted(R.string.profile_chapters) { ChartBuilder.formatInt((manga.chaptersRead * it).roundToInt()) },
                Counted(R.string.profile_volumes) { ChartBuilder.formatInt((manga.volumesRead * it).roundToInt()) },
                Counted(R.string.profile_mean_score) { ChartBuilder.formatScore(manga.meanScore * it.coerceAtLeast(0.01f)) },
            ))
        }
        About(user)
    }
    CoverRow(text(R.string.continue_watching), watching, "profile ${user.id} watching", state::open, ::progress)
    val posts = state.postsOf(user.id)
    LaunchedEffect(user.id) { if (state.stats[user.id] == null) state.loadStats(user.id) }
    val known = (posts.load as? Load.Done)?.value.orEmpty().take(4)
    val genres = (state.stats[user.id] as? Load.Done)?.value?.let { found ->
        remember(found) {
            val most = if (found.statistics.anime.count >= found.statistics.manga.count) MediaType.ANIME else MediaType.MANGA
            ChartBuilder.buildProfileStats(listOf(found), most, StatType.COUNT).sections.find { it.id == SectionId.GENRES }
        }
    }
    val latest: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            known.forEachIndexed { index, post -> Box(Modifier.arrives(index)) { PostCard(post, state, atWriter = true) { state.openPost(post.id, post) } } }
        }
    }
    if (known.isNotEmpty() || genres != null) Heading(text(R.string.feed))
    when {
        known.isNotEmpty() && genres != null -> Beside(wide, latest, 0.6f) { Chart(genres, state) }
        known.isNotEmpty() -> Box(Modifier.padding(start = pageStart, end = pageEnd)) { latest() }
        genres != null -> Box(Modifier.padding(start = pageStart, end = pageEnd)) { Chart(genres, state) }
    }
    Loved(profile, state)
}

@Composable
private fun About(user: Query.UserProfile) {
    val words = user.about?.let(::plainText)?.takeIf { it.isNotBlank() } ?: return
    Column(Modifier.padding(start = pageStart, end = pageEnd).fillMaxWidth().arrives(3).box(), Arrangement.spacedBy(8.dp)) {
        Text(text(R.string.profile_about), style = MaterialTheme.typography.titleMedium)
        SelectionContainer { Text(words, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** A number that counts up: [at] gives its words for a part of the way, 0 to 1. */
private class Counted(val name: Int, val at: (Float) -> String)

@Composable
private fun Numbers(heading: String, order: Int, numbers: List<Counted>) = Column(Modifier.fillMaxWidth().arrives(order).box(), Arrangement.spacedBy(12.dp)) {
    Text(heading, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth()) {
        numbers.forEachIndexed { index, number ->
            val way = growing(order + index * 2)
            Column(Modifier.weight(1f)) {
                Text(number.at(way), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                Text(text(number.name), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Loved(profile: Profile, state: AppState) {
    val user = profile.user
    val place = "profile ${user.id}"
    CoverRow(text(R.string.profile_fav_anime), profile.anime, "$place anime", state::open)
    CoverRow(text(R.string.profile_fav_manga), profile.manga, "$place manga", state::open)
    FaceRow(text(R.string.profile_fav_characters), user.favourites?.characters?.nodes.orEmpty().map {
        Character(it.id, it.name.shown, it.image.large, it.image.large, "", it.isFavourite).face(state)
    })
    FaceRow(text(R.string.profile_fav_staff), user.favourites?.staff?.nodes.orEmpty().map { Author(it.id, it.name.shown, it.image.large, null).face(state) })
    val studios = user.favourites?.studios?.nodes.orEmpty()
    if (studios.isNotEmpty()) {
        Heading(text(R.string.studios))
        FlowRow(Modifier.padding(start = pageStart, end = pageEnd), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            studios.forEach { Tag(it.name) { state.open(Studio(it.id.toString(), it.name, null, null, null)) } }
        }
    }
}

@Composable
private fun Tag(words: String, open: (() -> Unit)? = null) = Text(
    words, Modifier.clip(controlShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
        .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier).padding(horizontal = 14.dp, vertical = 7.dp),
    style = MaterialTheme.typography.labelLarge,
)

/** The Android app's numbers, side by side in as many [columns] as there is room for. */
@Composable
private fun Stats(id: Int, state: AppState, columns: Int) {
    LaunchedEffect(id) { if (state.stats[id] !is Load.Done) state.loadStats(id) }
    var kind by remember { mutableStateOf(MediaType.fromOrdinal(PrefManager.getVal(PrefName.StatsMediaType))) }
    var metric by remember { mutableStateOf(StatType.fromOrdinal(PrefManager.getVal(PrefName.StatsMetric))) }
    Column(Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp)) {
            Pills(listOf(R.string.anime, R.string.manga).map { text(it) to null }, kind.ordinal) {
                kind = MediaType.fromOrdinal(it)
                PrefManager.setVal(PrefName.StatsMediaType, it)
            }
            val time = if (kind == MediaType.ANIME) R.string.stats_metric_hours else R.string.stats_metric_chapters
            Pills(listOf(R.string.stats_metric_count, time, R.string.stats_metric_score).map { text(it) to null }, metric.ordinal) {
                metric = StatType.fromOrdinal(it)
                PrefManager.setVal(PrefName.StatsMetric, it)
            }
        }
        val load = state.stats[id]
        Box(if (load is Load.Done) Modifier else Modifier.height(320.dp)) {
            Loaded(load, { state.loadStats(id) }) { user ->
                val charts = remember(user, kind, metric) { ChartBuilder.buildProfileStats(listOf(user), kind, metric) }
                if (charts.isEmpty) return@Loaded Text(text(if (kind == MediaType.ANIME) R.string.stats_empty_anime_title else R.string.stats_empty_manga_title), style = MaterialTheme.typography.titleMedium)
                // Each card goes where the column is shortest.
                val sides = List(columns) { mutableListOf<ChartBuilder.ChartSection>() }
                val heights = IntArray(columns)
                charts.sections.forEach { section ->
                    val shortest = heights.indices.minBy { heights[it] }
                    sides[shortest] += section
                    heights[shortest] += if (section.upright) 6 else 2 + section.entries.size.coerceAtMost(section.defaultCollapsedLimit)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    sides.forEach { side -> Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) { side.forEach { Chart(it, state) } } }
                }
            }
        }
    }
}

private val ChartBuilder.ChartSection.upright get() = kind == ChartKind.SCORE_HISTOGRAM || kind == ChartKind.YEAR_TIMELINE

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chart(section: ChartBuilder.ChartSection, state: AppState) = Column(Modifier.fillMaxWidth().box(), Arrangement.spacedBy(12.dp)) {
    Text(section.title, style = MaterialTheme.typography.titleMedium)
    val most = section.entries.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: 1.0
    fun words(entry: ChartBuilder.ChartEntry) = ChartBuilder.formatCompactValue(entry.value, section.statType, section.mediaType)
    when {
        section.upright -> Upright(section.entries, most, ::words)
        section.kind == ChartKind.TAG_FLOW -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            section.entries.take(ChartBuilder.TAG_FLOW_LIMIT).forEach { Tag("${it.label}  ${words(it)}") }
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            section.entries.take(section.defaultCollapsedLimit).forEachIndexed { index, entry -> Bar(entry.label, words(entry), (entry.value / most).toFloat() * growing(index), entry.entityId?.let { id -> section.id.page(id, entry, state) }) }
        }
    }
}

/** People and studios lead to their own pages. */
private fun SectionId.page(id: Int, entry: ChartBuilder.ChartEntry, state: AppState): (() -> Unit)? = when (this) {
    SectionId.STUDIOS -> fun() = state.open(Studio(id.toString(), entry.label, null, null, null))
    SectionId.VOICE_ACTORS, SectionId.STAFF -> fun() = state.open(Author(id, entry.label, entry.imageUrl, null))
    else -> null
}

@Composable
private fun ColumnScope.Bar(name: String, value: String, part: Float, open: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Column(if (open != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = open) else Modifier, Arrangement.spacedBy(5.dp)) {
        Row {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(part.coerceIn(0.01f, 1f)).height(6.dp).background(colors.primary, CAPSULE))
        }
    }
}

/** Columns for what has an order, like years and scores. Only as many labels as can be read. */
@Composable
private fun Upright(entries: List<ChartBuilder.ChartEntry>, most: Double, words: (ChartBuilder.ChartEntry) -> String) {
    val colors = MaterialTheme.colorScheme
    val every = (entries.size + 9) / 10
    Row(Modifier.fillMaxWidth().height(150.dp), Arrangement.spacedBy(if (entries.size > 20) 2.dp else 6.dp), Alignment.Bottom) {
        entries.forEachIndexed { index, entry ->
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(4.dp, Alignment.Bottom), Alignment.CenterHorizontally) {
                if (entries.size <= 12 && entry.value > 0) Text(words(entry), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                Box(Modifier.widthIn(max = 28.dp).fillMaxWidth().height((100 * (entry.value / most) * growing(index / 2)).dp.coerceAtLeast(2.dp)).background(colors.primary, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                Box(Modifier.height(16.dp)) {
                    if (index % every == 0) Text(entry.label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                }
            }
        }
    }
}
