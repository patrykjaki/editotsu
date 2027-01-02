package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.AiringUnit
import ani.dantotsu.media.CoverCountMode
import ani.dantotsu.media.Media
import ani.dantotsu.media.nextEpisode
import ani.dantotsu.media.totalProgress
import ani.dantotsu.media.user.UserListFilterPolicy
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import coil3.compose.AsyncImage

/** As many of what one watches take turns on top of Home. */
private const val ON_TOP = 10

@Composable
fun HomePage(state: AppState) {
    val account = state.account ?: return SignInPage(Tab.HOME, state)
    Loaded(state.home, state::loadHome, waiting = { WaitingRows() }) { rows ->
        LaunchedEffect(account.name) { if (state.stories == null) state.loadStories() }
        WithPanel(state, PanelOf.HOME, { Upcoming(state) }, { FullCalendar { state.select(Tab.CALENDAR) } }) {
        val list = rememberLazyListState()
        RefreshScroll(list)
        val watching = HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING)
        val current = remember(rows, state.homeTop) { rows.takeIf { state.homeTop == HomeTop.WATCHING }?.find { it.key == watching }?.media.orEmpty().distinctBy { it.id }.take(ON_TOP) }
        var pointed by remember { mutableStateOf<Media?>(null) }
        // Further down nobody sees it change, so the cards show their own facts there.
        val top by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
        LazyColumn(Modifier.fillMaxSize().tells(rememberHold(list)) { it.y }, list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (current.isNotEmpty()) item("current") {
                val height = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.34f).coerceIn(300.dp, 380.dp)
                Hero(current, "current", list, state, pointed, height, goOn = true) {
                    Text("${nextEpisode(it)}  •  ${it.userProgress ?: 0} / ${it.totalProgress() ?: "?"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else item("account") {
                // Somebody without a banner of their own gets one from what is on their lists.
                val theirs = account.banner ?: rows.firstNotNullOfOrNull { row -> row.media.firstNotNullOfOrNull { it.banner } }
                val banner = when (state.homeTop) {
                    HomeTop.NONE -> null
                    HomeTop.PICTURE -> state.homePicture?.path ?: theirs
                    else -> theirs
                }
                LaunchedEffect(banner) { state.artwork = banner }
                Banner(banner, if (banner == null) 168.dp else 280.dp, list) { PersonHeader(account.name, account.picture, open = state::openOwnProfile) { Watched(account) } }
            }
            if (current.isNotEmpty()) item("own") {
                Row(
                    Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Own(account, state)
                    val pool = remember(rows) { rows.flatMap { it.media }.distinctBy { it.id } }
                    if (pool.isNotEmpty()) Round(Icons.Shuffle, text(R.string.random_selection)) {
                        state.open(pool.random(), "home random")
                    }
                }
            }
            item("stories") { StoriesRail(state) }
            if (rows.isEmpty()) item("empty") { Text(text(R.string.nothing_here), Modifier.padding(start = pageStart), style = MaterialTheme.typography.titleMedium) }
            items(rows, key = { it.key }) { row ->
                if (row.key == watching) ContinueRow(row.heading, row.media, state::open, state::play, if (top) ({ pointed = it }) else null)
                else CoverRow(row.heading, row.media, "home ${row.key}", state::open, ::progress)
            }
        }
        }
    }
}

