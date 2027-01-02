package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.currContext
import ani.dantotsu.notifications.DesktopAlerts
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Filter tabs for the desktop Notifications page, matching Android's sections plus All. */
enum class AlertKind(val label: Int, val emptyLabel: Int, val icon: ImageVector) {
    ALL(R.string.all, R.string.nothing_here, Icons.Alerts),
    USER(R.string.notif_tab_user, R.string.notif_empty_user, Icons.Person),
    MEDIA(R.string.media, R.string.notif_empty_media, Icons.Anime),
    SUBSCRIPTIONS(R.string.notif_tab_subs, R.string.notif_empty_subs, Icons.Subscriptions),
    COMMENTS(R.string.comments, R.string.notif_empty_comments, Icons.Feed),
}

@Composable
fun AlertsPage(state: AppState) {
    val hasSubs = remember(state.subscriptionsVersion) {
        SubscriptionHelper.getSubscriptions().isNotEmpty() || DesktopAlerts.readSubscriptionAlerts().isNotEmpty()
    }
    if (state.account == null && !hasSubs) return SignInPage(Tab.ALERTS, state)

    var localVersion by remember { mutableIntStateOf(0) }
    val subAlerts = remember(localVersion, state.subscriptionsVersion, state.unread) { DesktopAlerts.readSubscriptionAlerts() }
    val commentAlerts = remember(localVersion, state.unread) { DesktopAlerts.readCommentAlerts() }
    AlertsContent(
        state = state,
        anilistListing = state.alerts,
        subscriptionAlerts = subAlerts,
        commentAlerts = commentAlerts,
        onRetry = state::refresh,
        onDeleteLocal = { alert ->
            if (alert.notificationType == NotificationType.SUBSCRIPTION.value) {
                val title = alert.context?.substringBefore("\n")
                DesktopAlerts.removeSubscriptionAlert(alert.createdAt, title)
            } else {
                DesktopAlerts.removeCommentAlert(alert.commentId, alert.createdAt)
            }
            localVersion++
            state.refreshUnreadCount()
        },
    )
}

