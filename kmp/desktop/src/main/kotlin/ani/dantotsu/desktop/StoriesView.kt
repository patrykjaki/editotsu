package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.desktop.player.OnDark
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaInfoFormatter
import ani.dantotsu.notifications.StoriesHelper
import ani.dantotsu.profile.User
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.shared.plainText
import ani.dantotsu.snackString
import ani.dantotsu.util.AnilistLinkParser
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STORY_DURATION_MS = 6_000L

/** State machine for the desktop Stories viewer: user/story navigation, timer pause, replies and likes. */
class StoriesViewerState(
    val users: List<User>,
    startUser: Int,
    initialWatched: Set<Int> = StoriesHelper.watchedIds(),
) {
    var userIndex by mutableIntStateOf(startUser.coerceIn(0, maxOf(0, users.lastIndex)))
        private set
    var storyIndex by mutableIntStateOf(
        StoriesHelper.firstUnreadIndex(users.getOrNull(userIndex)?.activity.orEmpty(), initialWatched),
    )
        private set
    var watched by mutableStateOf(initialWatched)
        private set
    var paused by mutableStateOf(false)
    var held by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var showReplies by mutableStateOf(false)
    var showLikes by mutableStateOf(false)
    var likeTurn by mutableIntStateOf(0)
        private set
    val likers = mutableStateMapOf<Int, Load<List<User>>>()
    val linkPreviews = mutableStateMapOf<Int, List<Media>>()

    val currentUser: User? get() = users.getOrNull(userIndex)
    val currentActivities: List<Activity> get() = currentUser?.activity.orEmpty()
    val currentStory: Activity? get() = currentActivities.getOrNull(storyIndex)
    val isPaused: Boolean get() = paused || held || showReplies || showLikes

    fun markCurrentWatched() {
        val id = currentStory?.id ?: return
        watched = StoriesHelper.markWatched(id)
    }

    fun togglePause() {
        paused = !paused
    }

    fun selectStory(index: Int) {
        val list = currentActivities
        if (list.isEmpty()) return
        storyIndex = index.coerceIn(0, list.lastIndex)
        progress = 0f
        showReplies = false
        showLikes = false
    }

    fun selectUser(index: Int): Boolean {
        val target = users.getOrNull(index) ?: return false
        if (target.activity.isEmpty()) return false
        userIndex = index
        storyIndex = StoriesHelper.firstUnreadIndex(target.activity, watched)
        progress = 0f
        showReplies = false
        showLikes = false
        return true
    }

    /** Advances within the current user, or moves to the next user with activities. False when finished. */
    fun nextStory(): Boolean {
        val list = currentActivities
        if (storyIndex + 1 < list.size) {
            storyIndex += 1
            progress = 0f
            showReplies = false
            showLikes = false
            return true
        }
        return nextUser()
    }

    /** Moves back within the current user, or to the previous user with activities. False at the start. */
    fun prevStory(): Boolean {
        if (storyIndex > 0) {
            storyIndex -= 1
            progress = 0f
            showReplies = false
            showLikes = false
            return true
        }
        return prevUser()
    }

    fun nextUser(): Boolean {
        var i = userIndex + 1
        while (i < users.size) {
            if (users[i].activity.isNotEmpty()) return selectUser(i)
            i++
        }
        return false
    }

    fun prevUser(): Boolean {
        var i = userIndex - 1
        while (i >= 0) {
            if (users[i].activity.isNotEmpty()) return selectUser(i)
            i--
        }
        return false
    }

    fun notifyLiked() {
        likeTurn++
    }

    fun handleKey(event: KeyEvent, state: AppState): Boolean {
        if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed) return false
        if (event.key == Key.Escape) {
            when {
                showReplies -> showReplies = false
                showLikes -> showLikes = false
                else -> state.closeStories()
            }
            return true
        }
        // Let typing inside the reply composer work unimpeded.
        if (showReplies) return false
        when (event.key) {
            Key.DirectionRight, Key.D -> if (!nextStory()) state.closeStories()
            Key.DirectionLeft, Key.A -> if (!prevStory()) state.closeStories()
            Key.DirectionDown -> nextUser()
            Key.DirectionUp -> prevUser()
            Key.Spacebar -> togglePause()
            Key.L -> currentStory?.let { story ->
                val wasLiked = story.isLiked == true
                state.like(story.id, "ACTIVITY") { ok ->
                    if (ok) {
                        story.likeCount = (story.likeCount ?: 0) + if (wasLiked) -1 else 1
                        story.isLiked = !wasLiked
                        notifyLiked()
                    }
                }
            }
            else -> return false
        }
        return true
    }
}

