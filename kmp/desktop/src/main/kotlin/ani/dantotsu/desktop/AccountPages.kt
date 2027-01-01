package ani.dantotsu.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
        WithPanel(state, PanelOf.HOME, { Upcoming(state) }, { FullCalendar { state.select(Tab.CALENDAR) } }) {
        val list = rememberLazyListState()
        val watching = HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING)
        val current = remember(rows) { rows.find { it.key == watching }?.media.orEmpty().distinctBy { it.id }.take(ON_TOP) }
        var pointed by remember { mutableStateOf<Media?>(null) }
        // Further down nobody sees it change, so the cards show their own facts there.
        val top by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (current.isNotEmpty()) item("current") {
                val height = (with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.34f).coerceIn(300.dp, 380.dp)
                Hero(current, "current", list, state, pointed, height, goOn = true) {
                    Text("${nextEpisode(it)}  •  ${it.userProgress ?: 0} / ${it.totalProgress() ?: "?"}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else item("account") {
                // Somebody without a banner of their own gets one from what is on their lists.
                val banner = account.banner ?: rows.firstNotNullOfOrNull { row -> row.media.firstNotNullOfOrNull { it.banner } }
                LaunchedEffect(banner) { state.artwork = banner }
                Banner(banner, 280.dp, list) { PersonHeader(account.name, account.picture, open = state::openOwnProfile) { Watched(account) } }
            }
            item("own") { OwnLists(state, account.takeIf { current.isNotEmpty() }, rows) }
            if (rows.isEmpty()) item("empty") { Text(text(R.string.nothing_here), Modifier.padding(start = pageStart), style = MaterialTheme.typography.titleMedium) }
            items(rows, key = { it.key }) { row ->
                if (row.key == watching) ContinueRow(row.heading, row.media, state::open, state::play, if (top) ({ pointed = it }) else null)
                else CoverRow(row.heading, row.media, "home ${row.key}", state::open, ::progress)
            }
        }
        }
    }
}

/** Who one is, and both lists behind a picture from each, as at the top of the phone's Home. Without an [account] only the lists. */
@Composable
private fun OwnLists(state: AppState, account: Account?, rows: List<HomeRow>) {
    LaunchedEffect(Unit) { state.loadListPictures() }
    // Not one that is in the banner right above already, if there is another.
    val above = rows.find { it.key == HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING) }?.media.orEmpty().mapNotNull { it.banner }.toSet()
    fun behind(found: String?, of: (Media) -> Boolean): String? = found.takeIf { it !in above }
        ?: rows.asSequence().flatMap { it.media }.filter(of).mapNotNull { it.banner }.firstOrNull { it !in above } ?: found ?: above.firstOrNull()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = pageStart, end = pageEnd, top = 12.dp)) {
        val beside = account != null && maxWidth >= 640.dp
        val lists: @Composable (Modifier) -> Unit = { modifier ->
            Row(modifier, Arrangement.spacedBy(12.dp)) {
                ListTile(Tab.ANIME_LIST, behind(state.listPictures.getOrNull(0)) { it.anime != null }, state, Modifier.weight(1f))
                ListTile(Tab.MANGA_LIST, behind(state.listPictures.getOrNull(1)) { it.manga != null }, state, Modifier.weight(1f))
            }
        }
        if (beside) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Own(account!!, state)
            lists(Modifier.weight(1f))
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            account?.let { Own(it, state) }
            lists(Modifier.widthIn(max = 640.dp))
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

/** Saikou's way to a list: its name over a darkened picture, with a line in the theme's colour that grows under the mouse. */
@Composable
private fun ListTile(tab: Tab, address: String?, state: AppState, modifier: Modifier) {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val line by animateDpAsState(if (hovered) 96.dp else 64.dp, moving())
    Box(
        modifier.lifts(mouse).height(72.dp).clip(cardShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(mouse, indication = null, role = Role.Button) { state.select(tab) },
        Alignment.Center,
    ) {
        if (address != null) AsyncImage(picture(address, 900, 300), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text(tab.label).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Box(Modifier.size(line, 2.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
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
    var chosen by rememberSaveable { mutableStateOf("") }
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
                ListGrids(kind, state, shown, name, listFilters(state, kind, lists, name)) { chosen = it }
            }
        }
    }
}

@Composable
private fun ListGrids(kind: Kind, state: AppState, lists: Map<String, List<Media>>, name: String, filters: Filters, choose: (String) -> Unit) = Column(Modifier.fillMaxSize()) {
    val names = lists.keys.toList()
    // The covers come up one by one only with the page itself, not each time another list is looked at.
    var first by remember { mutableStateOf(true) }
    Column(Modifier.padding(start = pageStart - 14.dp, end = pageEnd, top = 12.dp, bottom = 12.dp)) {
        Pills(lists.map { (name, media) -> name to media.size }, names.indexOf(name)) {
            first = false
            choose(names[it])
        }
        Chosen(filters, Modifier.padding(start = 14.dp))
    }
    val calm = LocalCalm.current
    val density = LocalDensity.current
    AnimatedContent(name, Modifier.weight(1f), transitionSpec = { beside(names.indexOf(targetState) >= names.indexOf(initialState), calm, density) }) { shown ->
        val media = lists[shown].orEmpty().distinctBy { it.id }
        if (media.isEmpty()) Middle { Text(text(R.string.nothing_here), style = MaterialTheme.typography.titleMedium) }
        else CoverGrid {
            itemsIndexed(media, key = { _, it -> it.id }) { index, it ->
                val comes = if (first && index < 20) Modifier.arrives(index) else Modifier
                CoverCard(it, "list $kind $shown", state::open, Modifier.animateItem(tween(150), null, tween(80)).then(comes), progress(it))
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
        modifier.selectableGroup().drawBehind {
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

/** How far one is: "5 / 12". Null for titles that weren't started. */
fun progress(media: Media): Note? {
    // The cover itself says how far one is, so the line says when it goes on.
    if (countMode() == CoverCountMode.COVER) return nextEpisode(media.anime?.nextAiringEpisode, media.timeUntilAiring)?.let { next ->
        val time = when (next.unit) {
            AiringUnit.MINUTES -> R.string.airing_in_minutes
            AiringUnit.HOURS -> R.string.airing_in_hours
            AiringUnit.DAYS -> R.string.airing_in_days
        }
        Note(null, text(R.string.cover_next_episode, next.episode, text(time, next.amount)), below = true)
    }
    val done = media.userProgress?.takeIf { it > 0 } ?: return null
    val all = media.anime?.totalEpisodes ?: media.manga?.totalChapters
    return Note(if (media.manga != null) Icons.Manga else Icons.Anime, "$done / ${all ?: "?"}")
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