@Composable
internal fun AlertsContent(
    state: AppState,
    anilistListing: Listing<Notification>?,
    subscriptionAlerts: List<Notification>,
    commentAlerts: List<Notification>,
    initialKind: AlertKind = if (state.account != null) AlertKind.ALL else AlertKind.SUBSCRIPTIONS,
    onRetry: () -> Unit = {},
    onDeleteLocal: (Notification) -> Unit = {},
) {
    val commentsOn = remember { CommentsOptIn.isEnabled() }
    val kinds = remember(state.account != null, commentsOn) {
        buildList {
            if (state.account != null) {
                add(AlertKind.ALL)
                add(AlertKind.USER)
                add(AlertKind.MEDIA)
            }
            add(AlertKind.SUBSCRIPTIONS)
            if (state.account != null && commentsOn) add(AlertKind.COMMENTS)
        }
    }
    var chosen by remember(kinds) { mutableStateOf(initialKind.takeIf { it in kinds } ?: kinds.first()) }
    var showFilters by remember { mutableStateOf(false) }

    LaunchedEffect(chosen) { state.markAlertsSeen(chosen) }

    val unreadCounts = remember(state.unread, state.hideAlertDot, chosen) {
        if (state.hideAlertDot) emptyMap()
        else mapOf(
            AlertKind.USER to PrefManager.getVal<Int>(PrefName.UnreadUserNotifications).takeIf { it > 0 },
            AlertKind.MEDIA to PrefManager.getVal<Int>(PrefName.UnreadMediaNotifications).takeIf { it > 0 },
            AlertKind.SUBSCRIPTIONS to PrefManager.getVal<Int>(PrefName.UnreadSubscriptionNotifications).takeIf { it > 0 },
            AlertKind.COMMENTS to PrefManager.getVal<Int>(PrefName.UnreadCommentNotifications).takeIf { it > 0 },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = PAGE_TOP, bottom = 8.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text(text(R.string.nav_notifications), style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.account != null) {
                    val mutedCount = state.mutedAlertTypes.size
                    if (mutedCount > 0) {
                        Capsule(text(R.string.desktop_alerts_muted_count, mutedCount), true, icon = Icons.Filter) { showFilters = true }
                    } else {
                        Round(Icons.Filter, text(R.string.anilist_notification_filters)) { showFilters = true }
                    }
                }
                Round(Icons.Refresh, text(R.string.refresh)) { onRetry() }
            }
        }
        Box(Modifier.padding(start = pageStart - 14.dp, end = pageEnd, bottom = 8.dp)) {
            Pills(
                kinds.map { text(it.label) to unreadCounts[it] },
                kinds.indexOf(chosen).coerceAtLeast(0),
            ) { chosen = kinds[it] }
        }

        when (chosen) {
            AlertKind.SUBSCRIPTIONS -> LocalAlertGrid(subscriptionAlerts, chosen, state, onDeleteLocal)
            AlertKind.COMMENTS -> LocalAlertGrid(commentAlerts, chosen, state, onDeleteLocal)
            AlertKind.ALL, AlertKind.USER, AlertKind.MEDIA -> {
                val listing = anilistListing ?: return@Column Middle { Working() }
                Loaded(listing.load, onRetry, Modifier.weight(1f)) { loaded ->
                    val muted = state.mutedAlertTypes
                    val anilist = remember(loaded, muted, chosen) {
                        val visible = DesktopAlerts.filterMuted(loaded, muted)
                        when (chosen) {
                            AlertKind.USER -> visible.filter(DesktopAlerts::isUserNotification)
                            AlertKind.MEDIA -> visible.filter(DesktopAlerts::isMediaNotification)
                            else -> visible
                        }
                    }
                    val combined = remember(anilist, subscriptionAlerts, commentAlerts, chosen, commentsOn) {
                        if (chosen != AlertKind.ALL) anilist
                        else (anilist + subscriptionAlerts + if (commentsOn) commentAlerts else emptyList())
                            .sortedByDescending { it.createdAt }
                    }
                    if (combined.isEmpty()) {
                        EmptyAlerts(chosen)
                    } else {
                        val grid = rememberLazyStaggeredGridState()
                        LazyVerticalStaggeredGrid(
                            StaggeredGridCells.Adaptive(CARD_WIDTH),
                            Modifier.fillMaxSize(),
                            grid,
                            PaddingValues(start = pageStart, end = pageEnd, top = 4.dp, bottom = 24.dp),
                            verticalItemSpacing = 12.dp,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(combined, { _, it -> "${it.notificationType}_${it.id}_${it.createdAt}" }) { index, alert ->
                                Box(if (index < 8) Modifier.arrives(index) else Modifier) {
                                    AlertCard(alert, state, onDeleteLocal)
                                }
                            }
                        }
                        LaunchedEffect(listing, chosen) {
                            snapshotFlow { grid.layoutInfo.run { totalItemsCount - (visibleItemsInfo.lastOrNull()?.index ?: 0) } }
                                .collect { left -> if (left < 10) listing.next() }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) NotificationFiltersSheet(state) { showFilters = false }
}

@Composable
private fun LocalAlertGrid(
    items: List<Notification>,
    kind: AlertKind,
    state: AppState,
    onDeleteLocal: (Notification) -> Unit,
) {
    if (items.isEmpty()) return EmptyAlerts(kind)
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Adaptive(CARD_WIDTH),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = pageStart, end = pageEnd, top = 4.dp, bottom = 24.dp),
        verticalItemSpacing = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items, { _, it -> "${it.notificationType}_${it.id}_${it.createdAt}" }) { index, alert ->
            Box(if (index < 8) Modifier.arrives(index) else Modifier) {
                AlertCard(alert, state, onDeleteLocal)
            }
        }
    }
}

@Composable
private fun EmptyAlerts(kind: AlertKind) = Middle {
    Icon(kind.icon, contentDescription = null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        text(kind.emptyLabel),
        Modifier.padding(top = 12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleMedium,
    )
}

private fun notificationIcon(type: NotificationType?, isManga: Boolean): ImageVector = when (type) {
    NotificationType.ACTIVITY_LIKE,
    NotificationType.ACTIVITY_REPLY_LIKE,
    NotificationType.THREAD_LIKE,
    NotificationType.THREAD_COMMENT_LIKE -> Icons.Heart

    NotificationType.ACTIVITY_REPLY,
    NotificationType.THREAD_COMMENT_REPLY,
    NotificationType.COMMENT_REPLY -> Icons.Reply

    NotificationType.ACTIVITY_MESSAGE -> Icons.Mail

    NotificationType.FOLLOWING,
    NotificationType.FOLLOW_REQUEST,
    NotificationType.FOLLOW_REQUEST_ACCEPTED -> Icons.Person

    NotificationType.ACTIVITY_MENTION,
    NotificationType.THREAD_COMMENT_MENTION -> Icons.Feed

    NotificationType.AIRING,
    NotificationType.SUBSCRIPTION,
    NotificationType.THREAD_SUBSCRIBED,
    NotificationType.ACTIVITY_REPLY_SUBSCRIBED,
    NotificationType.COMMENT_WARNING,
    NotificationType.DANTOTSU_UPDATE -> Icons.BellActive

    NotificationType.RELATED_MEDIA_ADDITION -> if (isManga) Icons.Manga else Icons.PlayArrow
    NotificationType.MEDIA_DELETION -> Icons.Delete
    else -> Icons.BellNone
}

/** Opens what an alert is about and offers context actions (delete local alert, unsubscribe activity). */
@Composable
internal fun AlertCard(alert: Notification, state: AppState, onDeleteLocal: (Notification) -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val type = remember(alert.notificationType) { NotificationType.entries.find { it.value == alert.notificationType } }
    val isSubscription = type == NotificationType.SUBSCRIPTION
    val isComment = type == NotificationType.COMMENT_REPLY || type == NotificationType.COMMENT_WARNING || type == NotificationType.DANTOTSU_UPDATE
    val media = alert.media
    val alertMediaId = alert.mediaId
    val post = alert.activityId
    val threadId = alert.thread?.id
    val person = alert.user

    val open: (() -> Unit)? = when {
        isSubscription && alertMediaId != null -> fun() = state.openTitle(alertMediaId, "alert ${alert.id}")
        isComment && alertMediaId != null -> fun() = state.openTitle(alertMediaId, "alert ${alert.id}")
        media != null -> fun() = state.openTitle(media.id, "alert ${alert.id}")
        post != null -> fun() = state.openPost(post)
        threadId != null -> fun() = openLinkInBrowser("https://anilist.co/forum/thread/$threadId")
        person != null -> fun() = state.openProfile(person.id, person.name.orEmpty())
        else -> null
    }

    val artworkUrl = when {
        isSubscription -> alert.banner ?: alert.image
        media != null -> media.bannerImage ?: media.coverImage?.medium
        person != null -> person.bannerImage ?: person.avatar?.medium
        else -> null
    }
    val typeIcon = remember(type, media?.type) { notificationIcon(type, media?.type?.name == "MANGA") }
    val highlightColor = if (type == NotificationType.COMMENT_WARNING) colors.error else colors.primary

    val cardContent: @Composable () -> Unit = {
        Box(Modifier.clip(cardShape(16.dp))) {
            if (!artworkUrl.isNullOrBlank()) {
                SoftColors(artworkUrl, Modifier.matchParentSize(), 0.42f, left = 0f, sideways = true)
            }
            Row(Modifier.card(open), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                when {
                    isSubscription -> LinkedCover(
                        media = null,
                        title = alert.context?.substringBefore("\n").orEmpty(),
                        address = alert.image,
                        name = "alert ${alert.id}",
                        width = 48.dp,
                        height = 68.dp,
                    ) { alert.mediaId?.let { state.openTitle(it, "alert ${alert.id}") } }

                    media != null -> {
                        val known = (state.details[media.id] as? Load.Done)?.value
                        LinkedCover(
                            media = known,
                            title = media.title?.userPreferred.orEmpty(),
                            address = known?.cover ?: media.coverImage?.large ?: media.coverImage?.medium,
                            name = "alert ${alert.id}",
                            width = 48.dp,
                            height = 68.dp,
                        ) { state.openTitle(media.id, "alert ${alert.id}") }
                    }

                    type == NotificationType.MEDIA_DELETION -> Box(
                        Modifier.size(48.dp).clip(CircleShape).background(colors.surfaceContainerHighest),
                        Alignment.Center,
                    ) { Icon(Icons.Anime, contentDescription = null, Modifier.size(22.dp), tint = colors.onSurfaceVariant) }

                    isComment -> Box(
                        Modifier.size(48.dp).clip(CircleShape).background(colors.primaryContainer),
                        Alignment.Center,
                    ) { Icon(Icons.Feed, contentDescription = null, Modifier.size(22.dp), tint = colors.onPrimaryContainer) }

                    else -> Small(
                        person?.avatar?.medium,
                        48.dp,
                        48.dp,
                        CircleShape,
                        if (person != null) Modifier.clickable(role = Role.Button) { state.openProfile(person.id, person.name.orEmpty()) } else Modifier,
                    )
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val content = remember(alert) { ActivityItemBuilder.buildContent(checkNotNull(currContext()), alert) }
                    Text(
                        buildAnnotatedString {
                            append(content.text)
                            val start = content.highlight?.let(content.text::indexOf) ?: -1
                            if (start >= 0) {
                                addStyle(
                                    SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold),
                                    start,
                                    start + content.highlight.orEmpty().length,
                                )
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(typeIcon, contentDescription = null, Modifier.size(14.dp), tint = highlightColor)
                        Text(ActivityItemBuilder.getDateTime(alert.createdAt), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    val actions: () -> List<Triple<String, String, () -> Unit>> = {
        buildList {
            if (isSubscription || isComment) {
                add(Triple(text(R.string.delete), "trash") { onDeleteLocal(alert) })
            }
            if (type == NotificationType.ACTIVITY_REPLY_SUBSCRIBED && post != null) {
                add(Triple(text(R.string.unsubscribe), "bell.slash") {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { Anilist.mutation.toggleActivitySubscription(post, false) }.getOrDefault(false)
                        }
                        snackString(if (ok) R.string.activity_unsubscribed else R.string.activity_unsubscribe_failed)
                    }
                })
            }
        }
    }

    if (isSubscription || isComment || (type == NotificationType.ACTIVITY_REPLY_SUBSCRIBED && post != null)) {
        ActionMenu(actions, cardContent)
    } else {
        cardContent()
    }
}