/** Segmented circular ring around a story avatar, matching Android's CircleView arc math and theme colors. */
@Composable
internal fun StoryRing(
    parts: Int,
    watchedFlags: List<Boolean>,
    isSelf: Boolean,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.5.dp,
) {
    val colors = MaterialTheme.colorScheme
    val primary = colors.primary
    val secondary = colors.secondary
    val watched = colors.outlineVariant
    Canvas(modifier) {
        val strokePx = strokeWidth.toPx()
        val diameter = size.minDimension - strokePx
        if (diameter <= 0f) return@Canvas
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val arcSize = Size(diameter, diameter)
        val style = Stroke(width = strokePx, cap = StrokeCap.Round)

        fun colorFor(index: Int, hasActivity: Boolean): Color = when {
            !hasActivity -> watched
            index < watchedFlags.size && watchedFlags[index] -> watched
            isSelf -> secondary
            else -> primary
        }

        if (parts <= 1) {
            drawArc(
                color = colorFor(0, hasActivity = parts == 1),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = style,
            )
        } else {
            val maxTotalGap = 360f * 0.30f
            val gapAngle = 12f.coerceAtMost(maxTotalGap / parts)
            val sweep = (360f - gapAngle * parts) / parts
            for (i in 0 until parts) {
                val start = i * (sweep + gapAngle) - 90f
                drawArc(
                    color = colorFor(i, hasActivity = true),
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = style,
                )
            }
        }
    }
}

/** Horizontal rail of friends' status circles for Home and Feed. */
@Composable
fun StoriesRail(
    state: AppState,
    users: List<User>? = state.stories,
    loading: Boolean = state.storiesLoading,
    watchedOverride: Set<Int>? = null,
    onCompose: (() -> Unit)? = null,
) {
    val enabled = remember(state.home, state.storiesVersion) {
        HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))
            .getOrNull(HomeLayoutDefaults.SOCIAL_FEEDS) == true
    }
    val vis = remember(users, loading, enabled) {
        StoriesHelper.visibility(if (loading && users == null) null else users.orEmpty(), enabled)
    }
    if (!vis.containerVisible) return

    var composingSheet by remember { mutableStateOf(false) }
    val compose = onCompose ?: { composingSheet = true }

    if (vis.progressVisible) {
        Row(
            Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp, bottom = 4.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            repeat(6) {
                Column(Modifier.width(74.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                    Box(Modifier.size(48.dp, 10.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)))
                }
            }
        }
        return
    }

    val list = users.orEmpty()
    val watched = watchedOverride ?: remember(state.storiesVersion) { StoriesHelper.watchedIds() }
    Box(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
        ArrowRow(68.dp) {
            itemsIndexed(list, key = { _, u -> u.id }) { index, user ->
                StoryCircle(
                    user = user,
                    isSelf = user.id == Anilist.userid,
                    watched = watched,
                    onClick = {
                        when {
                            user.activity.isNotEmpty() -> state.openStories(list, index)
                            user.id == Anilist.userid -> compose()
                            else -> snackString(R.string.no_activity)
                        }
                    },
                    onProfile = { state.openProfile(user.id, user.name) },
                    onCompose = compose,
                )
            }
        }
    }

    if (composingSheet) StatusComposerSheet(state) { composingSheet = false }
}

