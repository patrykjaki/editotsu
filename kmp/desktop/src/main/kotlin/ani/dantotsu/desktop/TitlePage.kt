package ani.dantotsu.desktop

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import coil3.compose.AsyncImage
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.media.InfoSection
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.totalProgress
import ani.dantotsu.shared.plainText

@Composable
fun TitlePage(state: AppState, opened: Opened.Title) {
    val known = (state.details[opened.media.id] as? Load.Done)?.value
    WithPanel(state, PanelOf.TITLE, { TitlePanel(known, state) }, head = if (opened.media.anime != null && InfoSection.WATCH_ORDER in state.titleParts) ({
        // Only the whole title knows what comes before and after it.
        known?.let { TitlePanelViews(it, state) }
    }) else null) { Page(state, opened) }
}

@Composable
private fun Page(state: AppState, opened: Opened.Title) {
    val media = opened.media
    val list = rememberLazyListState()
    val load = state.details[media.id]
    LaunchedEffect(media) { state.artwork = media.banner ?: media.cover }
    DisposableEffect(media.id) { onDispose { if (state.startsAlone == media.id) state.startsAlone = null } }
    val full = (load as? Load.Done)?.value
    var showCover by remember(media.id) { mutableStateOf(false) }
    val sections = Section.entries.filter { when (it) {
        Section.EPISODES -> media.anime != null
        Section.CHAPTERS -> media.manga != null
        Section.SONGS -> media.anime != null
        Section.COMMENTS -> true
        Section.REVIEWS -> !full?.review.isNullOrEmpty()
        Section.CAST -> InfoSection.CHARACTERS in state.titleParts || InfoSection.STAFF in state.titleParts
        Section.RELATED -> InfoSection.RELATIONS in state.titleParts || InfoSection.RECOMMENDED in state.titleParts
    } }
    val section = sections.getOrNull((state.sections[media.id] ?: 0).coerceIn(0, (sections.size - 1).coerceAtLeast(0)))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val episodes = if (full != null && section == Section.EPISODES) rememberEpisodes(full, state, maxWidth - pageStart - pageEnd) else null
        val novel = if (full != null && section == Section.CHAPTERS && media.isNovel) rememberNovel(full, state, maxWidth - pageStart - pageEnd) else null
        val chapters = if (full != null && section == Section.CHAPTERS && !media.isNovel) rememberChapters(full, state, maxWidth - pageStart - pageEnd) else null
        val songsState = if (full != null && section == Section.SONGS) rememberSongs(full, state.downloads) else null
        val commentsState = if (full != null && section == Section.COMMENTS) rememberComments(full) else null
        LazyColumn(Modifier.fillMaxSize().tells(rememberHold(list)) { it.y }, list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Banner(media.banner ?: media.cover, 360.dp, list) {
                    Row(
                        Modifier.fillMaxSize().padding(start = pageStart, end = pageEnd),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Box(Modifier.clip(COVER_SHAPE).clickable(role = Role.Button) { if (media.cover != null) showCover = true }) {
                            Cover(media, opened.cover, Modifier.width(168.dp))
                        }
                        Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(media.userPreferredName, Modifier.arrives(4), style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            media.status?.let {
                                Text(words(it).uppercase(), Modifier.arrives(5), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }
            item {
                // A fixed height keeps the wheel from jumping while the rest is on its way.
                Box(if (load is Load.Done) Modifier else Modifier.height(240.dp)) {
                    Loaded(load, retry = { state.loadDetails(media) }) { Details(it, state) }
                }
            }
            if (full == null) return@LazyColumn
            if (section != null) item("sections") {
                Pills(sections.map { text(it.label) to null }, sections.indexOf(section), Modifier.padding(start = pageStart, end = pageEnd, top = 8.dp, bottom = 8.dp)) { state.sections[media.id] = it }
            }
            when (section) {
                null -> Unit
                Section.EPISODES -> episodes?.let { episodes(it) }
                Section.CHAPTERS -> { chapters?.let { chapters(it) }; novel?.let { novelChapters(it) } }
                Section.SONGS -> songsState?.let { songs(it) }
                Section.COMMENTS -> commentsState?.let { comments(it, state) }
                Section.REVIEWS -> {
                    val reviews = full.review.orEmpty()
                    items(reviews, { it.id }) { review -> ReviewCard(review, state) }
                }
                Section.CAST -> item("cast") {
                    Column {
                        state.titleParts.forEach { part ->
                            if (part == InfoSection.CHARACTERS) FaceRow(text(R.string.characters), full.characters.orEmpty().map { it.face(state) })
                            if (part == InfoSection.STAFF) FaceRow(text(R.string.staff), full.staff.orEmpty().map { it.face(state) })
                        }
                        if (full.characters.isNullOrEmpty() && full.staff.isNullOrEmpty()) Nothing()
                    }
                }
                Section.RELATED -> item("related") {
                    val place = "title ${media.id}"
                    Column {
                        state.titleParts.forEach { part ->
                            if (part == InfoSection.RELATIONS) CoverRow(text(R.string.relations), full.relations.orEmpty(), "$place relations", state::open) { other ->
                                other.relation?.let { Note(if (other.manga != null) Icons.Manga else Icons.Anime, words(it)) }
                            }
                            if (part == InfoSection.RECOMMENDED) CoverRow(text(R.string.recommended), full.recommendations.orEmpty(), "$place recommended", state::open)
                        }
                        if (full.relations.isNullOrEmpty() && full.recommendations.isNullOrEmpty()) Nothing()
                    }
                }
            }
        }
        if (showCover && media.cover != null) {
            CoverLightbox(media.cover!!, media.userPreferredName) { showCover = false }
        }
    }
}

@Composable
private fun CoverLightbox(url: String, title: String, close: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.86f)).clickable(onClick = close).padding(32.dp),
        Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AsyncImage(
                url,
                contentDescription = title,
                modifier = Modifier.heightIn(max = 700.dp).clip(cardShape(14.dp)),
                contentScale = ContentScale.Fit,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Capsule("Copy link", true) {
                    windowSystem.copy(url)
                    snackString(text(R.string.copied_to_clipboard))
                }
                Capsule(text(R.string.close), true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) { close() }
            }
        }
    }
}