@Composable
private fun Own(account: Account, state: AppState) = Row(
    Modifier.clip(cardShape(16.dp)).clickable(role = Role.Button, onClick = state::openOwnProfile).padding(end = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    AsyncImage(picture(account.picture, 192, 192), null, Modifier.size(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop)
    Column {
        Text(account.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        account.episodes?.let { Counted(R.string.episodes_watched, it) }
        account.chapters?.let { Counted(R.string.chapters_read, it) }
    }
}

@Composable
private fun Counted(words: Int, number: Int) = Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Text(text(words), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Text("$number", Modifier.rolls(number), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
}

/** A round picture and a name, with [more] below it. */
@Composable
fun PersonHeader(name: String, address: String?, face: String? = null, open: (() -> Unit)? = null, more: @Composable () -> Unit) = Row(
    Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd, bottom = 16.dp),
    Arrangement.spacedBy(20.dp), Alignment.Bottom,
) {
    AsyncImage(
        picture(address, 192, 192), contentDescription = name.takeIf { open != null },
        (if (face != null) Modifier.travels(face) else Modifier.arrives()).size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier),
        contentScale = ContentScale.Crop,
    )
    Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.arrives(1), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        more()
    }
}

@Composable
private fun Watched(account: Account) = Row(Modifier.arrives(3), Arrangement.spacedBy(20.dp)) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    account.episodes?.let { IconText(Icons.Anime, "%,d %s".format(it, text(R.string.episodes_watched).lowercase()), color = quiet) }
    account.chapters?.let { IconText(Icons.Manga, "%,d %s".format(it, text(R.string.chapters_read).lowercase()), color = quiet) }
}

@Composable
fun ListPage(kind: Kind, state: AppState) {
    val tab = if (kind == Kind.ANIME) Tab.ANIME_LIST else Tab.MANGA_LIST
    if (state.account == null) return SignInPage(tab, state)
    val lastTab = if (kind == Kind.ANIME) "lastListTabAnime" else "lastListTabManga"
    var chosen by rememberSaveable(kind) { mutableStateOf(PrefManager.getCustomVal(lastTab, "")) }
    val narrowed = state.listFilters.getValue(kind)
    fun nameIn(lists: Map<String, List<Media>>) = chosen.takeIf { it in lists } ?: lists.keys.firstOrNull().orEmpty()
    val all = (state.lists[kind] as? Load.Done)?.value.orEmpty()
    WithPanel(state, PanelOf.LIST, {
        FilterPanel(listFilters(state, kind, all, nameIn(all)), groupsOnLists(state, all)) {
            SmallField(narrowed.query, text(R.string.search)) { state.filterList(kind, narrowed.copy(query = it)) }
        }
    }) {
        Column(Modifier.fillMaxSize()) {
            PageHeading(text(tab.label))
            Loaded(state.lists[kind], { state.loadList(kind) }, Modifier.weight(1f)) { lists ->
                if (lists.isEmpty()) return@Loaded Middle { Text(text(R.string.nothing_here), style = MaterialTheme.typography.titleMedium) }
                val name = nameIn(lists)
                LaunchedEffect(name) { state.artwork = lists.getValue(name).firstOrNull()?.run { banner ?: cover } }
                val shown = remember(lists, narrowed) { UserListFilterPolicy.apply(lists, narrowed, rescue = false, adultEnabled = Anilist.adult) }
                ListGrids(kind, state, shown, name, listFilters(state, kind, lists, name)) {
                    chosen = it
                    PrefManager.setCustomVal(lastTab, it)
                }
            }
        }
    }
}