@Composable
private fun StoryCircle(
    user: User,
    isSelf: Boolean,
    watched: Set<Int>,
    onClick: () -> Unit,
    onProfile: () -> Unit,
    onCompose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val mouse = remember { MutableInteractionSource() }
    val flags = remember(user.activity, watched) { user.activity.map { it.id in watched } }
    val label = if (isSelf) text(R.string.your_story) else user.name
    val actions: () -> List<Triple<String, String, () -> Unit>> = {
        buildList {
            if (user.activity.isNotEmpty()) add(Triple(label, "sparkles", onClick))
            if (isSelf) add(Triple(text(R.string.composer_title_new_status), "plus.circle", onCompose))
            add(Triple(text(R.string.profile), "person.crop.circle", onProfile))
        }
    }
    ActionMenu(actions) {
        Column(
            Modifier.width(76.dp).lifts(mouse)
                .clip(cardShape(12.dp))
                .clickable(mouse, indication = null, role = Role.Button, onClick = onClick)
                .padding(vertical = 4.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(66.dp), Alignment.Center) {
                StoryRing(user.activity.size, flags, isSelf, Modifier.fillMaxSize())
                if (user.pfp != null) {
                    Small(user.pfp, 56.dp, 56.dp, CircleShape)
                } else {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(colors.surfaceContainerHighest), Alignment.Center) {
                        Icon(Icons.Person, contentDescription = null, Modifier.size(26.dp), tint = colors.onSurfaceVariant)
                    }
                }
                if (isSelf && user.activity.isEmpty()) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(22.dp)
                            .clip(CircleShape).background(colors.primary)
                            .border(2.dp, colors.surface, CircleShape),
                        Alignment.Center,
                    ) {
                        Icon(Icons.Plus, text(R.string.composer_title_new_status), Modifier.size(13.dp), tint = colors.onPrimary)
                    }
                }
            }
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (user.activity.isNotEmpty() && flags.all { it }) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatusComposerSheet(state: AppState, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val draft = remember { PostDraft() }
    Sheet(sheet, {}, widest = 560.dp) {
        SheetTitle(text(R.string.composer_title_new_status))
        PostEditor(draft, R.string.composer_hint_status, { Anilist.mutation.postActivity(it) }) {
            state.loadStories(forceRefresh = true)
            state.loadFeed()
            sheet.leave()
        }
    }
}

