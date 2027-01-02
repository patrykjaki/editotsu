package ani.dantotsu.desktop

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mal.MalListSync
import ani.dantotsu.connections.mal.MalListSync.Side
import ani.dantotsu.connections.mal.MalListSync.What
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val LIST_SYNC = "list_sync"

/** The Android app's tracking settings: MAL sync switches and the six player/reader progress switches. */
object TrackingHere : SettingsScreen("tracking", R.string.settings_tracking, R.drawable.ic_round_person_24, R.string.settings_tracking_desc) {
    override val activity get() = Activity::class.java

    private val bothSignedIn = { !Anilist.token.isNullOrBlank() && !MAL.token.isNullOrBlank() }
    private val trackingActive = {
        PendingProgressRules.tracksProgress(
            PrefManager.getVal(PrefName.RescueMode),
            !MAL.token.isNullOrBlank(),
            !Anilist.token.isNullOrBlank() || Anilist.userid != null,
        )
    }

    override fun sections() = listOf(
        Section(R.string.settings_section_accounts, listOf(
            switchRow(
                PrefName.MalFollowsAniList, R.string.mal_follows_anilist, R.string.mal_follows_anilist_desc,
                R.drawable.ic_myanimelist, visible = bothSignedIn,
            ),
            actionRow(
                LIST_SYNC, R.string.list_sync, R.string.list_sync_desc, R.drawable.ic_round_sync_24,
                visible = bothSignedIn, onClick = { _, _ -> },
            ),
        )),
        Section(
            R.string.settings_section_progress,
            progressRows(
                PrefName.AskIndividualPlayer, R.string.ask_update_progress_anime, R.string.ask_update_progress_info_ep,
                PrefName.ChapterZeroPlayer, R.string.ask_update_progress_episode_zero,
                PrefName.UpdateForHPlayer, R.string.ask_update_progress_hentai,
            ) + progressRows(
                PrefName.AskIndividualReader, R.string.ask_update_progress_manga, R.string.ask_update_progress_info_chap,
                PrefName.ChapterZeroReader, R.string.ask_update_progress_chapter_zero,
                PrefName.UpdateForHReader, R.string.ask_update_progress_doujin,
            ),
        ),
    )

    private fun progressRows(
        ask: PrefName, askName: Int, askDesc: Int, zero: PrefName, zeroName: Int, adult: PrefName, adultName: Int,
    ) = listOf(
        switchRow(ask, askName, askDesc, R.drawable.ic_round_sync_24, visible = trackingActive, refresh = true),
        switchRow(
            zero, zeroName, R.string.ask_update_progress_info_zero, R.drawable.ic_round_sync_24,
            visible = trackingActive, enabled = { !PrefManager.getVal<Boolean>(ask) },
        ),
        switchRow(
            adult, adultName, icon = R.drawable.ic_round_nsfw_24, visible = trackingActive,
            onChange = { _, on -> if (on) snackString(R.string.very_bold) },
        ),
    )
}