@Composable
private fun ReviewCard(review: Query.Review, state: AppState) {
    var expanded by remember(review.id) { mutableStateOf(false) }
    val body = remember(review.body) { plainText(review.body) }
    Column(
        Modifier.padding(start = pageStart, end = pageEnd, bottom = 10.dp).fillMaxWidth().card(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            review.user?.let { user ->
                Small(user.avatar?.medium, 30.dp, 30.dp, CircleShape)
                Text(
                    user.name.orEmpty(),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { state.openProfile(user.id, user.name.orEmpty()) },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(controlShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                Text("${review.score} / 100", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        Text(review.summary, style = MaterialTheme.typography.titleSmall)
        if (body.isNotBlank()) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (body.length > 220) {
                Text(
                    text(if (expanded) R.string.theme_show_less else R.string.show_more),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { expanded = !expanded }.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text("${review.rating} / ${review.ratingAmount} helpful", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            if (review.siteUrl.isNotBlank()) {
                Text(
                    text(R.string.view_on_anilist),
                    Modifier.clip(controlShape).clickable(role = Role.Button) { openLinkInBrowser(review.siteUrl) }.padding(horizontal = 6.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

private enum class Section(val label: Int) {
    EPISODES(R.string.eps),
    CHAPTERS(R.string.chaps),
    SONGS(R.string.nav_themes),
    COMMENTS(R.string.comments),
    REVIEWS(R.string.reviews),
    CAST(R.string.characters),
    RELATED(R.string.relations),
}

@Composable
fun Nothing() = Text(text(R.string.nothing_here), Modifier.padding(start = pageStart, end = pageEnd, top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

fun facts(media: Media, year: Int? = null): List<Pair<ImageVector, String>> =
    listOfNotNull(
        media.meanScore?.let { Icons.Star to "${it / 10}.${it % 10}" },
        media.format?.let { (if (media.manga != null) Icons.Manga else Icons.Anime) to words(it) },
        media.anime?.totalEpisodes?.let { Icons.Episodes to count(R.plurals.downloads_episode_count, it) },
        media.manga?.totalChapters?.let { Icons.Episodes to count(R.plurals.downloads_chapter_count, it) },
        media.anime?.episodeDuration?.let { Icons.Time to "$it min" },
        (media.anime?.seasonYear ?: media.startDate?.year ?: year)?.let { Icons.Calendar to "$it" },
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(media: Media, state: AppState) = Column {
    Column(Modifier.padding(start = pageStart, end = pageEnd, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FlowRow(Modifier.arrives(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts(media).forEach { (icon, words) -> IconText(icon, words, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            media.anime?.mainStudio?.let { studio ->
                IconText(Icons.Person, studio.name, Modifier.clip(controlShape).clickable(role = Role.Button) { state.open(studio) }, MaterialTheme.colorScheme.primary)
            }
        }
        Actions(media, state)
        if (InfoSection.GENRES in state.titleParts) FlowRow(Modifier.arrives(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            media.genres.forEach { genre -> SuggestionChip({ state.openGenre(genre, if (media.manga != null) Kind.MANGA else Kind.ANIME) }, { Text(genre) }) }
        }
        media.description?.let(::plainText)?.takeIf { it.isNotEmpty() && it != "null" }?.let {
            Story(it, Modifier.arrives(4))
        }
    }
}

private const val STORY_LINES = 4

/** Only its beginning, as the episodes come after it. */
@Composable
private fun Story(words: String, modifier: Modifier) {
    var whole by remember(words) { mutableStateOf(false) }
    var longer by remember(words) { mutableStateOf(false) }
    Column(modifier.widthIn(max = 760.dp).animateContentSize(moving())) {
        SelectionContainer {
            Text(words, style = MaterialTheme.typography.bodyLarge, maxLines = if (whole) Int.MAX_VALUE else STORY_LINES, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) longer = it.hasVisualOverflow })
        }
        if (longer) Text(
            text(if (whole) R.string.theme_show_less else R.string.show_more), Modifier.padding(top = 4.dp).clip(controlShape).clickable(role = Role.Button) { whole = !whole }.padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** The episode to go on with, once an extension has it. */
@Composable
private fun goesOn(media: Media, state: AppState): WatchTitle.Shown? {
    val titles = remember(media.id) { state.episodesOf(media) }
    val now by titles.state.collectAsState()
    val progress = state.mine[media.id]?.progress ?: media.userProgress ?: 0
    return remember(now, progress) { titles.next(progress)?.let { key -> now.episodes.find { it.key == key && it.playable } } }
}

/** Goes on with the chapter that comes next, once an extension has it. */
@Composable
private fun ReadOn(media: Media, state: AppState) {
    val titles = remember(media.id) { state.chaptersOf(media) }
    val now by titles.state.collectAsState()
    val progress = state.mine[media.id]?.progress ?: media.userProgress ?: 0
    val next = remember(now, progress) { titles.next(progress) }
    LaunchedEffect(next?.link) {
        if (next == null || state.startsAlone != media.id) return@LaunchedEffect
        state.startsAlone = null
        state.read(media, next)
    }
    if (next != null) ReadButton(text(R.string.continue_chapter, next.number, "").trim()) { state.read(media, next) }
}

private val Media.isNovel get() = manga != null && format == "NOVEL"

/** Goes on with a novel where one was. */
@Composable
private fun ReadNovel(media: Media, state: AppState) {
    val title = remember(media.id) { state.novelOf(media) }
    val now by title.state.collectAsState()
    val next = nextOf(title, now, state) ?: return
    LaunchedEffect(next.link) {
        if (state.startsAlone != media.id) return@LaunchedEffect
        state.startsAlone = null
        state.read(media, next)
    }
    ReadButton(next.name) { state.read(media, next) }
}

@Composable
private fun ReadButton(words: String, press: () -> Unit) = GlassButton(press, main = true) {
    Icon(Icons.Manga, contentDescription = null, Modifier.size(18.dp))
    Text(words, Modifier.widthIn(max = 320.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Saikou's outlined button for the list. As wide as it needs, not as the page. */
@Composable
private fun ListButton(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    val color = MaterialTheme.colorScheme.primary
    val hovered by mouse.collectIsHoveredAsState()
    val fill by animateFloatAsState(if (hovered) 0.14f else 0f, fading())
    val shape = cardShape(16.dp)
    CompositionLocalProvider(LocalContentColor provides color, LocalTextStyle provides MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold)) {
        Row(
            Modifier.lifts(mouse, gives = SWELLS).widthIn(min = 240.dp).height(40.dp).clip(shape).drawBehind { drawRect(color, alpha = fill) }.border(1.5.dp, color, shape)
                .clickable(mouse, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically, content,
        )
    }
}

/** What one can do with a title. One's own list comes first and says how far one is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(media: Media, state: AppState) = FlowRow(Modifier.arrives(1), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp)) {
    val browser = LocalUriHandler.current
    val mine = state.mine[media.id]
    val goesOn = if (media.anime != null) goesOn(media, state) else null
    LaunchedEffect(goesOn?.key) {
        if (goesOn == null || state.startsAlone != media.id) return@LaunchedEffect
        state.startsAlone = null
        state.watch(media, goesOn.key)
    }
    goesOn?.let { episode ->
        GlassButton({ state.watch(media, episode.key) }, main = true) {
            Icon(Icons.PlayArrow, contentDescription = null, Modifier.size(20.dp))
            Text(text(R.string.continue_episode, episode.number, "", "").trim())
        }
    }
    if (media.isNovel) ReadNovel(media, state) else if (media.manga != null) ReadOn(media, state)
    if (state.account != null && mine != null) {
        ListButton({ state.edit(media) }) {
            Icon(if (mine.status == null) Icons.Add else Icons.Edit, contentDescription = null, Modifier.size(18.dp))
            val words = mine.status?.let { statusName(it, media) + if (mine.progress > 0) "  ${mine.progress} / ${media.totalProgress() ?: "?"}" else "" }
            Text(words ?: text(R.string.add_list))
        }
        if (canAdvance(mine, media)) GlassButton({ state.advance(media) }) { Text("+1") }
        GlassButton({ state.toggleFavourite(media) }) {
            HeartIcon(mine.favourite, MaterialTheme.colorScheme.onSurface)
            mine.favourites?.let { Text("%,d".format(it), Modifier.rolls(it)) }
        }
    }
    media.trailer?.takeIf { InfoSection.TRAILER in state.titleParts }?.let { video ->
        GlassButton({ browser.openUri("https://www.youtube.com/watch?v=$video") }) {
            Icon(Icons.Play, contentDescription = null, Modifier.size(18.dp))
            Text(text(R.string.trailer))
        }
    }
    media.shareLink?.let { address ->
        GlassButton({ browser.openUri(address) }) {
            Icon(Icons.Browser, contentDescription = null, Modifier.size(18.dp))
            Text(text(R.string.view_on_anilist))
        }
        GlassButton({
            windowSystem.copy(address)
            snackString(text(R.string.copied_to_clipboard))
        }) {
            Icon(Icons.Browser, contentDescription = null, Modifier.size(18.dp))
            Text(text(R.string.share))
        }
    }
}
