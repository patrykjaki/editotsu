package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.animethemes.FavouriteTheme
import ani.dantotsu.animethemes.RadioShow
import ani.dantotsu.animethemes.ThemeDownloadNames
import ani.dantotsu.animethemes.ThemeFavouriteList
import ani.dantotsu.animethemes.ThemeFavourites
import ani.dantotsu.animethemes.ThemeFileKind
import ani.dantotsu.animethemes.ThemeKinds
import ani.dantotsu.animethemes.ThemeRadio
import ani.dantotsu.animethemes.ThemeRadioSession
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.desktop.player.Bar
import ani.dantotsu.desktop.player.Phase
import ani.dantotsu.desktop.player.PlayPause
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Songs page: favourite openings/endings with All/Openings/Endings filter and completed-show radio shuffle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongsPage(state: AppState) {
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    val songs = state.songPlayer
    val favouritesState by ThemeFavourites.flow.collectAsState()
    val favourites = favouritesState.orEmpty()
    val library by state.downloads.library.collectAsState()

    var kinds by remember { mutableStateOf(ThemeKinds.fromInt(PrefManager.getVal(PrefName.AnimeThemesRadioKinds))) }
    var status by remember { mutableStateOf<String?>(null) }
    var radioLoading by remember { mutableStateOf(false) }
    var radioJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { radioJob?.cancel() } }

    val visible = remember(favourites, kinds) { ThemeRadio.filterFavourites(favourites, kinds) }
    val opCount = remember(favourites) { ThemeRadio.filterFavourites(favourites, ThemeKinds.OPENINGS).size }
    val edCount = remember(favourites) { ThemeRadio.filterFavourites(favourites, ThemeKinds.ENDINGS).size }
    val savedBytes = remember(library.saved) { library.saved.filter { it.info.kind == Medium.Song }.sumOf { it.bytes } }

    fun chooseKind(next: ThemeKinds) {
        if (next == kinds) return
        kinds = next
        PrefManager.setVal(PrefName.AnimeThemesRadioKinds, next.value)
        radioJob?.cancel()
        radioLoading = false
        status = null
    }

    fun emptyMessage(): String = when {
        favourites.isEmpty() -> text(R.string.themes_no_favourites)
        kinds == ThemeKinds.OPENINGS -> text(R.string.themes_no_favourite_openings)
        kinds == ThemeKinds.ENDINGS -> text(R.string.themes_no_favourite_endings)
        else -> text(R.string.themes_no_favourites)
    }

    fun playFavourites(shuffle: Boolean) {
        ThemeRadioSession.stop()
        val queue = ThemeRadio.favouritesQueue(favourites, kinds, shuffle, Random(System.nanoTime()))
        if (queue.isEmpty()) {
            status = emptyMessage()
            radioLoading = false
            return
        }
        status = null
        songs.start(queue, 0, title = text(R.string.themes_favourites))
    }

    fun shuffleCompleted() {
        if (state.offlineMode) {
            status = text(R.string.anime_themes_offline)
            radioLoading = false
            return
        }
        val cachedLists = (state.lists[Kind.ANIME] as? Load.Done)?.value
        val userId = Anilist.userid
        if (cachedLists == null && (Anilist.token == null || userId == null)) {
            status = text(R.string.themes_login_needed)
            radioLoading = false
            return
        }
        radioJob?.cancel()
        status = text(R.string.themes_finding)
        radioLoading = true
        radioJob = scope.launch {
            val lists = cachedLists ?: runCatching {
                withContext(Dispatchers.IO) { Anilist.query.getMediaListsOrNull(anime = true, userId = userId!!) }
            }.getOrNull()
            if (lists == null) {
                radioLoading = false
                status = text(R.string.themes_list_failed)
                return@launch
            }
            val allShows = lists["All"] ?: lists.values.flatten().distinctBy { it.id }
            val shows = allShows
                .filter { it.userStatus == "COMPLETED" }
                .map { RadioShow(it.id, it.idMAL, it.userPreferredName, it.cover) }
            if (shows.isEmpty()) {
                radioLoading = false
                status = text(R.string.themes_no_completed)
                return@launch
            }
            ThemeRadioSession.start(shows, kinds, currentThemePrefs())
            val first = withContext(Dispatchers.IO) { ThemeRadioSession.next() }
            radioLoading = false
            if (first == null) {
                status = text(R.string.themes_none_found)
                return@launch
            }
            status = null
            songs.startRadio(first)
        }
    }

    fun downloadAll(kind: ThemeFileKind) {
        if (visible.isEmpty()) {
            status = emptyMessage()
            return
        }
        val tracks = visible.map { it.track }
        visible.forEach { fav ->
            val t = fav.track
            if (ThemeDownloadNames.url(t, kind) != null && library.song(t, kind) == null) {
                state.downloads.song(fav.mediaId, fav.animeTitle, t.coverUrl, t, kind)
            }
        }
        val missing = ThemeDownloadNames.missingFiles(tracks, kind)
        if (missing > 0) snackString(text(R.string.themes_download_all_no_audio, missing, tracks.size))
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val contentWidth = maxWidth - pageStart - pageEnd
        val columns = if (contentWidth >= 820.dp) 2 else 1
        LazyColumn(
            Modifier.fillMaxSize().tells(rememberHold(list)) { it.y },
            list,
            contentPadding = PaddingValues(bottom = if (songs.active) 104.dp else 32.dp),
        ) {
            item("header") {
                Row(
                    Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = PAGE_TOP),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Text(text(R.string.nav_themes), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Round(Icons.Episodes, text(R.string.video), !songs.audioOnly) { songs.setAudioOnly(false) }
                    Round(Icons.Sound, text(R.string.theme_audio_only), songs.audioOnly) { songs.setAudioOnly(true) }
                    Round(Icons.Filter, text(R.string.theme_video_settings)) { state.openSettings(Part.PLAYER) }
                }
            }
            item("controls") {
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val kindOptions = listOf(
                        text(R.string.themes_kind_both) to favourites.size,
                        text(R.string.theme_section_openings) to opCount,
                        text(R.string.theme_section_endings) to edCount,
                    )
                    val kindEntries = listOf(ThemeKinds.BOTH, ThemeKinds.OPENINGS, ThemeKinds.ENDINGS)
                    Pills(kindOptions, kindEntries.indexOf(kinds)) { chooseKind(kindEntries[it]) }
                    GlassButton(onClick = { shuffleCompleted() }, main = true) {
                        Icon(Icons.Shuffle, null, Modifier.size(18.dp))
                        Text(text(R.string.themes_shuffle_completed), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
            if (status != null || radioLoading) {
                item("status") {
                    Row(
                        Modifier.padding(start = pageStart, end = pageEnd, top = 12.dp)
                            .clip(cardShape(14.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        Arrangement.spacedBy(10.dp),
                        Alignment.CenterVertically,
                    ) {
                        if (radioLoading) Working(20.dp)
                        Text(status.orEmpty(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item("favourites-header") {
                Row(
                    Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 24.dp, bottom = 10.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${text(R.string.themes_favourites)} (${visible.size})",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (savedBytes > 0L) {
                            Text(
                                text(R.string.themes_saved_size, formatStorageSize(savedBytes)),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (visible.isNotEmpty()) {
                        Round(Icons.AnimeList, text(R.string.themes_play_favourites)) { playFavourites(false) }
                        Round(Icons.Shuffle, text(R.string.themes_shuffle_favourites)) { playFavourites(true) }
                        Choices(
                            listOf(text(R.string.themes_download_audio), text(R.string.themes_download_video)),
                            -1,
                            { idx -> downloadAll(if (idx == 0) ThemeFileKind.AUDIO else ThemeFileKind.VIDEO) },
                        ) { open ->
                            Round(Icons.Download, text(R.string.themes_download_all), press = open)
                        }
                    }
                }
            }
            if (visible.isEmpty()) {
                item("empty") {
                    val filteredOut = favourites.isNotEmpty()
                    InPanel {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(colors.surfaceContainerHigh),
                            Alignment.Center,
                        ) {
                            Icon(Icons.HeartOutline, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text(
                                when {
                                    !filteredOut -> R.string.themes_no_favourites_title
                                    kinds == ThemeKinds.OPENINGS -> R.string.themes_no_favourite_openings
                                    kinds == ThemeKinds.ENDINGS -> R.string.themes_no_favourite_endings
                                    else -> R.string.themes_no_favourites_title
                                },
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text(if (filteredOut) R.string.themes_no_favourites_filtered_body else R.string.themes_no_favourites_body),
                            Modifier.widthIn(max = 420.dp),
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (filteredOut) {
                            Spacer(Modifier.height(12.dp))
                            Capsule(text(R.string.themes_show_all), true, colors.primaryContainer, colors.onPrimaryContainer) {
                                chooseKind(ThemeKinds.BOTH)
                            }
                        }
                    }
                }
            } else if (columns == 1) {
                itemsIndexed(visible, { _, fav -> "fav-${fav.track.themeId}" }) { idx, fav ->
                    FavouriteRow(
                        fav = fav,
                        state = state,
                        library = library,
                        shape = groupedRowShape(idx == 0, idx == visible.lastIndex),
                        modifier = Modifier.padding(start = pageStart, end = pageEnd, bottom = 2.dp),
                        onPlay = {
                            ThemeRadioSession.stop()
                            val queue = ThemeRadio.favouritesQueue(favourites, kinds, false, Random.Default)
                            val at = queue.indexOfFirst { it.themeId == fav.track.themeId }.coerceAtLeast(0)
                            songs.playOrToggle(queue, at, title = text(R.string.themes_favourites))
                        },
                    )
                }
            } else {
                val rows = visible.chunked(columns)
                itemsIndexed(rows, { _, pair -> "fav-row-${pair.first().track.themeId}" }) { _, pair ->
                    Row(
                        Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, bottom = 10.dp),
                        Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { fav ->
                            FavouriteRow(
                                fav = fav,
                                state = state,
                                library = library,
                                shape = cardShape(16.dp),
                                modifier = Modifier.weight(1f),
                                onPlay = {
                                    ThemeRadioSession.stop()
                                    val queue = ThemeRadio.favouritesQueue(favourites, kinds, false, Random.Default)
                                    val at = queue.indexOfFirst { it.themeId == fav.track.themeId }.coerceAtLeast(0)
                                    songs.playOrToggle(queue, at, title = text(R.string.themes_favourites))
                                },
                            )
                        }
                        repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun groupedRowShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 16.dp else 3.dp
    val bottom = if (last) 16.dp else 3.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
private fun FavouriteRow(
    fav: FavouriteTheme,
    state: AppState,
    library: Library,
    shape: RoundedCornerShape,
    modifier: Modifier,
    onPlay: () -> Unit,
) {
    val track = fav.track
    val songs = state.songPlayer
    val active = songs.matches(track)
    val colors = MaterialTheme.colorScheme
    val canOpen = fav.mediaId > 0 && (!state.offlineMode || state.details[fav.mediaId] is Load.Done)
    val openShow = { state.openTitle(fav.mediaId, "song-fav-${fav.mediaId}") }

    val savedLabel = library.songSavedLabel(track)
    val pending = library.songPending(track)
    val badge = when {
        pending != null && pending.failed -> text(R.string.themes_download_failed) to colors.error
        pending != null -> pending.status to colors.onSurfaceVariant
        savedLabel != null -> text(savedLabel) to colors.primary
        else -> null
    }

    val extraActions = if (canOpen) listOf(Triple(text(R.string.themes_open_show), "arrow.up.forward.square", openShow)) else emptyList()

    SongDownloadMenu(
        manager = state.downloads,
        track = track,
        extraActions = extraActions,
        download = { kind -> state.downloads.song(fav.mediaId, fav.animeTitle, track.coverUrl, track, kind) },
    ) { downloadButton ->
        Row(
            modifier.fillMaxWidth().liftRow()
                .clip(shape)
                .background(if (active) colors.secondaryContainer else colors.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(if (active) colors.primary else colors.surface),
                Alignment.Center,
            ) {
                PlayPause(
                    plays = active && songs.showsPause,
                    name = text(if (active && songs.showsPause) R.string.theme_pause else R.string.theme_play),
                    modifier = Modifier.size(20.dp),
                    color = if (active) colors.onPrimary else colors.primary,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(
                        track.shownTag,
                        color = colors.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    badge?.let { (label, tint) ->
                        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    track.songTitle.ifBlank { track.tag },
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOf(fav.animeTitle, track.artist).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canOpen) {
                Round(Icons.Browser, text(R.string.themes_open_show), press = openShow)
            }
            Round(Icons.Heart, text(R.string.theme_favourite_remove), on = true) {
                ThemeFavourites.remove(track.themeId)
            }
            downloadButton()
        }
    }
}

/**
 * Persistent floating song player anchored at the bottom of the page area.
 * Stays visible across tabs and detail pages without competing with right-hand side panels
 * (Upcoming, Filters, Details/Watch Order) and expands into [NowPlayingSheet] on click.
 */
@Composable
internal fun SongBar(state: AppState, modifier: Modifier = Modifier) {
    val songs = state.songPlayer
    val visible = !state.alone && songs.active
    val calm = LocalCalm.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (calm) fadeIn(fading()) else fadeIn(fading()) + slideInVertically(moving()) { it / 2 },
        exit = if (calm) fadeOut(fading()) else fadeOut(fading()) + slideOutVertically(fading()) { it / 2 },
    ) {
        val track = songs.playing ?: return@AnimatedVisibility
        val colors = MaterialTheme.colorScheme
        val shape = cardShape(20.dp)
        val favourites by ThemeFavourites.flow.collectAsState()
        val liked = ThemeFavouriteList.contains(favourites.orEmpty(), track.themeId)
        val progress = if (songs.durationMs > 0L) (songs.positionMs.toFloat() / songs.durationMs.toFloat()).coerceIn(0f, 1f) else 0f

        BoxWithConstraints(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                .widthIn(max = 700.dp)
                .fillMaxWidth()
                .shadow(14.dp, shape)
                .floating(shape, tint = colors.surfaceContainerHigh.copy(alpha = 0.78f))
                .clickable(role = Role.Button) { songs.expanded = true },
        ) {
            val roomy = maxWidth >= 520.dp
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(colors.onSurface.copy(alpha = 0.08f))) {
                    if (progress > 0f) {
                        Box(Modifier.fillMaxWidth(progress).height(3.dp).background(colors.primary))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    Arrangement.spacedBy(10.dp),
                    Alignment.CenterVertically,
                ) {
                    SongArtwork(songs.artworkUrl, Modifier.size(44.dp), 12.dp, iconSize = 20.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            Text(
                                track.songTitle.ifBlank { track.tag },
                                Modifier.weight(1f, fill = false),
                                color = colors.onSurface,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (songs.radio) {
                                Text(
                                    text(R.string.desktop_song_radio),
                                    Modifier.clip(controlShape).background(colors.primaryContainer).padding(horizontal = 7.dp, vertical = 1.dp),
                                    color = colors.onPrimaryContainer,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                        val subtitle = songs.error ?: listOfNotNull(
                            track.shownTag.takeIf { it.isNotBlank() },
                            track.artist.takeIf { it.isNotBlank() },
                            songs.currentShowTitle.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                color = if (songs.error != null) colors.error else colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (roomy && (songs.hasPrev || songs.positionMs > 3_000L)) {
                        Round(Icons.Previous, text(R.string.previous)) { songs.previous() }
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (songs.buffering) colors.primaryContainer else colors.primary)
                            .clickable(role = Role.Button) { songs.togglePause() },
                        Alignment.Center,
                    ) {
                        if (songs.buffering) {
                            Working(22.dp)
                        } else {
                            PlayPause(
                                plays = songs.showsPause,
                                name = text(if (songs.showsPause) R.string.theme_pause else R.string.theme_play),
                                modifier = Modifier.size(22.dp),
                                color = colors.onPrimary,
                            )
                        }
                    }
                    if (songs.hasNext) {
                        Round(Icons.Next, text(R.string.next)) { songs.next() }
                    }
                    if (roomy && track.themeId > 0) {
                        Round(
                            if (liked) Icons.Heart else Icons.HeartOutline,
                            text(if (liked) R.string.theme_favourite_remove else R.string.theme_favourite_add),
                            liked,
                        ) {
                            ThemeFavourites.toggle(track.mediaId, songs.currentShowTitle, track)
                        }
                    }
                    Round(Icons.Close, text(R.string.close)) { songs.stop() }
                }
            }
        }
    }
    if (!state.alone && songs.expanded && songs.active) {
        NowPlayingSheet(state)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NowPlayingSheet(state: AppState) {
    val songs = state.songPlayer
    val track = songs.playing ?: return
    val colors = MaterialTheme.colorScheme
    val favourites by ThemeFavourites.flow.collectAsState()
    val liked = ThemeFavouriteList.contains(favourites.orEmpty(), track.themeId)
    val canOpen = track.mediaId > 0 && (!state.offlineMode || state.details[track.mediaId] is Load.Done)
    var scrubbing by remember(track.themeId, track.entryId) { mutableStateOf<Float?>(null) }
    val duration = songs.durationMs
    val shownPosition = scrubbing?.let { (it * duration).toLong() } ?: songs.positionMs
    val fraction = scrubbing ?: if (duration > 0L) (songs.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    Sheet(rememberSheet { songs.expanded = false }, {}, widest = 480.dp) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(text(R.string.theme_now_playing), style = MaterialTheme.typography.titleMedium)
                    if (songs.radio) {
                        Text(
                            text(R.string.desktop_song_radio),
                            Modifier.clip(controlShape).background(colors.primaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                            color = colors.onPrimaryContainer,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    } else if (songs.queue.size > 1) {
                        Text(
                            "${songs.index + 1} / ${songs.queue.size}",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Round(Icons.Close, text(R.string.close)) { songs.expanded = false }
            }

            if (!songs.audioOnly) {
                key(songs.session) { songs.Picture() }
            } else {
                SongArtwork(songs.artworkUrl, Modifier.size(200.dp), 22.dp, iconSize = 56.dp)
            }

            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    track.songTitle.ifBlank { track.tag },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = songs.error ?: listOfNotNull(
                    track.artist.takeIf { it.isNotBlank() },
                    track.shownTag.takeIf { it.isNotBlank() },
                    songs.currentShowTitle.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        meta,
                        color = if (songs.error != null) colors.error else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(Modifier.fillMaxWidth()) {
                Bar(
                    value = fraction,
                    modifier = Modifier.fillMaxWidth(),
                    hold = { held ->
                        if (!held) {
                            scrubbing?.let { if (duration > 0L) songs.seekTo((it * duration).toLong()) }
                            scrubbing = null
                        }
                    },
                    color = colors.primary,
                    track = colors.onSurface.copy(alpha = 0.14f),
                    handle = duration > 0L,
                ) { part ->
                    if (duration > 0L) scrubbing = part
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(formatSongTime(shownPosition), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Text(formatSongTime(duration), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(Modifier, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                val canPrev = songs.hasPrev || songs.positionMs > 3_000L
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(colors.secondaryContainer)
                        .alpha(if (canPrev) 1f else 0.4f)
                        .clickable(canPrev, role = Role.Button) { songs.previous() },
                    Alignment.Center,
                ) {
                    Icon(Icons.Previous, text(R.string.previous), Modifier.size(24.dp), tint = colors.onSecondaryContainer)
                }

                val corner by animateFloatAsState(if (songs.showsPause) 0.34f else 0.5f, if (LocalCalm.current) snap() else moving())
                Box(
                    Modifier.size(64.dp)
                        .clip(RoundedCornerShape(64.dp * corner.coerceIn(0f, 0.5f)))
                        .background(if (songs.buffering) colors.primaryContainer else colors.primary)
                        .clickable(role = Role.Button) { songs.togglePause() },
                    Alignment.Center,
                ) {
                    if (songs.buffering) {
                        Working(28.dp)
                    } else {
                        PlayPause(
                            plays = songs.showsPause,
                            name = text(if (songs.showsPause) R.string.theme_pause else R.string.theme_play),
                            modifier = Modifier.size(32.dp),
                            color = colors.onPrimary,
                        )
                    }
                }

                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(colors.secondaryContainer)
                        .alpha(if (songs.hasNext) 1f else 0.4f)
                        .clickable(songs.hasNext, role = Role.Button) { songs.next() },
                    Alignment.Center,
                ) {
                    Icon(Icons.Next, text(R.string.next), Modifier.size(24.dp), tint = colors.onSecondaryContainer)
                }
            }

            FlowRow(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (track.themeId > 0) {
                    Capsule(
                        words = text(R.string.theme_favourite),
                        enabled = true,
                        back = if (liked) colors.primaryContainer else colors.secondaryContainer,
                        front = if (liked) colors.onPrimaryContainer else colors.onSecondaryContainer,
                        icon = if (liked) Icons.Heart else Icons.HeartOutline,
                    ) {
                        ThemeFavourites.toggle(track.mediaId, songs.currentShowTitle, track)
                    }
                }
                Capsule(
                    words = text(if (songs.audioOnly) R.string.theme_watch_video else R.string.theme_audio_only),
                    enabled = true,
                    back = colors.secondaryContainer,
                    front = colors.onSecondaryContainer,
                    icon = if (songs.audioOnly) Icons.Episodes else Icons.Sound,
                ) {
                    songs.setAudioOnly(!songs.audioOnly)
                }
                if (canOpen) {
                    Capsule(
                        words = text(R.string.themes_open_show),
                        enabled = true,
                        back = colors.secondaryContainer,
                        front = colors.onSecondaryContainer,
                        icon = Icons.Browser,
                    ) {
                        songs.expanded = false
                        state.openTitle(track.mediaId, "song-playing-${track.mediaId}")
                    }
                }
            }
        }
    }
}

@Composable
private fun SongArtwork(url: String?, modifier: Modifier, radius: androidx.compose.ui.unit.Dp, iconSize: androidx.compose.ui.unit.Dp) {
    val colors = MaterialTheme.colorScheme
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        modifier.clip(cardShape(radius)).background(colors.secondaryContainer),
        Alignment.Center,
    ) {
        Icon(Icons.Sound, null, Modifier.size(iconSize), tint = colors.onSecondaryContainer)
        if (!url.isNullOrBlank() && !failed) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onError = { failed = true },
            )
        }
    }
}

/** Publishes active song playback to OS media controls (macOS Now Playing, Windows SMTC, Linux MPRIS). */
@Composable
internal fun SongMediaSession(state: AppState) {
    val songs = state.songPlayer
    val videoPlaying = state.watching?.phase == Phase.Playing
    val track = songs.playing
    val controls = remember(songs) {
        MediaControls(
            play = { songs.setPaused(false) },
            pause = { songs.setPaused(true) },
            playPause = { songs.togglePause() },
            stop = { songs.stop() },
            next = { songs.next() },
            previous = { songs.previous() },
            seekTo = { songs.seekTo(it) },
            seekBy = { songs.seekTo(songs.positionMs + it) },
        )
    }
    var published by remember { mutableStateOf(false) }
    LaunchedEffect(
        videoPlaying, track, songs.paused, songs.buffering, songs.error,
        songs.durationMs, songs.artworkUrl, songs.hasNext, songs.hasPrev,
        songs.currentShowTitle, songs.positionMs / 1000L,
    ) {
        if (videoPlaying) {
            published = false
            return@LaunchedEffect
        }
        if (track != null) {
            published = true
            val subtitle = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                track.shownTag.takeIf { it.isNotBlank() },
                songs.currentShowTitle.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            windowSystem.mediaSession(
                MediaNow(
                    id = "song_${track.themeId}_${track.entryId}",
                    title = track.songTitle.ifBlank { track.tag },
                    subtitle = subtitle,
                    artwork = songs.artworkUrl,
                    playing = !songs.paused && !songs.buffering && songs.error == null,
                    positionMs = songs.positionMs,
                    durationMs = songs.durationMs,
                    rate = 1.0,
                    canNext = songs.hasNext,
                    canPrevious = songs.hasPrev || songs.positionMs > 3_000L,
                ),
                controls,
            )
        } else if (published) {
            published = false
            windowSystem.mediaSession(null, null)
        }
    }
    DisposableEffect(songs) {
        onDispose {
            if (published) {
                published = false
                windowSystem.mediaSession(null, null)
            }
        }
    }
}

internal fun formatSongTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