/** Shown when the saved AniList token has expired or AniList rejected it with 401. */
@Composable
internal fun ExpiredTokenBanner(
    onReconnect: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = cardShape(14.dp)
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(colors.errorContainer)
            .border(1.dp, colors.error.copy(alpha = 0.35f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Info, contentDescription = null, Modifier.size(20.dp), tint = colors.onErrorContainer)
        Text(
            text(R.string.anilist_token_expired),
            Modifier.weight(1f),
            color = colors.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Capsule(text(R.string.anilist_reconnect_now), true, colors.error, colors.onError, onClick = onReconnect)
        if (onDismiss != null) Round(Icons.Close, text(R.string.close), press = onDismiss)
    }
}

/** Settings > Account: AniList and MyAnimeList cards, sync controls, and progress update switches. */
@Composable
internal fun TrackingPart(state: AppState) {
    val colors = MaterialTheme.colorScheme
    val browser = LocalUriHandler.current
    var showHelp by remember { mutableStateOf(false) }
    var confirmLogoutAnilist by remember { mutableStateOf(false) }
    var confirmLogoutMal by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.account != null && state.tokenExpired) {
            ExpiredTokenBanner(onReconnect = state::signIn)
        }

        Group {
            AnilistAccountCard(
                state = state,
                onOpenProfile = { name -> browser.openUri(text(R.string.anilist_link, name)) },
                onLogout = { confirmLogoutAnilist = true },
            )
            Divider()
            MalAccountCard(
                state = state,
                onOpenProfile = { name -> browser.openUri(text(R.string.myanilist_link, name)) },
                onHelp = { showHelp = true },
                onLogout = { confirmLogoutMal = true },
            )
        }

        key(state.account != null, state.malAccount != null, state.rescueMode) {
            SettingRows(TrackingHere)
        }
    }

    if (showHelp) AccountHelpSheet { showHelp = false }
    if (confirmLogoutAnilist) ConfirmAccountLogoutSheet(
        onConfirm = { confirmLogoutAnilist = false; state.signOut() },
        onDismiss = { confirmLogoutAnilist = false },
    )
    if (confirmLogoutMal) ConfirmAccountLogoutSheet(
        onConfirm = { confirmLogoutMal = false; state.signOutMal() },
        onDismiss = { confirmLogoutMal = false },
    )
}