/** Full-window desktop Stories viewer: left friend rail on wide windows, centered desktop stage, optional replies/likes drawer. */
@Composable
fun StoryViewerOverlay(
    state: AppState,
    viewer: StoriesViewerState,
    liveTimer: Boolean = true,
) {
    val story = viewer.currentStory
    val user = viewer.currentUser
    if (story == null || user == null) {
        LaunchedEffect(Unit) { state.closeStories() }
        return
    }

    val focused = LocalWindowInfo.current.isWindowFocused

    LaunchedEffect(story.id) {
        viewer.markCurrentWatched()
        val raw = story.text ?: story.message
        if (!raw.isNullOrBlank() && story.id !in viewer.linkPreviews) {
            val links = AnilistLinkParser.extractAnilistLinks(raw)
            val ids = links.map { it.id }.distinct()
            if (ids.isNotEmpty()) {
                val found = withContext(Dispatchers.IO) {
                    runCatching { Anilist.query.getMediaList(ids).orEmpty() }.getOrDefault(emptyList())
                }
                viewer.linkPreviews[story.id] = found
            }
        }
    }

    LaunchedEffect(story.id, viewer.showReplies) {
        if (viewer.showReplies && state.replies[story.id] == null) {
            state.loadPost(Opened.Post(story.id, story))
        }
    }

    LaunchedEffect(story.id, viewer.showLikes) {
        if (viewer.showLikes && viewer.likers[story.id] == null) {
            viewer.likers[story.id] = Load.Loading
            val fetched = try {
                withContext(Dispatchers.IO) { ActivityItemBuilder.likers(story) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            viewer.likers[story.id] = if (fetched != null) Load.Done(fetched) else Load.Failed(text(R.string.failed_to_load))
        }
    }

    if (liveTimer) {
        LaunchedEffect(viewer.userIndex, viewer.storyIndex) {
            var elapsed = (viewer.progress * STORY_DURATION_MS).toLong()
            var lastFrame = withFrameMillis { it }
            while (elapsed < STORY_DURATION_MS) {
                val now = withFrameMillis { it }
                val dt = (now - lastFrame).coerceIn(0L, 120L)
                lastFrame = now
                if (!viewer.isPaused && focused) {
                    elapsed += dt
                    viewer.progress = (elapsed.toFloat() / STORY_DURATION_MS).coerceIn(0f, 1f)
                }
            }
            if (!viewer.nextStory()) state.closeStories()
        }
    }

    val backdropArt = story.media?.bannerImage ?: story.media?.coverImage?.large ?: user.banner ?: user.pfp
    OnDark(state) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
                .clickable(remember { MutableInteractionSource() }, indication = null) { state.closeStories() },
        ) {
            if (!backdropArt.isNullOrBlank()) {
                SoftColors(backdropArt, Modifier.matchParentSize(), 0.55f, left = 0.25f)
            }
            val wide = maxWidth >= 900.dp
            val sideDrawerOpen = viewer.showReplies || viewer.showLikes

            Row(
                Modifier.fillMaxSize().padding(if (wide) 24.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (wide && viewer.users.size > 1) {
                    FriendStoryRail(viewer, Modifier.width(228.dp).fillMaxHeight())
                }

                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (this@BoxWithConstraints.maxWidth >= 600.dp) {
                            Round(Icons.Back, text(R.string.previous)) {
                                if (!viewer.prevStory()) state.closeStories()
                            }
                        }
                        StoryStageCard(
                            state = state,
                            viewer = viewer,
                            user = user,
                            story = story,
                            wideStage = wide,
                            modifier = Modifier.weight(1f, fill = false).widthIn(max = if (story.typename == "ListActivity") 720.dp else 640.dp),
                        )
                        if (this@BoxWithConstraints.maxWidth >= 600.dp) {
                            Box(Modifier.rotate(180f)) {
                                Round(Icons.Back, text(R.string.next)) {
                                    if (!viewer.nextStory()) state.closeStories()
                                }
                            }
                        }
                    }
                }

                if (wide && sideDrawerOpen) {
                    StorySideDrawer(state, viewer, story, Modifier.width(340.dp).fillMaxHeight())
                }
            }

            if (!wide && sideDrawerOpen) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            viewer.showReplies = false
                            viewer.showLikes = false
                        }
                        .padding(16.dp),
                    Alignment.Center,
                ) {
                    StorySideDrawer(state, viewer, story, Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 560.dp))
                }
            }
        }
    }
}

