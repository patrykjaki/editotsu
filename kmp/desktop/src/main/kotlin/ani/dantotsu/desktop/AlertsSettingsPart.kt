package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.discord.rpc.DesktopDiscordPresence
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.notifications.AlertIntervals
import ani.dantotsu.notifications.DesktopAlerts
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full Notifications & Subscriptions settings matching Android's NotificationsScreen for desktop. */
@Composable
internal fun NotificationsPart(state: AppState) {
    val context = checkNotNull(currContext())
    val signedIn = state.account != null
    var showSubscriptions by remember { mutableStateOf(false) }
    var showImportLists by remember { mutableStateOf(false) }
    var showImportStatuses by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }

    val subIntervalLabels = remember { AlertIntervals.labels(context, AlertIntervals.subscriptions) }
    val anilistIntervalLabels = remember { AlertIntervals.labels(context, AlertIntervals.anilist) }
    val commentIntervalLabels = remember { AlertIntervals.labels(context, AlertIntervals.comments) }

    var subInterval by remember { mutableIntStateOf(PrefManager.getVal<Int>(PrefName.SubscriptionNotificationInterval).coerceIn(0, AlertIntervals.subscriptions.lastIndex)) }
    var anilistInterval by remember { mutableIntStateOf(PrefManager.getVal<Int>(PrefName.AnilistNotificationInterval).coerceIn(0, AlertIntervals.anilist.lastIndex)) }
    var commentInterval by remember { mutableIntStateOf(PrefManager.getVal<Int>(PrefName.CommentNotificationInterval).coerceIn(0, AlertIntervals.comments.lastIndex)) }

    val subCount = remember(state.subscriptionsVersion) { SubscriptionHelper.getSubscriptions().size }
    val mutedCount = state.mutedAlertTypes.size

    NotificationChoice(state)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RowsHeading(text(R.string.subscriptions))
        Group {
            Line(text(R.string.subscriptions_checking_time), Icons.BellNone) {
                Picker(subIntervalLabels, subInterval) { index ->
                    subInterval = index
                    PrefManager.setVal(PrefName.SubscriptionNotificationInterval, index)
                    state.rescheduleAlerts()
                }
            }
            Divider()
            Line(text(R.string.view_subscriptions), Icons.Subscriptions) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (subCount > 0) {
                        Text("$subCount", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                    Capsule(text(R.string.view_subscriptions), true) { showSubscriptions = true }
                }
            }
            if (signedIn) {
                Divider()
                Line(text(R.string.import_anilist_lists_to_subscriptions), Icons.PlaylistAdd) {
                    Capsule(text(R.string.import_action), true) { showImportLists = true }
                }
                Divider()
                SettingSubtitleLine(
                    title = text(R.string.import_anilist_statuses_to_subscriptions),
                    subtitle = text(R.string.import_anilist_statuses_to_subscriptions_desc),
                    icon = Icons.PlaylistAdd,
                ) {
                    Capsule(text(R.string.import_action), true) { showImportStatuses = true }
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RowsHeading(text(R.string.settings_section_anilist_comments))
        Group {
            if (signedIn) {
                Line(text(R.string.anilist_notification_filters), Icons.Anilist) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (mutedCount > 0) {
                            Text(text(R.string.desktop_alerts_muted_count, mutedCount), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                        }
                        Capsule(text(R.string.filter), true) { showFilters = true }
                    }
                }
                Divider()
            }
            Line(text(R.string.hide_notification_dot), Icons.BellActive) {
                Toggle(state.hideAlertDot, state::changeHideAlertDot)
            }
            if (signedIn) {
                Divider()
                Line(text(R.string.anilist_notifications_interval), Icons.BellNone) {
                    Picker(anilistIntervalLabels, anilistInterval) { index ->
                        anilistInterval = index
                        PrefManager.setVal(PrefName.AnilistNotificationInterval, index)
                        state.rescheduleAlerts()
                    }
                }
                Divider()
                Line(text(R.string.comment_notifications_interval), Icons.BellNone) {
                    Picker(commentIntervalLabels, commentInterval) { index ->
                        commentInterval = index
                        PrefManager.setVal(PrefName.CommentNotificationInterval, index)
                        state.rescheduleAlerts()
                    }
                }
            }
        }
    }

    if (showSubscriptions) SubscriptionsSheet(state) { showSubscriptions = false }
    if (showImportLists) ImportListsSheet(state) { showImportLists = false }
    if (showImportStatuses) ImportStatusesSheet(state) { showImportStatuses = false }
    if (showFilters) NotificationFiltersSheet(state) { showFilters = false }
}