@Composable
internal fun ListGrids(kind: Kind, state: AppState, lists: Map<String, List<Media>>, name: String, filters: Filters, initialTable: Boolean = !PrefManager.getVal<Boolean>(PrefName.ListGrid), choose: (String) -> Unit) = Column(Modifier.fillMaxSize()) {
    val names = lists.keys.toList()
    // The covers come up one by one only with the page itself, not each time another list is looked at.
    var first by remember { mutableStateOf(true) }
    var asTable by rememberSaveable(kind) { mutableStateOf(initialTable) }
    val visible = remember(lists, name) { lists[name].orEmpty().distinctBy { it.id } }
    val picked = remember(kind, name, visible) { mutableStateMapOf<Int, Media>() }
    fun table(enabled: Boolean) {
        if (enabled == asTable) return
        picked.clear()
        asTable = enabled
        PrefManager.setVal(PrefName.ListGrid, !enabled)
    }
    Column(Modifier.padding(start = pageStart - 14.dp, end = pageEnd, top = 12.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Pills(lists.map { (name, media) -> name to media.size }, names.indexOf(name)) {
                    first = false
                    picked.clear()
                    choose(names[it])
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (visible.isNotEmpty()) Round(Icons.Shuffle, text(R.string.random_selection)) {
                    state.open(visible.random(), "list $kind $name")
                }
                if (asTable && visible.isNotEmpty() && picked.size < visible.size) {
                    Round(Icons.Check, text(R.string.list_sync_select_all)) { visible.forEach { picked[it.id] = it } }
                }
                Round(Icons.Tiles, text(R.string.grid_view), !asTable) { table(false) }
                Round(Icons.MangaList, text(R.string.list_view), asTable) { table(true) }
            }
        }
        Chosen(filters, Modifier.padding(start = 14.dp))
    }
    var confirming by remember(kind, name) { mutableStateOf<List<Advance>?>(null) }
    val eligible = visible.filter { it.id in picked }.mapNotNull { item ->
        val before = state.mine[item.id] ?: Mine(item)
        if (canAdvance(before, item)) Advance(item, before) else null
    }
    if (asTable && picked.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, bottom = 8.dp).card(),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(text(R.string.list_sync_selected, picked.size, visible.size), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (eligible.isNotEmpty() && !state.bulk.busy) Capsule("+1 (${eligible.size})", true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                confirming = eligible
            }
            Round(Icons.Close, text(R.string.cancel)) { picked.clear() }
        }
    }
    confirming?.let { changes ->
        Sheet(rememberSheet { confirming = null }, {}) {
            Text(text(R.string.update_progress), style = MaterialTheme.typography.titleLarge)
            changes.forEach { (item, before) ->
                Line(item.userPreferredName) { Text("${before.progress} → ${before.progress + 1}") }
            }
            SheetButtons(R.string.save, !state.bulk.busy, { confirming = null }) {
                confirming = null
                state.scheduleProgress(changes)
                picked.clear()
            }
        }
    }
    val calm = LocalCalm.current
    val density = LocalDensity.current
    AnimatedContent(name to asTable, Modifier.weight(1f), transitionSpec = { beside(names.indexOf(targetState.first) >= names.indexOf(initialState.first), calm, density) }) { (shown, table) ->
        val media = lists[shown].orEmpty().distinctBy { it.id }
        val rows = rememberLazyListState()
        val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        RefreshScroll(if (table) rows else grid)
        if (media.isEmpty()) Middle { Text(text(R.string.nothing_here), style = MaterialTheme.typography.titleMedium) }
        else if (table) LazyColumn(Modifier.fillMaxSize(), rows, contentPadding = PaddingValues(start = pageStart, end = pageEnd, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(media, key = { it.id }) { item ->
                val mine = state.mine[item.id] ?: Mine(item)
                val done = state.bulk.pending.find { it.media.id == item.id }?.before?.progress?.plus(1) ?: mine.progress
                val total = item.totalProgress()
                val score = mine.score
                val isPicked = item.id in picked
                val name = "row $kind $shown ${item.id}"
                TitleMenu(item, { state.open(item, name) }) {
                    Row(
                        Modifier.fillMaxWidth().liftRow().card { state.open(item, name) },
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(36.dp).clip(CircleShape).semantics { contentDescription = item.userPreferredName }.toggleable(isPicked, role = Role.Checkbox) { on ->
                            if (on) picked[item.id] = item else picked.remove(item.id)
                        }, Alignment.Center) {
                            if (isPicked) Icon(Icons.Check, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                            else Box(Modifier.size(18.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        }
                        Small(item.cover, 40.dp, 56.dp, cardShape(8.dp), Modifier.travels(name))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.userPreferredName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val meta = listOfNotNull(item.format?.let(::words), (item.anime?.seasonYear ?: item.startDate?.year)?.toString()).joinToString(" • ")
                            if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("$done / ${total ?: "?"}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.width(58.dp), Alignment.Center) {
                            if (!state.bulk.busy && canAdvance(mine, item)) {
                                Capsule("+1", true, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) {
                                    state.scheduleProgress(listOf(Advance(item, mine)))
                                }
                            }
                        }
                        Row(Modifier.width(56.dp).clip(controlShape).clickable(role = Role.Button, onClickLabel = text(R.string.edit)) {
                            state.edit(item)
                        }.padding(vertical = 8.dp), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                            if (score > 0) {
                                Icon(Icons.Star, text(R.string.score), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
                                Text("${score / 10}.${score % 10}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            } else Icon(Icons.Edit, text(R.string.edit), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        else CoverGrid(grid) {
            itemsIndexed(media, key = { _, it -> it.id }) { index, it ->
                val comes = if (first && index < 20) Modifier.arrives(index) else Modifier
                CoverCard(it, "list $kind $shown", state::open, Modifier.animateItem(tween(150), null, tween(80)).then(comes))
            }
        }
    }
}

/**
 * Names to choose one from, with a number where there is one. They go on in a second line instead of getting narrower. The mark slides to
 * the pressed one; in another line it comes up there, as on a slanted way it would run over the names between them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pills(names: List<Pair<String, Int?>>, chosen: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val calm = LocalCalm.current
    val fluent = LocalFluent.current
    val places = remember { mutableStateMapOf<Int, Rect>() }
    val mark = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val there = remember { Animatable(0f) }
    var marked by remember { mutableIntStateOf(-1) }
    val goal = places[chosen]
    LaunchedEffect(chosen, goal) {
        if (goal == null) return@LaunchedEffect there.snapTo(0f)
        val pressed = marked != chosen && marked >= 0
        marked = chosen
        when {
            !pressed -> {
                mark.snapTo(goal)
                there.snapTo(1f)
            }
            !calm && mark.value.top == goal.top -> {
                there.snapTo(1f)
                mark.animateTo(goal, spring(0.8f, 520f))
            }
            else -> {
                there.snapTo(0f)
                mark.snapTo(goal)
                there.animateTo(1f, tween(180))
            }
        }
    }
    FlowRow(
        modifier.pageSelector(chosen, names.size, choose).selectableGroup().drawBehind {
            // On Windows a short line under it says which one is chosen.
            if (fluent) {
                val line = Size(16.dp.toPx(), 3.dp.toPx())
                return@drawBehind drawRoundRect(colors.primary.copy(alpha = there.value), Offset(mark.value.center.x - line.width / 2, mark.value.bottom - line.height), line, CornerRadius(line.height / 2))
            }
            val scale = if (calm) 1f else 0.92f + 0.08f * there.value
            val size = mark.value.size * scale
            drawRoundRect(colors.primary.copy(alpha = 0.24f * there.value), mark.value.center - size.center, size, CornerRadius(size.height / 2))
        }, Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp),
    ) {
        names.forEachIndexed { index, (name, count) ->
            Row(
                Modifier.onPlaced { places[index] = it.boundsInParent() }.clip(controlShape).selectable(index == chosen, role = Role.Tab) { choose(index) }
                    .height(32.dp).padding(horizontal = 14.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Text(name, style = MaterialTheme.typography.labelLarge)
                count?.let { Text("$it", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

/** The line under a title, as the phone writes it for the same [mode]: how far one is, "4 | 10 | 24", or when it goes on. */
fun progress(media: Media, mode: CoverCountMode = countMode()): Note? {
    if (mode == CoverCountMode.OFF) return null
    // The cover itself says how far one is, so the line says when it goes on.
    if (mode == CoverCountMode.COVER) return nextEpisode(media.anime?.nextAiringEpisode, media.timeUntilAiring)?.let { next ->
        val time = when (next.unit) {
            AiringUnit.MINUTES -> R.string.airing_in_minutes
            AiringUnit.HOURS -> R.string.airing_in_hours
            AiringUnit.DAYS -> R.string.airing_in_days
        }
        Note(null, text(R.string.cover_next_episode, next.episode, text(time, next.amount)), below = true)
    }
    return countWords(media)?.let { Note(null, it, below = true) }
}

@Composable
fun SignInPage(tab: Tab, state: AppState) = Middle {
    Icon(tab.icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text(text(tab.label), Modifier.padding(top = 12.dp, bottom = 20.dp), style = MaterialTheme.typography.headlineSmall)
    GlassButton(state::signIn, main = true) {
        Icon(Icons.Person, contentDescription = null, Modifier.size(18.dp))
        Text(text(R.string.login_with_anilist))
    }
}