@Composable
private fun AnilistAccountCard(
    state: AppState,
    onOpenProfile: (String) -> Unit,
    onLogout: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val account = state.account
    if (account == null) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Anilist, text(R.string.anilist), Modifier.size(24.dp), tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(text(R.string.anilist), style = MaterialTheme.typography.titleMedium)
            }
            Capsule(text(R.string.account_login), true, colors.primary, colors.onPrimary) { state.signIn() }
        }
        return
    }

    Box(Modifier.fillMaxWidth()) {
        account.banner?.takeIf { it.isNotBlank() }?.let { banner ->
            AsyncImage(picture(banner, 960, 260), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = 0.78f)))
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            Arrangement.spacedBy(14.dp),
            Alignment.CenterVertically,
        ) {
            Icon(Icons.Anilist, text(R.string.anilist), Modifier.size(24.dp), tint = colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(account.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val days = state.anilistExpiryDays
                if (days != null) {
                    val expired = days <= 0L
                    Text(
                        if (expired) text(R.string.anilist_reconnect_now) else text(R.string.anilist_reconnect_in, days),
                        Modifier.clip(controlShape).clickable(role = Role.Button) { state.signIn() }.padding(vertical = 2.dp),
                        color = if (expired) colors.error else colors.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    Text(text(R.string.anilist), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Round(Icons.Logout, text(R.string.logout), press = onLogout)
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(colors.surfaceContainerHighest)
                    .clickable(role = Role.Button) { if (account.name.isNotBlank()) onOpenProfile(account.name) },
                Alignment.Center,
            ) {
                if (account.picture != null) {
                    AsyncImage(picture(account.picture, 128, 128), account.name, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.Person, account.name, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun MalAccountCard(
    state: AppState,
    onOpenProfile: (String) -> Unit,
    onHelp: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val mal = state.malAccount
    val anilistSignedIn = state.account != null
    val loginAvailable = MAL.isLoginAvailable()
    val dimmed = mal == null && (!anilistSignedIn || !loginAvailable)

    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Mal, text(R.string.myanimelist), Modifier.size(24.dp).alpha(if (dimmed) 0.5f else 1f), tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                mal?.name?.ifBlank { null } ?: text(R.string.myanimelist),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
                mal != null -> text(R.string.myanimelist)
                !anilistSignedIn -> text(R.string.login_to_anilist_first)
                !loginAvailable -> text(R.string.mal_login_unavailable)
                else -> null
            }
            if (subtitle != null) {
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Round(Icons.Info, text(R.string.account_help), press = onHelp)
        when {
            mal != null -> {
                Round(Icons.Logout, text(R.string.logout), press = onLogout)
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(colors.surfaceContainerHighest)
                        .clickable(role = Role.Button) { if (mal.name.isNotBlank()) onOpenProfile(mal.name) },
                    Alignment.Center,
                ) {
                    if (!mal.picture.isNullOrBlank()) {
                        AsyncImage(picture(mal.picture, 128, 128), mal.name, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Person, mal.name, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
            anilistSignedIn && loginAvailable -> {
                Capsule(text(R.string.account_login), true, colors.primary, colors.onPrimary) { state.signInMal() }
            }
        }
    }
}

@Composable
private fun ConfirmAccountLogoutSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberSheet(onDismiss)
    Sheet(sheet, {}, widest = 420.dp) {
        SheetTitle(text(R.string.logout))
        Text(text(R.string.logout_confirm), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        SheetButtons(R.string.logout, true, sheet::leave, onConfirm)
    }
}

@Composable
private fun AccountHelpSheet(close: () -> Unit) {
    val sheet = rememberSheet(close)
    val raw = text(R.string.full_account_help)
    Sheet(sheet, {}, widest = 480.dp) {
        SheetTitle(text(R.string.account_help))
        Text(styledHelp(raw), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        SheetButtons(R.string.close, true, null, sheet::leave)
    }
}

/** Renders the lightweight __bold__ and _italic_ markers used in R.string.full_account_help. */
private fun styledHelp(raw: String) = buildAnnotatedString {
    var i = 0
    while (i < raw.length) {
        when {
            raw.startsWith("__", i) -> {
                val end = raw.indexOf("__", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(raw.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(raw[i++])
                }
            }
            raw[i] == '_' -> {
                val end = raw.indexOf('_', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(raw.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(raw[i++])
                }
            }
            else -> append(raw[i++])
        }
    }
}

private enum class SyncFilter { ALL, ANIME, MANGA, MISSING, CHANGED }

/**
 * Two-way list sync sheet (AniList <-> MyAnimeList), matching Android's ListSyncSheet:
 * direction swap, daily background sync toggle, filter chips, collapsible Missing / Out of sync
 * sections, per-entry checkboxes + tri-state select-all, and pinned Apply / Retry action.
 */
@Composable
internal fun ListSyncSheet(
    state: AppState,
    close: () -> Unit,
    loadChanges: suspend (Side) -> List<MalListSync.Change>? = { side ->
        val anime = MalListSync.load(true, side)
        val manga = MalListSync.load(false, side)
        if (anime == null || manga == null) null else anime + manga
    },
    writeChange: suspend (MalListSync.Change, Side) -> Boolean = { change, side ->
        MalListSync.write(change, side)
    },
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var main by remember { mutableStateOf(if (PrefManager.getVal<Int>(PrefName.ListSyncMain) == 1) Side.MAL else Side.ANILIST) }
    val other = if (main == Side.MAL) Side.ANILIST else Side.MAL
    var autoSync by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.ListSyncAuto)) }
    var changes by remember { mutableStateOf<List<MalListSync.Change>>(emptyList()) }
    val skipped = remember { mutableStateListOf<MalListSync.Change>() }
    val collapsed = remember { mutableStateListOf<String>() }
    var activeFilter by remember { mutableStateOf(SyncFilter.ALL) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var retrying by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf(text(R.string.list_sync_comparing)) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun sideName(side: Side) = text(if (side == Side.MAL) R.string.myanimelist else R.string.anilist)

    fun visibleChanges(): List<MalListSync.Change> = when (activeFilter) {
        SyncFilter.ALL -> changes
        SyncFilter.ANIME -> changes.filter { it.isAnime }
        SyncFilter.MANGA -> changes.filter { !it.isAnime }
        SyncFilter.MISSING -> changes.filter { it.target == null }
        SyncFilter.CHANGED -> changes.filter { it.target != null }
    }

    val selected = changes.filterNot { it in skipped }

    fun compare(side: Side) {
        job?.cancel()
        retrying = false
        loading = true
        loadFailed = false
        activeFilter = SyncFilter.ALL
        collapsed.clear()
        changes = emptyList()
        skipped.clear()
        statusText = text(R.string.list_sync_comparing)
        val targetSide = if (side == Side.MAL) Side.ANILIST else Side.MAL
        job = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadChanges(side)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            loading = false
            if (loaded == null) {
                loadFailed = true
                statusText = text(R.string.list_sync_read_failed)
                return@launch
            }
            changes = loaded
            skipped.clear()
            statusText = if (loaded.isEmpty()) {
                text(R.string.list_sync_same, sideName(targetSide), sideName(side))
            } else {
                text(R.string.list_sync_selected, loaded.size, loaded.size)
            }
        }
    }

    fun applySync() {
        val side = main
        val targetSide = other
        val todo = selected
        if (todo.isEmpty() || writing) return
        writing = true
        job = scope.launch {
            val failed = ArrayList<MalListSync.Change>()
            todo.forEachIndexed { index, change ->
                statusText = text(R.string.list_sync_progress, index + 1, todo.size)
                val ok = withContext(Dispatchers.IO) {
                    try {
                        writeChange(change, side)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                if (!ok) failed += change
            }
            writing = false
            activeFilter = SyncFilter.ALL
            collapsed.clear()
            changes = failed
            skipped.clear()
            if (failed.isEmpty()) {
                retrying = false
                statusText = text(R.string.list_sync_done, todo.size, sideName(targetSide))
            } else {
                retrying = true
                statusText = text(R.string.list_sync_done_failed, todo.size - failed.size, failed.size)
            }
            if (todo.size > failed.size) state.reloadHome()
        }
    }

    LaunchedEffect(Unit) { compare(main) }

    val sheet = rememberSheet {
        job?.cancel()
        close()
    }

    Sheet(
        sheet,
        header = {},
        widest = 620.dp,
        // Never dismiss mid-write so the user sees progress and any failed entries to retry.
        back = { if (!writing) sheet.leave() },
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text(R.string.list_sync), style = MaterialTheme.typography.titleLarge)
            if (!writing) Round(Icons.Close, text(R.string.close), press = sheet::leave)
        }

        Column(
            Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Group {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Text(sideName(main), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("→", color = colors.primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            sideName(other),
                            Modifier.weight(1f),
                            color = colors.primary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Round(Icons.Swap, text(R.string.list_sync_swap)) {
                            if (writing) return@Round
                            val next = other
                            main = next
                            PrefManager.setVal(PrefName.ListSyncMain, if (next == Side.MAL) 1 else 0)
                            compare(next)
                        }
                    }
                    Text(
                        text(R.string.list_sync_explain, sideName(other), sideName(main)),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Divider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(text(R.string.list_sync_auto), style = MaterialTheme.typography.bodyLarge)
                        Text(text(R.string.list_sync_auto_desc), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Toggle(autoSync) { on ->
                        autoSync = on
                        PrefManager.setVal(PrefName.ListSyncAuto, on)
                        state.updateDailyListSync(on)
                    }
                }
            }

            if (!loading && !writing && changes.isNotEmpty()) {
                val animeCount = changes.count { it.isAnime }
                val mangaCount = changes.size - animeCount
                val missingCount = changes.count { it.target == null }
                val changedCount = changes.size - missingCount
                val options = buildList {
                    add(SyncFilter.ALL to (text(R.string.all) to changes.size))
                    if (animeCount > 0 && mangaCount > 0) {
                        add(SyncFilter.ANIME to (text(R.string.anime) to animeCount))
                        add(SyncFilter.MANGA to (text(R.string.manga) to mangaCount))
                    }
                    if (missingCount > 0 && changedCount > 0) {
                        add(SyncFilter.MISSING to (text(R.string.list_sync_filter_missing) to missingCount))
                        add(SyncFilter.CHANGED to (text(R.string.list_sync_group_changed) to changedCount))
                    }
                }
                if (options.size > 1) {
                    val chosenIndex = options.indexOfFirst { it.first == activeFilter }.coerceAtLeast(0)
                    Pills(options.map { it.second }, chosenIndex) { idx ->
                        activeFilter = options[idx].first
                    }
                }
            }

            val visible = visibleChanges()
            val visibleSelected = visible.count { it !in skipped }
            val shownStatus = if (!loading && !writing && !retrying && changes.isNotEmpty()) {
                text(R.string.list_sync_selected, selected.size, changes.size)
            } else {
                statusText
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Text(shownStatus, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (!loading && !writing && changes.isNotEmpty()) {
                    val allSelected = visible.isNotEmpty() && visibleSelected == visible.size
                    val someSelected = visibleSelected in 1 until visible.size
                    SyncCheckBox(
                        checked = allSelected,
                        indeterminate = someSelected,
                        label = text(R.string.list_sync_select_all),
                    ) {
                        if (allSelected) {
                            visible.forEach { if (it !in skipped) skipped += it }
                        } else {
                            skipped.removeAll(visible.toSet())
                        }
                    }
                }
            }

            when {
                loading -> InPanel { Working(48.dp) }
                loadFailed -> InPanel {
                    Capsule(text(R.string.retry), true, colors.primary, colors.onPrimary) { compare(main) }
                }
                changes.isNotEmpty() -> {
                    val missing = visible.filter { it.target == null }
                    val different = visible.filter { it.target != null }
                    if (missing.isNotEmpty()) {
                        SyncChangeSection(
                            title = text(R.string.list_sync_group_missing, sideName(other)),
                            items = missing,
                            collapsed = "missing" in collapsed,
                            writing = writing,
                            isChecked = { it !in skipped },
                            onToggleCollapse = { if (!collapsed.remove("missing")) collapsed += "missing" },
                            onToggleItem = { c -> if (!skipped.remove(c)) skipped += c },
                        )
                    }
                    if (different.isNotEmpty()) {
                        SyncChangeSection(
                            title = text(R.string.list_sync_group_changed),
                            items = different,
                            collapsed = "changed" in collapsed,
                            writing = writing,
                            isChecked = { it !in skipped },
                            onToggleCollapse = { if (!collapsed.remove("changed")) collapsed += "changed" },
                            onToggleItem = { c -> if (!skipped.remove(c)) skipped += c },
                        )
                    }
                }
            }
        }

        if (!loading && changes.isNotEmpty()) {
            val count = selected.size
            val buttonLabel = when {
                count == 0 -> text(R.string.list_sync_nothing_selected)
                retrying -> text(R.string.list_sync_retry)
                else -> text(R.string.list_sync_update, sideName(other))
            }
            val enabled = count > 0 && !writing
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                Capsule(
                    words = buttonLabel,
                    enabled = enabled,
                    back = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.08f),
                    front = if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = 0.38f),
                    onClick = ::applySync,
                )
            }
        }
    }
}

@Composable
private fun SyncChangeSection(
    title: String,
    items: List<MalListSync.Change>,
    collapsed: Boolean,
    writing: Boolean,
    isChecked: (MalListSync.Change) -> Boolean,
    onToggleCollapse: () -> Unit,
    onToggleItem: (MalListSync.Change) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val chevron by animateFloatAsState(if (collapsed) -90f else 0f, fading())
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(controlShape).clickable(role = Role.Button, onClick = onToggleCollapse).padding(horizontal = 4.dp, vertical = 6.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Text(title, color = colors.primary, style = MaterialTheme.typography.titleSmall)
            Text("${items.size}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Down, contentDescription = null, Modifier.size(20.dp).rotate(chevron), tint = colors.onSurfaceVariant)
        }
        if (!collapsed) Group {
            items.forEachIndexed { index, change ->
                if (index > 0) Divider()
                val checked = isChecked(change)
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(enabled = !writing, role = Role.Checkbox) { onToggleItem(change) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Small(change.main.cover ?: change.target?.cover, 40.dp, 56.dp, cardShape(8.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(change.main.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(syncDetail(change), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    SyncCheckBox(checked = checked, indeterminate = false, label = change.main.title, enabled = !writing) {
                        onToggleItem(change)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncCheckBox(
    checked: Boolean,
    indeterminate: Boolean,
    label: String,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(32.dp).clip(CircleShape)
            .semantics { contentDescription = label }
            .toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() },
        Alignment.Center,
    ) {
        when {
            checked -> Icon(Icons.Check, null, Modifier.size(22.dp), tint = colors.primary)
            indeterminate -> Box(
                Modifier.size(18.dp).clip(CircleShape).background(colors.primary),
                Alignment.Center,
            ) {
                Box(Modifier.width(9.dp).height(2.dp).background(colors.onPrimary, controlShape))
            }
            else -> Box(Modifier.size(18.dp).border(1.5.dp, colors.outline, CircleShape))
        }
    }
}

private fun syncStatus(status: String, isAnime: Boolean) = text(
    when (status) {
        "CURRENT" -> if (isAnime) R.string.list_sync_watching else R.string.list_sync_reading
        "PLANNING" -> R.string.list_sync_planning
        "COMPLETED" -> R.string.list_sync_completed
        "PAUSED" -> R.string.list_sync_paused
        "DROPPED" -> R.string.list_sync_dropped
        else -> if (isAnime) R.string.list_sync_rewatching else R.string.list_sync_rereading
    },
)

internal fun syncDetail(change: MalListSync.Change): String {
    if (change.target == null) {
        val st = syncStatus(change.main.status, change.isAnime)
        return if (change.main.score > 0) text(R.string.list_sync_missing_scored, st, change.progress, change.main.score)
        else text(R.string.list_sync_missing, st, change.progress)
    }
    return change.fields.joinToString(" · ") { f ->
        val (from, to) = if (f.what == What.STATUS) syncStatus(f.from, change.isAnime) to syncStatus(f.to, change.isAnime)
        else f.from to f.to
        val label = text(
            when (f.what) {
                What.STATUS -> R.string.list_sync_field_status
                What.PROGRESS -> R.string.list_sync_field_progress
                What.SCORE -> R.string.list_sync_field_score
                What.START -> R.string.list_sync_field_start
                What.END -> R.string.list_sync_field_end
            },
        )
        text(R.string.list_sync_field, label, from, to)
    }
}

/** Bounded daily sync runner matching Android's ListSyncWorker.Run (at most 60 writes, 200 tries, 3 fails in a row). */
internal data class DailySyncResult(val written: Int, val stoppedEarly: Boolean)

internal suspend fun <T> runDailyListSync(
    changes: List<T>,
    maxWrites: Int = 60,
    maxTries: Int = 200,
    maxFailedInARow: Int = 3,
    send: suspend (T) -> MalListSync.Outcome,
): DailySyncResult {
    var written = 0
    var tried = 0
    var failedInARow = 0
    for (change in changes) {
        if (written >= maxWrites || tried >= maxTries) return DailySyncResult(written, stoppedEarly = false)
        tried++
        when (send(change)) {
            MalListSync.Outcome.WRITTEN -> {
                written++
                failedInARow = 0
            }
            MalListSync.Outcome.NOT_THERE -> failedInARow = 0
            MalListSync.Outcome.FAILED -> if (++failedInARow >= maxFailedInARow) {
                return DailySyncResult(written, stoppedEarly = true)
            }
        }
    }
    return DailySyncResult(written, stoppedEarly = false)
}