@Composable
private fun FriendStoryRail(viewer: StoriesViewerState, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clip(cardShape(20.dp))
            .background(colors.surfaceContainerLow.copy(alpha = 0.88f))
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.35f), cardShape(20.dp))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text(R.string.feed), Modifier.padding(horizontal = 6.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(viewer.users, key = { _, u -> u.id }) { index, person ->
                val active = index == viewer.userIndex
                val flags = person.activity.map { it.id in viewer.watched }
                val unreadCount = flags.count { !it }
                Row(
                    Modifier.fillMaxWidth()
                        .clip(cardShape(12.dp))
                        .background(if (active) colors.primary.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable(person.activity.isNotEmpty(), role = Role.Tab) { viewer.selectUser(index) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    Arrangement.spacedBy(10.dp),
                    Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp), Alignment.Center) {
                        StoryRing(person.activity.size, flags, person.id == Anilist.userid, Modifier.fillMaxSize(), strokeWidth = 2.dp)
                        if (person.pfp != null) Small(person.pfp, 32.dp, 32.dp, CircleShape)
                        else Box(Modifier.size(32.dp).clip(CircleShape).background(colors.surfaceContainerHighest), Alignment.Center) {
                            Icon(Icons.Person, contentDescription = null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (person.id == Anilist.userid) text(R.string.your_story) else person.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (person.activity.isNotEmpty()) {
                            Text(
                                "${person.activity.size}",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    if (unreadCount > 0) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryStageCard(
    state: AppState,
    viewer: StoriesViewerState,
    user: User,
    story: Activity,
    wideStage: Boolean,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = cardShape(22.dp)
    val activities = viewer.currentActivities

    Column(
        modifier.fillMaxWidth()
            .heightIn(min = 380.dp, max = 680.dp)
            .clip(shape)
            .background(colors.surfaceContainerLow.copy(alpha = 0.94f))
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), shape)
            // Consumes backdrop clicks and lets pressing & holding pause playback.
            .pointerInput(viewer) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    viewer.held = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        viewer.held = false
                    }
                }
            }
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Clickable segmented progress bar
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            activities.forEachIndexed { idx, _ ->
                val fill = when {
                    idx < viewer.storyIndex -> 1f
                    idx == viewer.storyIndex -> viewer.progress.coerceIn(0f, 1f)
                    else -> 0f
                }
                Box(
                    Modifier.weight(1f).height(12.dp)
                        .clickable(role = Role.Button) { viewer.selectStory(idx) },
                    Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(3.5.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.22f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fill).clip(CAPSULE).background(colors.primary))
                    }
                }
            }
        }

        // Author header + controls
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(CAPSULE)
                    .clickable(role = Role.Button) {
                        state.closeStories()
                        state.openProfile(user.id, user.name)
                    }
                    .padding(end = 8.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                val avatar = story.user?.avatar?.large ?: story.user?.avatar?.medium ?: user.pfp
                if (avatar != null) Small(avatar, 38.dp, 38.dp, CircleShape)
                else Box(Modifier.size(38.dp).clip(CircleShape).background(colors.surfaceContainerHighest), Alignment.Center) {
                    Icon(Icons.Person, contentDescription = null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
                Column {
                    Text(
                        story.user?.name ?: user.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        ActivityItemBuilder.getDateTime(story.createdAt),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            AnimatedVisibility(viewer.isPaused, enter = fadeIn(fading()), exit = fadeOut(fading())) {
                Text(
                    text(R.string.desktop_stories_paused),
                    Modifier.clip(CAPSULE).background(colors.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 4.dp),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Round(if (viewer.paused) Icons.PlayArrow else Icons.Pause, text(if (viewer.paused) R.string.theme_play else R.string.theme_pause), on = viewer.paused) {
                viewer.togglePause()
            }
            Round(Icons.Close, text(R.string.close)) { state.closeStories() }
        }

        // Story body
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            if (story.typename == "ListActivity" && story.media != null) {
                ListStoryBody(state, story, wideStage)
            } else {
                TextStoryBody(state, story, viewer.linkPreviews[story.id].orEmpty())
            }
        }

        // Footer actions
        StoryFooter(state, viewer, story)
    }
}

@Composable
private fun ListStoryBody(state: AppState, story: Activity, wideStage: Boolean) {
    val colors = MaterialTheme.colorScheme
    val media = story.media ?: return
    val bannerUrl = media.bannerImage ?: media.coverImage?.extraLarge ?: media.coverImage?.large
    val coverUrl = media.coverImage?.extraLarge ?: media.coverImage?.large ?: media.coverImage?.medium
    val statusLine = remember(story.status, story.progress) {
        ActivityItemBuilder.formatListActivityStatus(story.status, story.progress)
    }
    val openTitle = {
        state.closeStories()
        state.openTitle(media.id, "story ${story.id}")
    }

    Box(
        Modifier.fillMaxSize().clip(cardShape(16.dp)).background(colors.surfaceContainer),
        Alignment.Center,
    ) {
        if (!bannerUrl.isNullOrBlank()) {
            AsyncImage(
                picture(bannerUrl, 960, 540),
                contentDescription = null,
                Modifier.matchParentSize().fadesDown(0f to 0.55f, 0.7f to 0.25f, 1f to 0.05f),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(listOf(colors.surfaceContainer.copy(alpha = 0.85f), colors.surfaceContainer.copy(alpha = 0.55f))),
                ),
            )
        }
        if (wideStage) {
            Row(
                Modifier.fillMaxWidth().padding(28.dp),
                Arrangement.spacedBy(24.dp),
                Alignment.CenterVertically,
            ) {
                AsyncImage(
                    picture(coverUrl, 460, 657),
                    contentDescription = media.title?.userPreferred,
                    Modifier.width(168.dp).aspectRatio(COVER_RATIO).clip(cardShape(14.dp))
                        .background(colors.surfaceContainerHighest)
                        .clickable(role = Role.Button, onClick = openTitle),
                    contentScale = ContentScale.Crop,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (statusLine.isNotEmpty()) {
                        Text(
                            statusLine,
                            Modifier.clip(CAPSULE).background(colors.primaryContainer).padding(horizontal = 12.dp, vertical = 5.dp),
                            color = colors.onPrimaryContainer,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        media.title?.userPreferred.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Capsule(text(R.string.theme_versions_open), true, colors.primary, colors.onPrimary, onClick = openTitle)
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterHorizontally,
            ) {
                AsyncImage(
                    picture(coverUrl, 460, 657),
                    contentDescription = media.title?.userPreferred,
                    Modifier.width(132.dp).aspectRatio(COVER_RATIO).clip(cardShape(14.dp))
                        .background(colors.surfaceContainerHighest)
                        .clickable(role = Role.Button, onClick = openTitle),
                    contentScale = ContentScale.Crop,
                )
                if (statusLine.isNotEmpty()) {
                    Text(
                        statusLine,
                        Modifier.clip(CAPSULE).background(colors.primaryContainer).padding(horizontal = 12.dp, vertical = 4.dp),
                        color = colors.onPrimaryContainer,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    media.title?.userPreferred.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Capsule(text(R.string.theme_versions_open), true, colors.primary, colors.onPrimary, onClick = openTitle)
            }
        }
    }
}

@Composable
private fun TextStoryBody(state: AppState, story: Activity, previews: List<Media>) {
    val raw = (story.text ?: story.message).orEmpty()
    val cleaned = remember(raw, previews) {
        if (previews.isNotEmpty()) {
            val titles = previews.associate { it.id to it.userPreferredName }
            plainText(AnilistLinkParser.replaceAnilistUrlsInHtml(raw, titles))
        } else {
            plainText(AnilistLinkParser.removeAnilistUrlsFromHtml(raw))
        }
    }
    Column(
        Modifier.fillMaxSize()
            .clip(cardShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (cleaned.isNotBlank()) {
            CommentText(cleaned)
        }
        previews.forEach { media ->
            StoryLinkPreviewCard(media) {
                state.closeStories()
                state.open(media, "story link ${media.id}")
            }
        }
    }
}

@Composable
private fun StoryLinkPreviewCard(media: Media, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(cardShape(14.dp))
            .background(colors.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = open)
            .padding(10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Small(media.cover, 48.dp, 68.dp, RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(media.userPreferredName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                media.format?.let(::words),
                media.status?.let(::words),
                MediaInfoFormatter.formatSeason(media.anime?.season, media.anime?.seasonYear ?: media.startDate?.year),
                media.meanScore?.let { "$it%" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(meta, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StoryFooter(state: AppState, viewer: StoriesViewerState, story: Activity) {
    val colors = MaterialTheme.colorScheme
    viewer.likeTurn // recompose on keyboard like
    var liked by remember(story.id, viewer.likeTurn) { mutableStateOf(story.isLiked == true) }
    var sendingLike by remember(story.id) { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Row(
            Modifier.clip(CAPSULE).background(colors.surfaceContainerHigh)
                .clickable(!sendingLike, role = Role.Checkbox) {
                    sendingLike = true
                    val wasLiked = liked
                    state.like(story.id, "ACTIVITY") { ok ->
                        if (ok) {
                            story.likeCount = (story.likeCount ?: 0) + if (wasLiked) -1 else 1
                            story.isLiked = !wasLiked
                            liked = !wasLiked
                            viewer.notifyLiked()
                        }
                        sendingLike = false
                    }
                }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            HeartIcon(liked, colors.onSurfaceVariant)
            Text("${story.likeCount ?: 0}", style = MaterialTheme.typography.labelLarge)
        }

        if ((story.likeCount ?: 0) > 0) {
            Capsule(text(R.string.liked_by), true) {
                viewer.showLikes = !viewer.showLikes
                if (viewer.showLikes) viewer.showReplies = false
            }
        }

        Row(
            Modifier.clip(CAPSULE)
                .background(if (viewer.showReplies) colors.primary.copy(alpha = 0.24f) else colors.surfaceContainerHigh)
                .clickable(role = Role.Button) {
                    viewer.showReplies = !viewer.showReplies
                    if (viewer.showReplies) viewer.showLikes = false
                }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Feed, text(R.string.replies), Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            Text("${story.replyCount}", style = MaterialTheme.typography.labelLarge)
        }

        Capsule(text(R.string.desktop_open_thread), true) {
            state.closeStories()
            state.openPost(story.id, story)
        }

        Spacer(Modifier.weight(1f))
        Text(
            "${viewer.storyIndex + 1} / ${viewer.currentActivities.size}",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun StorySideDrawer(
    state: AppState,
    viewer: StoriesViewerState,
    story: Activity,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = cardShape(20.dp)
    val draft = remember(story.id) { PostDraft() }
    Column(
        modifier.clip(shape)
            .background(colors.surfaceContainerLow.copy(alpha = 0.96f))
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), shape)
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(
                text(if (viewer.showReplies) R.string.replies else R.string.liked_by),
                style = MaterialTheme.typography.titleMedium,
            )
            Round(Icons.Close, text(R.string.close)) {
                viewer.showReplies = false
                viewer.showLikes = false
            }
        }
        if (viewer.showReplies) {
            if (state.account != null && story.isLocked != true) {
                PostEditor(draft, R.string.composer_hint_reply, { Anilist.mutation.postReply(story.id, it) }) {
                    state.loadPost(Opened.Post(story.id))
                }
            }
            Loaded(state.replies[story.id], { state.loadPost(Opened.Post(story.id, story)) }, Modifier.weight(1f), place = { InPanel(it) }) { (_, answers) ->
                if (answers.isEmpty()) {
                    InPanel { Text(text(R.string.no_replies_yet), color = colors.onSurfaceVariant) }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(answers, key = { it.id }) { reply ->
                            Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                    Small(reply.user?.avatar?.medium, 26.dp, 26.dp, CircleShape)
                                    Text(reply.user?.name.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(ActivityItemBuilder.getDateTime(reply.createdAt), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(plainText(reply.text), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        } else {
            Loaded(viewer.likers[story.id], { viewer.likers.remove(story.id); viewer.showLikes = true }, Modifier.weight(1f), place = { InPanel(it) }) { people ->
                if (people.isEmpty()) {
                    InPanel { Text(text(R.string.liked_by_empty), color = colors.onSurfaceVariant) }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(people, key = { it.id }) { person ->
                            Row(
                                Modifier.fillMaxWidth().clip(cardShape(10.dp))
                                    .clickable(role = Role.Button) {
                                        state.closeStories()
                                        state.openProfile(person.id, person.name)
                                    }
                                    .padding(8.dp),
                                Arrangement.spacedBy(10.dp),
                                Alignment.CenterVertically,
                            ) {
                                Small(person.pfp, 32.dp, 32.dp, CircleShape)
                                Text(person.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