/** Discord local IPC presence toggle in Account settings (no user token, works signed out). */
@Composable
internal fun DiscordPresenceSettings() {
    var enabled by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.DiscordRichPresenceEnabled)) }
    var hideAdult by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.DiscordRPCDisableAdultMedia)) }
    Group {
        SettingSubtitleLine(
            title = text(R.string.discord_rich_presence),
            subtitle = text(R.string.discord_rich_presence_desc),
            icon = Icons.Discord,
        ) {
            Toggle(enabled) { on ->
                enabled = on
                PrefManager.setVal(PrefName.DiscordRichPresenceEnabled, on)
                if (!on) DesktopDiscordPresence.teardown()
            }
        }
        if (enabled && Anilist.adult) {
            Divider()
            Line(text(R.string.desktop_discord_hide_adult), Icons.Nsfw) {
                Toggle(hideAdult) { on ->
                    hideAdult = on
                    PrefManager.setVal(PrefName.DiscordRPCDisableAdultMedia, on)
                }
            }
        }
    }
}

@Composable
private fun SettingSubtitleLine(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    control: @Composable () -> Unit,
) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    SystemIcon(icon, Modifier.padding(end = 4.dp), MaterialTheme.colorScheme.primary)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
    control()
}

/** Sheet to inspect, filter by source, and remove individual or all subscriptions. */
@Composable
internal fun SubscriptionsSheet(state: AppState, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val colors = MaterialTheme.colorScheme
    var version by remember { mutableIntStateOf(state.subscriptionsVersion) }
    val all = remember(version) { SubscriptionHelper.getSubscriptions().values.sortedBy { it.name.lowercase() } }
    val grouped = remember(all) {
        all.groupBy { DesktopAlerts.sourceNameOf(it).ifBlank { text(R.string.other) } }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    var filterSource by remember { mutableStateOf<String?>(null) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    var confirmRemoveSource by remember { mutableStateOf<String?>(null) }

    val visibleGroups = remember(grouped, filterSource) {
        val active = filterSource?.takeIf { it in grouped }
        if (active == null) grouped else mapOf(active to grouped.getValue(active))
    }

    Sheet(sheet, {}, widest = 560.dp) {
        val removeTarget = confirmRemoveSource
        if (removeTarget != null) {
            SheetTitle(text(R.string.remove_all_subscriptions), text(R.string.remove_all_subscriptions_desc, removeTarget))
            SheetButtons(R.string.ok, true, { confirmRemoveSource = null }) {
                grouped[removeTarget].orEmpty().forEach { SubscriptionHelper.deleteSubscription(it.id, false) }
                confirmRemoveSource = null
                state.subscriptionsChanged()
                version = state.subscriptionsVersion
            }
            return@Sheet
        }

        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text(R.string.subscriptions), style = MaterialTheme.typography.titleLarge)
            if (grouped.size > 1) {
                val options = listOf(text(R.string.all)) + grouped.keys.toList()
                val selected = filterSource?.let { grouped.keys.indexOf(it).takeIf { i -> i >= 0 }?.plus(1) } ?: 0
                Picker(options, selected) { index ->
                    filterSource = if (index == 0) null else options[index]
                }
            }
        }

        if (grouped.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterHorizontally,
            ) {
                Icon(Icons.BellNone, contentDescription = null, Modifier.size(36.dp), tint = colors.onSurfaceVariant)
                Text(text(R.string.subscriptions_empty), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                visibleGroups.forEach { (sourceName, items) ->
                    val isOpen = expanded[sourceName] ?: (visibleGroups.size == 1)
                    Group {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) { expanded[sourceName] = !isOpen }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            Arrangement.spacedBy(10.dp),
                            Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Down, contentDescription = null, Modifier.size(20.dp).rotate(if (isOpen) 0f else -90f), tint = colors.onSurfaceVariant)
                            Text(sourceName, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${items.size}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                            Round(Icons.Delete, text(R.string.remove_all_subscriptions)) { confirmRemoveSource = sourceName }
                        }
                        AnimatedVisibility(isOpen) {
                            Column {
                                items.forEach { sub ->
                                    Divider()
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clickable(role = Role.Button) {
                                                sheet.leave()
                                                state.openTitle(sub.id, "sub ${sub.id}")
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        Arrangement.spacedBy(12.dp),
                                        Alignment.CenterVertically,
                                    ) {
                                        Small(sub.image, 36.dp, 50.dp, RoundedCornerShape(6.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(sub.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(text(if (sub.isAnime) R.string.anime else R.string.manga), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                        }
                                        Round(Icons.Delete, text(R.string.delete)) {
                                            SubscriptionHelper.deleteSubscription(sub.id, true)
                                            state.subscriptionsChanged()
                                            version = state.subscriptionsVersion
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SheetButtons(R.string.close, true, null, sheet::leave)
    }
}

/** Multi-select sheet to mute specific AniList notification kinds. */
@Composable
internal fun NotificationFiltersSheet(state: AppState, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val types = remember { DesktopAlerts.anilistFilterableTypes }
    var muted by remember { mutableStateOf(PrefManager.getVal<Set<String>>(PrefName.AnilistFilteredTypes)) }

    Sheet(sheet, {}, widest = 540.dp) {
        SheetTitle(text(R.string.anilist_notification_filters))
        Options(types, { it.value in muted }, first = types.size) { type ->
            val isMuted = type.value in muted
            Mark(type.toFormattedString(), wanted = false, unwanted = isMuted) {
                muted = if (isMuted) muted - type.value else muted + type.value
                PrefManager.setVal(PrefName.AnilistFilteredTypes, muted)
                state.alertFiltersChanged()
            }
        }
        SheetButtons(R.string.genre_tag_done, true, null, sheet::leave)
    }
}

/** Multi-select sheet to import AniList custom/standard lists into subscriptions. */
@Composable
internal fun ImportListsSheet(
    state: AppState,
    loader: (suspend () -> Map<String, List<Media>>)? = null,
    close: () -> Unit,
) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    var load by remember { mutableStateOf<Load<Map<String, List<Media>>>>(Load.Loading) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var importing by remember { mutableStateOf(false) }

    fun fetch() {
        load = Load.Loading
        scope.launch {
            load = try {
                val lists = withContext(Dispatchers.IO) {
                    if (loader != null) return@withContext loader()
                    val userId = Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
                        ?: error(text(R.string.login_to_anilist_first))
                    val out = linkedMapOf<String, List<Media>>()
                    fun add(prefix: String, source: Map<String, ArrayList<Media>>) {
                        source.forEach { (name, media) ->
                            if (name != "All" && name != "Favourites" && media.isNotEmpty()) {
                                out["$prefix • $name"] = media
                            }
                        }
                    }
                    add(text(R.string.anime), Anilist.query.getMediaLists(true, userId))
                    add(text(R.string.manga), Anilist.query.getMediaLists(false, userId))
                    out
                }
                Load.Done(lists)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed(e.message ?: text(R.string.failed_to_load))
            }
        }
    }

    LaunchedEffect(Unit) { fetch() }

    Sheet(sheet, {}, widest = 520.dp) {
        SheetTitle(text(R.string.select_lists_to_import))
        Loaded(load, ::fetch, place = { InPanel(it) }) { lists ->
            if (lists.isEmpty()) {
                Text(text(R.string.no_lists_available_to_import), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val keys = lists.keys.toList()
                Options(keys, { it in selected }, first = keys.size) { name ->
                    Mark(name, name in selected, unwanted = false) {
                        selected = if (name in selected) selected - name else selected + name
                    }
                }
            }
        }
        val ready = load is Load.Done && selected.isNotEmpty() && !importing
        SheetButtons(R.string.import_action, ready, sheet::leave) {
            val lists = (load as? Load.Done)?.value ?: return@SheetButtons
            importing = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    val existing = SubscriptionHelper.getSubscriptions().keys.toMutableSet()
                    var count = 0
                    selected.forEach { key ->
                        lists[key].orEmpty().forEach { media ->
                            if (existing.add(media.id)) {
                                count++
                                SubscriptionHelper.saveSubscription(media, true)
                            }
                        }
                    }
                    count
                }
                state.subscriptionsChanged()
                snackString(text(R.string.imported_subscriptions_count, added))
                importing = false
                sheet.leave()
            }
        }
    }
}

/** Multi-select sheet to import titles matching chosen AniList anime/manga statuses into subscriptions. */
@Composable
internal fun ImportStatusesSheet(
    state: AppState,
    loader: (suspend () -> Pair<List<Media>, List<Media>>)? = null,
    close: () -> Unit,
) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    var load by remember { mutableStateOf<Load<Pair<List<Media>, List<Media>>>>(Load.Loading) }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    var importing by remember { mutableStateOf(false) }

    val statusKeys = remember { texts(R.array.status) }
    val animeLabels = remember { texts(R.array.status_anime) }
    val mangaLabels = remember { texts(R.array.status_manga) }
    val choices = remember {
        val count = minOf(statusKeys.size, animeLabels.size, mangaLabels.size)
        buildList {
            repeat(count) { i ->
                add(Triple("${text(R.string.anime)} • ${animeLabels[i]}", true, statusKeys[i]))
                add(Triple("${text(R.string.manga)} • ${mangaLabels[i]}", false, statusKeys[i]))
            }
        }
    }

    fun fetch() {
        load = Load.Loading
        scope.launch {
            load = try {
                val pair = withContext(Dispatchers.IO) {
                    if (loader != null) return@withContext loader()
                    val userId = Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
                        ?: error(text(R.string.login_to_anilist_first))
                    val animeAll = Anilist.query.getMediaLists(true, userId)["All"].orEmpty()
                    val mangaAll = Anilist.query.getMediaLists(false, userId)["All"].orEmpty()
                    animeAll to mangaAll
                }
                Load.Done(pair)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed(e.message ?: text(R.string.failed_to_load))
            }
        }
    }

    LaunchedEffect(Unit) { fetch() }

    Sheet(sheet, {}, widest = 520.dp) {
        SheetTitle(text(R.string.select_statuses_to_import), text(R.string.import_anilist_statuses_to_subscriptions_desc))
        Loaded(load, ::fetch, place = { InPanel(it) }) { (animeAll, mangaAll) ->
            if (animeAll.isEmpty() && mangaAll.isEmpty()) {
                Text(text(R.string.no_lists_available_to_import), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Options(choices.indices.toList(), { it in selected }, first = choices.size) { idx ->
                    Mark(choices[idx].first, idx in selected, unwanted = false) {
                        selected = if (idx in selected) selected - idx else selected + idx
                    }
                }
            }
        }
        val ready = load is Load.Done && selected.isNotEmpty() && !importing
        SheetButtons(R.string.import_action, ready, sheet::leave) {
            val (animeAll, mangaAll) = (load as? Load.Done)?.value ?: return@SheetButtons
            importing = true
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    val animeStatuses = selected.mapNotNull { choices[it].takeIf { c -> c.second }?.third }.toSet()
                    val mangaStatuses = selected.mapNotNull { choices[it].takeIf { c -> !c.second }?.third }.toSet()
                    val existing = SubscriptionHelper.getSubscriptions().keys.toMutableSet()
                    var count = 0
                    fun importFrom(list: List<Media>, statuses: Set<String>) {
                        list.forEach { media ->
                            if (media.userStatus != null && media.userStatus in statuses && existing.add(media.id)) {
                                count++
                                SubscriptionHelper.saveSubscription(media, true)
                            }
                        }
                    }
                    importFrom(animeAll, animeStatuses)
                    importFrom(mangaAll, mangaStatuses)
                    count
                }
                state.subscriptionsChanged()
                snackString(text(R.string.imported_subscriptions_count, added))
                importing = false
                sheet.leave()
            }
        }
    }
}
