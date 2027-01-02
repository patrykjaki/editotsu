package ani.dantotsu.desktop

import androidx.compose.ui.graphics.toPixelMap
import ani.dantotsu.connections.anilist.AnilistMutations.PostResult
import ani.dantotsu.util.MarkdownFormat
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.geometry.Rect
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.PrefManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.connections.anilist.api.UserAvatar
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.media.Media
import ani.dantotsu.media.NewsItem
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.mangaupdates.MangaAnimeUtil
import ani.dantotsu.animethemes.*
import androidx.compose.foundation.lazy.LazyColumn
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentLinkedQueue
import javax.imageio.ImageIO
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob

private const val SCALE = 1.5f

/** Everything of a page on the thread that draws it, as in a window, also what waited for a time. */
internal object Turns : CoroutineDispatcher() {
    private val waiting = ConcurrentLinkedQueue<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }
    fun take() { while (true) (waiting.poll() ?: return).run() }
}

fun main(args: Array<String>) {
    val to = File(args[0]).apply { mkdirs() }
    AndroidLayer.start(File(args[1]))
    PrefManager.setCustomVal("desktop_first_start_done", true)
    val state = AppState(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    check(state.account == null)
    val look = Look("OCEAN", Look.DARK, black = false)
    state.change(look)

    if (args.getOrNull(2) == "banner") {
        banner(to, state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "suggestions") {
        windowsSuggestions(to, state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "windows") {
        windowsParts(to)
        windowsLook(to, state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "discussions") { discussionCheck(to, state); exitProcess(0) }
    if (args.getOrNull(2) == "social") { socialCheck(to, state); exitProcess(0) }
    if (args.getOrNull(2) == "alerts-stories") { alertsStoriesCheck(to, File(args[1]), state); exitProcess(0) }
    if (args.getOrNull(2) == "page-swipes") { pageSwipes(to, state); exitProcess(0) }
    if (args.getOrNull(2) == "preview") { previewCheck(to, state); exitProcess(0) }
    if (args.getOrNull(2) == "input") { inputCheck(state); exitProcess(0) }
    if (args.getOrNull(2) == "matches") { checkMatches(state); exitProcess(0) }
    if (args.getOrNull(2) == "pull") {
        val pull = Pull()
        pull.start(false)
        check(!pull.move(0f, 160f) && !pull.release(false))
        pull.start(true)
        check(!pull.move(20f, 10f) && !pull.move(0f, 160f) && !pull.release(false))
        pull.start(true)
        check(pull.move(0f, 147f) && !pull.release(false))
        pull.start(true)
        check(pull.move(0f, 150f) && !pull.release(true))
        pull.start(true)
        check(pull.move(1f, 160f) && pull.move(0f, -30f) && !pull.release(false))
        pull.start(true)
        check(pull.move(0f, 48f) && pull.move(1f, 100f) && pull.release(false) && !pull.release(false))
        println("ok: pull at top, axis lock, threshold, cancellation, reversal and single release")
        exitProcess(0)
    }
    if (args.getOrNull(2) == "journeys") {
        journeys(to, File(args[1]), state)
        cardJourneys(to, File(args[1]), state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "keeps") {
        fun shown(key: String, number: String, title: String, story: String?) = ani.dantotsu.media.anime.WatchTitle.Shown(key, number, title, story, null, null, null, false, true, false, true)
        val known = shown("Episode 12", "12", "The True Nature of the Curse", "A strange dream.")
        val still = { all: List<ani.dantotsu.media.anime.WatchTitle.Shown>, key: String -> ani.dantotsu.desktop.player.stillKnown(all, key, known) }
        check(still(emptyList(), known.key) == known) { "the episode is gone while another source is asked" }
        val bare = still(listOf(shown("11", "11", "11", null), shown("12", "12", "12", null)), known.key)
        check(bare?.key == "12" && bare.title == known.title && bare.story == known.story) { "another source takes the episode's story" }
        val other = shown("13", "13", "The Challengers", null)
        check(still(listOf(other), "13") == other) { "another episode has the last one's story" }
        println("the episode stays known")
        exitProcess(0)
    }
    if (args.getOrNull(2) == "smooth") {
        smoothness(state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "swipe") {
        swipe(to, state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "faces") {
        faces(to, state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "account-panel") {
        accountPanelPreview(to, File(args[1]), state)
        exitProcess(0)
    }
    if (args.getOrNull(2) == "songs-page") { songsPageCheck(to, File(args[1]), state); exitProcess(0) }
    if (args.getOrNull(2) == "tracking") {
        trackingCheck(to, File(args[1]), state)
        exitProcess(0)
    }

    /** Far enough into the animations that everything has arrived. */
    fun draw(name: String, width: Int, height: Int, system: String = "mac", frames: Int = 90, content: @Composable () -> Unit) {
        val context = if (args.getOrNull(2) in listOf("arrange", "reads", "storage", "downloads", "preferences", "help", "posts", "bulk", "title-info", "covers")) Turns else Dispatchers.Unconfined
        val scene = ImageComposeScene((width * SCALE).toInt(), (height * SCALE).toInt(), Density(SCALE), coroutineContext = context) {
            EditotsuTheme(state.look, mac = system == "mac", fluent = system == "windows", gtkFont = FontFamily.Default.takeIf { system == "linux" }) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content) }
        }
        repeat(frames) {
            if (context === Turns) Turns.take()
            scene.render(it * 3_000_000_000L / frames).close()
            Thread.sleep(360L / frames)
        }
        val picture = scene.render(3_000_000_000L)
        to.resolve("$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
        scene.close()
        println("drew $name")
    }

    if (args.getOrNull(2) == "mac-display") { macDisplayCheck(to); exitProcess(0) }
    if (args.getOrNull(2) == "storage") { storageCheck(File(args[1]), state) { n, w, h, body -> draw(n, w, h, frames = 24, content = body) }; exitProcess(0) }
    if (args.getOrNull(2) == "source-picker") { sourcePickerCheck(state) { n, w, h, body -> draw(n, w, h, frames = 18, content = body) }; exitProcess(0) }
    if (args.getOrNull(2) == "covers") {
        val releasing = text(ani.dantotsu.R.string.status_releasing)
        val finished = text(ani.dantotsu.R.string.status_finished)
        val posters = (1..4).map { id -> File(args[1], "cover-shape-$id.png").apply { writeBytes(testCover(31 + id % 3)) }.absolutePath }
        val row = listOf(
            Media(anime = Anime(totalEpisodes = 24, nextAiringEpisode = 15), id = 701, name = "Flowers After Rain", nameRomaji = "Flowers After Rain", userPreferredName = "Flowers After Rain",
                isAdult = false, status = releasing, cover = posters[0], meanScore = 84),
            Media(anime = Anime(totalEpisodes = 12), id = 702, name = "The Long Way Home", nameRomaji = "The Long Way Home", userPreferredName = "The Long Way Home",
                isAdult = false, status = finished, cover = posters[1], meanScore = 79),
            Media(anime = Anime(totalEpisodes = 24, nextAiringEpisode = 10), id = 703, name = "Two moons", nameRomaji = "Two moons", userPreferredName = "Two moons",
                isAdult = false, status = releasing, cover = posters[2], userStatus = "CURRENT", userProgress = 4, userScore = 90),
            Media(manga = Manga(totalChapters = 140), id = 704, name = "Winter Harbor", nameRomaji = "Winter Harbor", userPreferredName = "Winter Harbor",
                isAdult = false, status = releasing, cover = posters[3], meanScore = 88),
        )
        // Each choice says something else, and nothing is left of the count when it is off.
        val watched = row.first { it.userStatus == "CURRENT" }
        check(progress(watched, ani.dantotsu.media.CoverCountMode.OFF) == null) { "the count is off and still under the title" }
        listOf(ani.dantotsu.media.CoverCountMode.BELOW, ani.dantotsu.media.CoverCountMode.NEW).forEach {
            check(progress(watched, it)?.words == countWords(watched)) { "$it has no count under the title" }
        }
        draw("covers-count", 980, 1300, frames = 20) {
            Column(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
                ani.dantotsu.media.CoverCountMode.entries.forEach { count ->
                    CompositionLocalProvider(LocalTaste provides Taste(count = count)) { CoverRow(count.name, row, "covers-count-$count", { _, _ -> }) }
                }
            }
        }
        for (mode in listOf(Look.DARK, Look.LIGHT)) {
            val tag = if (mode == Look.DARK) "dark" else "light"
            state.change(look.copy(mode = mode))
            draw("covers-$tag", 980, 980, frames = 20) {
                Column(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
                    ani.dantotsu.media.CoverShape.entries.forEach { shape ->
                        CompositionLocalProvider(LocalTaste provides Taste(shape = shape, count = ani.dantotsu.media.CoverCountMode.COVER)) {
                            CoverRow(text(shape.label), row, "covers-$tag-$shape", { _, _ -> })
                        }
                    }
                }
            }
        }
        state.change(look)
        draw("covers-windows-dark", 980, 340, system = "windows", frames = 20) {
            CompositionLocalProvider(LocalTaste provides Taste(shape = ani.dantotsu.media.CoverShape.SOFT, count = ani.dantotsu.media.CoverCountMode.COVER)) {
                Column(Modifier.fillMaxSize()) {
                    CoverRow(text(ani.dantotsu.media.CoverShape.SOFT.label), row, "covers-win", { _, _ -> })
                }
            }
        }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "title-info") {
        val cover = File(args[1], "poster-info.png").apply { writeBytes(testCover(31)) }.absolutePath
        val banner = File(args[1], "banner-info.png").apply { writeBytes(testCover(32)) }.absolutePath
        val followers = arrayListOf(
            ani.dantotsu.profile.User(id = 10, name = "Aoi", pfp = cover, banner = "", status = "CURRENT", score = 90f, progress = 64, totalEpisodes = 140),
            ani.dantotsu.profile.User(id = 11, name = "Ren", pfp = null, banner = "", status = "COMPLETED", score = 0f, progress = 140, totalEpisodes = 140),
            ani.dantotsu.profile.User(id = 12, name = "Sora", pfp = banner, banner = "", status = "PLANNING", score = 0f, progress = 0, totalEpisodes = 140),
        )
        val manga = Media(
            manga = Manga(totalChapters = 140, totalVolumes = 15),
            id = 501,
            name = "Flowers After Rain",
            nameRomaji = "Ame no Ato no Hana",
            userPreferredName = "Flowers After Rain",
            isAdult = false,
            status = "RELEASING",
            cover = cover,
            banner = banner,
            meanScore = 84,
            popularity = 12400,
            favourites = 1890,
            format = "MANGA",
            description = "A quiet story about two friends rebuilding an old bookshop by the harbor.",
            genres = arrayListOf("Drama", "Slice of Life"),
            users = followers,
            relations = arrayListOf(),
        )
        state.put("account", Account("Reader", cover, null, 20, 12))
        state.details[manga.id] = Load.Done(manga)
        state.mine[manga.id] = Mine(manga)
        state.adaptations[manga.id] = Load.Done(
            MangaAnimeUtil.AnimeAdaptation(
                hasAdaptation = true,
                animeStart = "Vol 1, Chap 1 (S1) / Vol 7, Chap 59 (S2)",
                animeEnd = "Vol 7, Chap 58 (S1) / Vol 12, Chap 104 (S2)",
            ),
        )
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        state.news[manga.id] = Load.Done(
            listOf(
                NewsItem("\"Flowers After Rain\" Season 3 Announced with Teaser Visual", "https://www.animenewsnetwork.com/news/2027-01-01/season-3", java.util.Date(now - 3 * 60 * 60 * 1000)),
                NewsItem("Official PV 2 Released", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", java.util.Date(now - 2 * day)),
                NewsItem("Author shares new harbor illustration for volume 15", "https://x.com/official/status/12345", java.util.Date(now - 40 * day)),
                NewsItem("Special anthology booklet announced", "https://natalie.mu/comic/news/999", null),
            ),
        )
        // Sections for manga: CHAPTERS(0), COMMENTS(1), NEWS(2), CAST(3), RELATED(4)
        state.sections[manga.id] = 2
        if (!state.panel.isOpen(PanelOf.TITLE)) state.panel.toggle(PanelOf.TITLE)
        draw("title-info-dark", 1440, 900, frames = 25) { TitlePage(state, Opened.Title(manga, "test")) }
        state.change(look.copy(mode = Look.LIGHT))
        draw("title-info-light", 1440, 900, frames = 25) { TitlePage(state, Opened.Title(manga, "test")) }

        // Empty / failed news and absent adaptation + signed-out followers
        state.news[manga.id] = Load.Failed("offline")
        state.adaptations[manga.id] = Load.Done(MangaAnimeUtil.AnimeAdaptation(hasAdaptation = false))
        state.put("account", null)
        draw("title-info-empty-light", 1440, 900, frames = 20) { TitlePage(state, Opened.Title(manga, "test")) }
        state.change(look)
        draw("title-info-empty-dark", 1440, 900, frames = 20) { TitlePage(state, Opened.Title(manga, "test")) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "bulk") {
        val titles = (1..4).map { id ->
            val title = listOf("Flowers After Rain", "The Long Way Home", "Two moons", "Winter")[id - 1]
            val cover = File(args[1], "poster-$id.png").apply { writeBytes(testCover(31 + id % 3)) }
            Media(anime = Anime(totalEpisodes = 12), id = id, name = title, nameRomaji = title, userPreferredName = title,
                isAdult = false, userStatus = "CURRENT", userProgress = id, cover = cover.absolutePath, userScore = if (id == 2) 85 else 0)
        }
        val batch = titles.map { Advance(it, Mine(it)) }
        kotlinx.coroutines.runBlocking {
            val writes = mutableListOf<Int>()
            val queue = BulkProgress(this, 25) { entries -> writes += entries.map { it.media.id } }
            queue.schedule(batch)
            check(queue.undo())
            kotlinx.coroutines.delay(60)
            check(writes.isEmpty())
            queue.schedule(batch.take(1))
            check(queue.pending.size == 1 && queue.undo())
            kotlinx.coroutines.delay(60)
            check(writes.isEmpty())
            queue.schedule(batch + batch)
            queue.schedule(batch)
            kotlinx.coroutines.delay(60)
            check(writes == listOf(1, 2, 3, 4) && !queue.busy && !queue.undo())
        }
        println("Bulk undo wrote nothing and a confirmed batch wrote once per id to the fake writer")
        val lists = mapOf("Watching" to titles)
        state.put("account", Account("Reader", null, null, 2, 1))
        draw("table", 1100, 620, frames = 20) {
            ListGrids(Kind.ANIME, state, lists, "Watching", listFilters(state, Kind.ANIME, lists, "Watching"), true) {}
        }
        state.change(look.copy(mode = Look.LIGHT))
        draw("table-small", 720, 620, frames = 20) {
            ListGrids(Kind.ANIME, state, lists, "Watching", listFilters(state, Kind.ANIME, lists, "Watching"), true) {}
        }
        draw("grid", 1100, 620, frames = 20) {
            ListGrids(Kind.ANIME, state, lists, "Watching", listFilters(state, Kind.ANIME, lists, "Watching"), false) {}
        }
        val now = ZonedDateTime.now()
        val week = mapOf(now.toLocalDate() to titles.map { Airing(it, "5", now.plusMinutes(20L * it.id)) })
        state.put("week", Load.Done(week))
        state.put("home", Load.Done(listOf(
            HomeRow("Continue watching", HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING).orEmpty(), titles),
            HomeRow("Planned", "planned", titles.reversed()),
        )))
        state.mine[1] = Mine(titles.first()).copy(status = null)
        check(upcoming(week, state.mine).values.single().size == 3)
        state.mine[1] = Mine(titles.first())
        check(upcoming(week, state.mine).values.single().size == 4)
        if (!state.panel.isOpen(PanelOf.HOME)) state.panel.toggle(PanelOf.HOME)
        draw("home", 1440, 900, frames = 30) { HomePage(state) }
        state.change(look)
        draw("home-narrow", 900, 760, frames = 30) { HomePage(state) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "calendar-mine") {
        val today = ZonedDateTime.now()
        val media = Media(anime = Anime(), id = 31, name = "Band", nameRomaji = "Band", userPreferredName = "Band", isAdult = false, userStatus = "CURRENT")
        val week = (0L..6L).associate { today.toLocalDate().plusDays(it) to listOf(Airing(media, "4", today.plusDays(it))) }
        val lists = mapOf("Watching" to listOf(media))
        state.put("account", Account("Reader", null, null, 2, 1))
        state.lists[Kind.ANIME] = Load.Done(lists)
        state.mine[31] = Mine(media)
        check(calendarMine(week, state.mine, lists).values.all { it.size == 1 })
        val index = ani.dantotsu.media.calendar.CalendarDubs(setOf(31), setOf(42))
        check(index.contains(media) && index.contains(media.copy(id = 90, idMAL = 42)) && !index.contains(media.copy(id = 12)))
        state.put("calendarDubs", Load.Done(index))
        val covers = (31..33).map { id ->
            File(args[1], "poster-$id.png").apply { writeBytes(testCover(id)) }.absolutePath
        }
        val shows = week.mapValues { (date, _) ->
            (1..6).map { n ->
                val name = listOf("Flowers After Rain", "The Long Way Home", "Slow waves", "Two moons", "Winter", "Fireworks")[n - 1]
                Airing(media.copy(id = 30 + n, userPreferredName = name, cover = covers[n % 3], userProgress = 3, meanScore = 70 + n,
                    idMAL = if (n == 3) 42 else null, userStatus = if (n == 2) "CURRENT" else null),
                    "4", date.atStartOfDay(today.zone).plusHours(n * 4L - 1))
            }.take(if (date == today.toLocalDate()) 6 else date.dayOfWeek.value % 5)
        }
        draw("day", 1100, 760, frames = 12) { Week(shows, state, 0) }
        for (mode in listOf(Look.DARK, Look.LIGHT)) {
            state.change(look.copy(mode = mode))
            draw("day-artwork-$mode", 1100, 760, frames = 30) {
                androidx.compose.foundation.layout.Box {
                    Glow(covers[1])
                    Week(shows, state, 0)
                }
            }
        }
        state.change(look)
        draw("week", 1440, 800, frames = 12) { Week(shows, state, 0, true) }
        for (theme in listOf("PINK", "MONOCHROME (BETA)", Look.SYSTEM, Look.own(0xFFE0527A.toInt()))) {
            state.change(look.copy(theme = theme, black = theme == "PINK"))
            draw("day-${theme.substringBefore(' ')}", 1100, 760, frames = 12) { Week(shows, state, 0) }
        }
        state.change(look.copy(mode = Look.LIGHT))
        draw("dubbed", 720, 780, frames = 12) { Week(shows, state, 2) }
        draw("mine", 1100, 620, frames = 20) { Week(week, state, 1) }
        state.mine[31] = Mine(media).copy(status = null)
        check(state.mine.size == 1 && calendarMine(week, state.mine, lists).values.all { it.isEmpty() })
        draw("removed", 1100, 620, frames = 20) { Week(week, state, 1) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "discussion") {
        check(commentBody("||hidden|| ~!also!~ >!third!<", false) == "•••• •••• ••••")
        check(commentBody("||hidden||", true) == "hidden")
        val media = Media(anime = Anime(), id = 31, name = "Band", nameRomaji = "Band", userPreferredName = "Band", isAdult = false)
        state.put("account", Account("Reader", null, null, 2, 1))
        val fixture = CommentsState(media, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        fixture.enabled = true
        fixture.load = Load.Done(Unit)
        val one = ani.dantotsu.connections.comments.Comment(1, "demo", 31, null, "A **great** ending. ||The surprise||",
            "2027-01-01", false, 3, 5, 1, 1, "Reader", null, replyCount = 1, totalVotes = 90)
        fixture.comments.add(one)
        fixture.replies[1] = listOf(one.copy(commentId = 2, parentCommentId = 1, content = "I liked it too.", username = "Writer", tag = null))
        fixture.next = 2
        draw("discussion", 1100, 800, frames = 20) { LazyColumn { comments(fixture, state) } }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "consent") {
        check(!ani.dantotsu.connections.comments.CommentsOptIn.isEnabled())
        val base = windowSystem
        val requests = java.util.concurrent.atomic.AtomicInteger()
        windowSystem = object : WindowSystem by base {
            override fun requestAlerts() = requests.incrementAndGet() == 2
        }
        try {
            state.changeSystemAlerts(false)
            check(requests.get() == 0)
            state.changeSystemAlerts(true)
            until("denied alerts stay disabled") { !state.askingAlerts && !state.systemAlerts }
            state.changeSystemAlerts(true)
            until("explicit permission enables alerts") { !state.askingAlerts && state.systemAlerts }
            state.changeSystemAlerts(false)
            check(requests.get() == 2)
        } finally { windowSystem = base }
        state.settingsPart = Part.ACCOUNT
        draw("settings", 1100, 800, frames = 20) { SettingsPage(state) }
        val media = Media(anime = Anime(), id = 31, name = "Band", nameRomaji = "Band", userPreferredName = "Band", isAdult = false)
        val comments = CommentsState(media, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        draw("comments", 1100, 400, frames = 20) { LazyColumn { comments(comments, state) } }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "posts") {
        val draft = PostDraft()
        draft.value = TextFieldValue("Rain\nWind", TextRange(9, 0))
        draft.format(MarkdownFormat.ORDERED_LIST)
        check(draft.value.text == "1. Rain\n2. Wind")
        draft.value = TextFieldValue("Rain on the harbour", TextRange(0, 4))
        draft.format(MarkdownFormat.BOLD)
        check(draft.value.text == "**Rain** on the harbour")
        kotlinx.coroutines.runBlocking {
            check(!draft.send { error("Offline") })
            check(!draft.sending && draft.problem != null && draft.value.text.isNotBlank())
        }
        draw("status", 680, 350, frames = 16) { Column { PostEditor(draft, ani.dantotsu.R.string.composer_hint_status, { error("fixture") }) {} } }
        kotlinx.coroutines.runBlocking {
            check(draft.send { PostResult(it == "**Rain** on the harbour", "") })
            check(draft.value.text.isEmpty() && draft.problem == null)
            check(!draft.send { error("empty") })
        }
        state.put("account", Account("Reader", null, null, 2, 1))
        val post = ani.dantotsu.connections.anilist.api.Activity("TextActivity", 17, null, null, 3, "TEXT",
            status = null, progress = null, text = "Rain on the harbour", message = null, siteUrl = null, isLocked = false,
            isSubscribed = false, likeCount = 0, isLiked = false, isPinned = false, isPrivate = false,
            createdAt = (System.currentTimeMillis() / 1000).toInt(), user = ani.dantotsu.connections.anilist.api.User(id = 3, name = "Reader"),
            recipient = null, messenger = null, media = null, replies = null, likes = null)
        val listing = Listing(CoroutineScope(SupervisorJob() + Turns), { item: ani.dantotsu.connections.anilist.api.Activity -> item.id }) {
            Batch(listOf(post), false)
        }
        draw("feed", 1100, 750, frames = 25) { FeedContent(state, listing, true) }
        state.replies[17] = Load.Done(post to emptyList())
        draw("replies", 1440, 700, frames = 16) { PostPage(state, Opened.Post(17)) }
        state.change(look.copy(mode = Look.LIGHT))
        draw("reply-small", 720, 700, frames = 16) { PostPage(state, Opened.Post(17)) }
        state.replies[17] = Load.Done(post.copy(isLocked = true) to emptyList())
        draw("locked", 720, 430, frames = 16) { PostPage(state, Opened.Post(17)) }
        println("ok: selection, numbered lines, failure, retry and empty submission with fake writers")
        exitProcess(0)
    }

    if (args.getOrNull(2) == "help") {
        for (mode in listOf(Look.DARK, Look.LIGHT)) {
            state.change(look.copy(mode = mode))
            for (part in listOf(Part.FAQ, Part.CONTRIBUTORS)) {
                state.settingsPart = part
                draw("help-$mode-$part", if (mode == Look.LIGHT) 720 else 1100, 900, frames = 20) { SettingsPage(state) }
            }
        }
        draw("answer", 560, 600, frames = 12) {
            androidx.compose.foundation.layout.Column { DesktopFaq("songs") }
        }
        draw("done", 520, 530, frames = 12) { FirstStart(state, {}, SetupStep.DONE) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "preferences") {
        for (part in listOf(Part.ACCOUNT, Part.NOTIFICATIONS, Part.PRIVACY, Part.COMMENTS, Part.APPEARANCE)) {
            state.settingsPart = part
            draw("preferences-$part", 1100, 700, frames = 12) { SettingsPage(state) }
        }
        state.change(look.copy(mode = Look.LIGHT))
        state.settingsPart = null
        draw("search-privacy", 580, 280, frames = 12) {
            androidx.compose.runtime.CompositionLocalProvider(LocalApp provides state) {
                androidx.compose.foundation.layout.Column { FoundSettings("incognito") }
            }
        }
        draw("narrow", 720, 520, frames = 12) { SettingsPage(state) }
        state.settingsPart = Part.PRIVACY
        draw("privacy", 720, 520, frames = 12) { SettingsPage(state) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "setup") {
        firstStartCheck(state)
        state.change(Look(Look.SYSTEM, Look.AUTO, false))
        draw("setup-system", 620, 540, frames = 12) { FirstStart(state, {}, SetupStep.THEME) }
        for (mode in listOf(Look.DARK, Look.LIGHT)) {
            state.change(Look(Look.SYSTEM, mode, false))
            for (step in SetupStep.entries) {
                draw("setup-$mode-$step", if (mode == Look.LIGHT) 410 else 620, 540, frames = 12) { FirstStart(state, {}, step) }
            }
        }
        check(state.account == null)
        exitProcess(0)
    }

    if (args.getOrNull(2) == "cover") {
        val poster = File(args[1], "cover.png").apply { writeBytes(testCover(32)) }
        check(coverFileName(" Rain / Wind: Part 2 ") == "Rain   Wind  Part 2.png")
        org.jetbrains.skia.Image.makeFromEncoded(poster.readBytes()).use { original ->
            org.jetbrains.skia.Bitmap.makeFromImage(original).use { bitmap ->
                val decoded = javax.imageio.ImageIO.read(coverPng(bitmap).inputStream())
                check(decoded.width == 320 && decoded.height == 480)
                check(decoded.getRGB(80, 120) == javax.imageio.ImageIO.read(poster).getRGB(80, 120))
            }
        }
        println("ok: cover name and full-size PNG round trip")
        val title = "Rain on the harbour"
        for ((theme, mode) in listOf("OCEAN" to Look.DARK, "PINK" to Look.LIGHT, "MONOCHROME (BETA)" to Look.DARK,
            Look.SYSTEM to Look.DARK, Look.own(0xFFE0527A.toInt()) to Look.DARK, "SAIKOU" to Look.DARK)) {
            state.change(Look(theme, mode, black = theme == "SAIKOU"))
            draw("cover-${theme.substringBefore(' ')}", if (mode == Look.LIGHT) 720 else 1100, if (mode == Look.LIGHT) 480 else 800, frames = 20) {
                CoverViewer(poster.absolutePath, title) {}
            }
        }
        draw("cover-error", 720, 480, frames = 20) { CoverViewer(poster.absolutePath + ".missing", title) {} }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "songs") {
        PrefManager.setVal(PrefName.HideEpisodeSpoilers, true)
        val songs = SongsState(Media(anime = Anime(), id = 31, name = "Band", nameRomaji = "Band", userPreferredName = "Band", isAdult = false, userProgress = 6), CoroutineScope(SupervisorJob() + Turns), state.downloads)
        songs.load = Load.Failed("offline")
        draw("retry", 1100, 360, frames = 20) { LazyColumn { songs(songs) } }
        val versions = (1..2).map { v ->
            val video = ThemeVideoUiModel(v, "fixture-$v", 1080, true, null, null, null, false, "1080p")
            ThemeVersionUiModel(v, v, if (v == 1) "1-6" else "7-12", false, false, listOf(video))
        }
        val op = ThemeUiModel(1, "OP", 1, "OP 1", "Rain on the harbour", "Made Up Band", versions)
        val ed = op.copy(themeId = 2, type = "ED", displayTag = "ED 1", songTitle = "Lights out")
        val endings = (1..5).map { n ->
            ed.copy(themeId = n + 1, sequence = n, displayTag = "ED $n",
                songTitle = listOf("Lights out", "Slow waves", "Two moons", "Fireworks", "Winter")[n - 1],
                alternateVersions = versions.take(if (n == 1) 2 else 1).map {
                    it.copy(entryId = n * 10 + it.entryId, isSpoiler = n == 4, episodes = if (n == 3) "10-12" else it.episodes)
                })
        }
        songs.load = Load.Done(AnimeThemesData(31, "band", listOf(op), endings))
        songs.selections[2] = 2
        val selected = songs.chosen(ani.dantotsu.animethemes.ThemeQueue.choice(endings.first())!!)
        check(selected.version == 2 && selected.isEnding)
        ani.dantotsu.animethemes.ThemeFavourites.toggle(31, "Band", selected)
        check(ani.dantotsu.animethemes.ThemeFavourites.isFavourite(2))
        fun page(name: String, width: Int) = draw(name, width, 800, frames = 12) {
            androidx.compose.runtime.CompositionLocalProvider(LocalApp provides state) { LazyColumn { songs(songs) } }
        }
        page("songs", 1100)
        songs.expanded[true] = true
        for ((theme, mode) in listOf("SAIKOU" to Look.LIGHT, "MONOCHROME (BETA)" to Look.DARK, Look.SYSTEM to Look.DARK,
            Look.own(0xFFE0527A.toInt()) to Look.DARK, "PINK" to Look.DARK)) {
            state.change(Look(theme, mode, black = theme == "PINK"))
            page("songs-${theme.substringBefore(' ')}", if (mode == Look.LIGHT) 1440 else 720)
        }
        val hidden = songs.chosen(ani.dantotsu.animethemes.ThemeQueue.choice(endings[2])!!)
        check(songs.hidden(hidden))
        songs.reveal(hidden)
        check(!songs.hidden(hidden))
        draw("song-settings", 820, 400, frames = 12) {
            val screen = ani.dantotsu.settings.screens.PlayerScreen
            SettingRows(screen, screen::sections) { it.isHere && it.id.startsWith("AnimeThemes") }
        }
        val clip = File(args[1], "silent.mp4")
        ffmpeg("-f", "lavfi", "-i", "testsrc2=size=480x270:rate=24:duration=1.5", "-c:v", "libx264", clip.path)
        val local = selected.copy(url = clip.path, fallbackUrls = emptyList())
        songs.audioOnly = false
        songs.start(listOf(local.copy(url = clip.path + ".missing", fallbackUrls = listOf(clip.path)), local))
        fun awaitSong(done: () -> Boolean) {
            repeat(160) {
                Turns.take()
                if (done()) return
                Thread.sleep(50)
            }
            error("Song queue did not advance: ${songs.index}, ${songs.playing?.tag}")
        }
        awaitSong { songs.index == 1 }
        page("song-player", 1100)
        awaitSong { songs.playing == null }
        println("ok: favourite, version, shield, fallback, advance and queue end")
        exitProcess(0)
    }

    if (args.getOrNull(2) == "about") {
        checkDesktopUpdate()
        state.settingsPart = Part.ABOUT
        draw("about", 1100, 800, frames = 25) { SettingsPage(state) }
        exitProcess(0)
    }

    if (args.getOrNull(2) == "downloads") {
        try {
            offlineCheck { name, app ->
                state.change(app.look)
                draw(name, 1100, 800, frames = 25) { SettingsPage(app) }
            }
        } catch (failure: Throwable) {
            failure.printStackTrace()
            exitProcess(1)
        }
        exitProcess(0)
    }

    // Whether Java takes every class of some extensions: -Papk=one.apk:another.apk
    if (args.getOrNull(2) == "classes") {
        val extensions = File(args[1], "extensions").apply { deleteRecursively() }
        androidNames()
        ani.dantotsu.extensions.Extensions.start(extensions)
        args[3].split(':').forEach { println("added ${ani.dantotsu.extensions.Extensions.add(File(it))}") }
        everyClassHolds(File(extensions, "translated"))
        exitProcess(0)
    }
    val plays = mapOf("player" to ::player, "shares" to ::shares, "reads" to ::reads, "novels" to ::novels)[args.getOrNull(2)]
    if (plays != null) {
        val problem = runCatching { plays(to, state, { name, width, height, content -> draw(name, width, height, content = content) }) }.onFailure { it.printStackTrace() }
        exitProcess(if (problem.isSuccess) 0 else 1)
    }
    // In the mpv of this computer: -Papk=path to mpv.exe
    if (args.getOrNull(2) == "outside") {
        val problem = runCatching { outside(File(args[3]), to, state) { name, width, height, content -> draw(name, width, height, content = content) } }.onFailure { it.printStackTrace() }
        exitProcess(if (problem.isSuccess) 0 else 1)
    }
    if (args.getOrNull(2) == "stores") {
        ani.dantotsu.extensions.Extensions.start(File(args[1], "extensions").apply { deleteRecursively() })
        stores(state, look, File(args[3]), { name, width, height, content -> draw(name, width, height, content = content) })
        exitProcess(0)
    }
    fun editors() {
        val media = Media(anime = Anime(totalEpisodes = 13), id = 1, name = "Guitar Hero", nameRomaji = "Guitar Hero", userPreferredName = "Guitar Hero", isAdult = false)
        val mine = Mine("CURRENT", progress = 4, score = 80, private = false, favourite = false)
        draw("editor-wide", 1100, 760, frames = 20) { ListEditor(media, mine, state) {} }
        val long = Media(
            manga = ani.dantotsu.media.manga.Manga(totalChapters = 120, totalVolumes = 14), id = 2, name = "Guitar Hero: The Long Way Home", nameRomaji = "Guitar Hero", userPreferredName = "Guitar Hero: The Long Way Home", isAdult = false,
            userProgressVolumes = 3, notes = "Lent volume 4 to a friend.", userRepeat = 1, userStartedAt = ani.dantotsu.connections.anilist.api.FuzzyDate(2026, 9, 28),
        ).apply { inCustomListsOf = mutableMapOf("Favourites" to true, "With friends" to false) }
        draw("editor-full", 1100, 1000, frames = 20) { ListEditor(long, mine, state) {} }
        draw("editor-narrow", 390, 760, frames = 20) { CompositionLocalProvider(LocalPageStart provides 16.dp) { ListEditor(media, mine, state) {} } }
        draw("editor-linux", 1100, 760, "linux", frames = 20) { ListEditor(media, mine, state) {} }
        draw("editor-windows", 1100, 760, "windows", frames = 20) { ListEditor(media, mine, state) {} }
    }
    if (args.getOrNull(2) == "editor") {
        editors()
        exitProcess(0)
    }
    // The panel beside a title: its facts, then the order of a long series with the title in its middle.
    if (args.getOrNull(2) == "panel") {
        ani.dantotsu.extensions.Extensions.start(File(args[1], "extensions").apply { deleteRecursively() })
        fun settle(ready: () -> Boolean) = repeat(60) { if (!ready()) Thread.sleep(250) }
        fun title(id: Int): Media {
            state.openTitle(id, "none")
            settle { state.details[id] is Load.Done }
            state.opened.clear()
            return (state.details.getValue(id) as Load.Done).value
        }
        fun page(name: String, media: Media, width: Int = 1300) = draw(name, width, 800, frames = 25) { TitlePage(state, Opened.Title(media, "none")) }
        check(state.panel.isOpen(PanelOf.TITLE))
        val band = title(5680)
        check(state.showsOrder(band)) { "a title with a sequel begins with its facts" }
        state.ordersInPanel = false
        page("panel-facts", band)
        draw("title-mac", 1180, 760) { TitlePage(state, Opened.Title(band, "none")) }
        draw("title-windows", 1100, 760, "windows") { TitlePage(state, Opened.Title(band, "none")) }
        draw("title-linux", 1100, 760, "linux") { TitlePage(state, Opened.Title(band, "none")) }
        val giants = title(16498)
        state.loadWatchOrder(giants)
        settle { state.watchOrders[giants.id] is Load.Done }
        val orders = (state.watchOrders[giants.id] as Load.Done).value
        check(orders.isNotEmpty() && orders.all { it.items.count { item -> item.isCurrent } == 1 }) { "the title isn't in its own order" }
        state.ordersInPanel = null
        check(state.showsOrder(giants))
        val loaded = state.watchOrders.getValue(giants.id)
        state.watchOrders[giants.id] = Load.Failed(text(ani.dantotsu.R.string.watch_order_failed))
        // Only drawn, the page itself asks again at once.
        draw("panel-order-failed", 280, 400) { Loaded(state.watchOrders[giants.id], {}, place = { InPanel(it) }) {} }
        state.watchOrders[giants.id] = loaded
        // As someone who saw the first two parts.
        state.watchOrders[giants.id] = Load.Done(orders.map { order -> order.copy(items = order.items.mapIndexed { index, it -> if (index in listOf(0, 4)) it.copy(listStatus = "COMPLETED") else it }) })
        // Signed in and in the middle of it.
        state.put("account", Account("guitarhero", null, null, 1240, 310))
        state.mine[giants.id] = Mine("CURRENT", progress = 4, score = 80, private = false, favourite = true, favourites = 39_000)
        page("panel-order", giants)
        draw("editor-art", 1100, 760, frames = 25) { ListEditor(giants, state.mine.getValue(giants.id), state) {} }
        state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
        state.ordersInPanel = false
        page("panel-manga-light", title(30002))
        exitProcess(0)
    }
    // The whole window from its usual size down to the smallest one.
    if (args.getOrNull(2) == "sizes") {
        ani.dantotsu.extensions.Extensions.start(File(args[1], "extensions").apply { deleteRecursively() })
        fun window(name: String) = listOf(1180 to 760, 1000 to 650, 820 to 560, 640 to 480).forEach { (width, height) -> draw("$name-$width", width, height, frames = 20) { App(state, systemSidebar = false) } }
        state.select(Tab.ANIME)
        repeat(60) { if (state.rows[Kind.ANIME] !is Load.Done) Thread.sleep(250) }
        window("anime")
        state.openTitle(5680, "none")
        repeat(60) { if (state.details[5680] !is Load.Done) Thread.sleep(250) }
        window("title")
        exitProcess(0)
    }
    if (args.getOrNull(2) == "title") {
        val extensions = File(args[1], "extensions").apply { deleteRecursively() }
        ani.dantotsu.extensions.Extensions.start(extensions)
        fun title(id: Int, name: String) = Media(anime = Anime(), id = id, name = name, nameRomaji = name, userPreferredName = name, isAdult = false).also {
            state.open(it, "none")
            state.opened.removeLast()
            repeat(40) { _ -> if (state.details[id] !is Load.Done) Thread.sleep(250) }
            state.mine[id] = Mine("CURRENT", progress = 4, score = 80, private = false, favourite = false)
        }
        fun page(name: String, media: Media, width: Int = 1300, height: Int = 1500, start: androidx.compose.ui.unit.Dp? = null) =
            draw(name, width, height) { CompositionLocalProvider(LocalPageStart provides (start ?: LocalPageStart.current)) { TitlePage(state, Opened.Title(media, "none")) } }
        val band = title(5680, "K-ON!")
        val full = (state.details.getValue(band.id) as Load.Done).value
        state.episodesOf(full)
        Thread.sleep(6000)
        page("title-no-extension", band)
        // An earlier search leads to the title it ended at, also after a restart, and to words only where no title is known for them.
        val history = PrefManager.getVal<List<ani.dantotsu.media.SearchHistory>>(PrefName.SortedAnimeSH)
        PrefManager.setVal(PrefName.SortedAnimeSH, listOf("light music club", "zzqq").map { ani.dantotsu.media.SearchHistory(it, System.currentTimeMillis()) })
        FoundTitles.remember("light music club", full)
        state.suggest("")
        check(state.suggestions.any { it.title?.id == band.id && it.words.isEmpty() }) { "an old search doesn't open its title: ${state.suggestions}" }
        check(state.suggestions.none { it.words == "light music club" } && state.suggestions.any { it.words == "zzqq" })
        state.suggest("light mus")
        check(state.suggestions.first().title?.id == band.id) { "typing its beginning doesn't offer it: ${state.suggestions}" }
        state.take(0)
        check((state.opened.lastOrNull() as? Opened.Title)?.media?.id == band.id)
        state.opened.removeLast()
        PrefManager.setVal(PrefName.SortedAnimeSH, history)
        println("old searches open their titles")
        args.getOrNull(3)?.takeIf { it.isNotEmpty() }?.let { apk ->
            println("added " + ani.dantotsu.extensions.Extensions.add(File(apk)))
            state.episodesOf(full).follow(ani.dantotsu.extensions.Extensions.anime.value)
            repeat(60) { if (state.episodesOf(full).state.value.from.search == ani.dantotsu.media.SourceSearch.RUNNING) Thread.sleep(500) }
            state.episodesOf(full).state.value.let { println("${it.from.search}, ${it.episodes.size} episodes, playable ${it.episodes.count { one -> one.playable }}, next ${state.episodesOf(full).next(4)}") }
            page("title-extension", band)
            state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
            page("title-narrow", band, 390, 1500, 16.dp)
            page("title-light", band)
            state.settingsPart = Part.EXTENSIONS
            draw("extensions", 1180, 500) { SettingsPage(state) }
            state.change(look)
        }
        state.sections[band.id] = 2
        page("title-related", band, height = 1000)
        val long = title(21, "ONE PIECE")
        state.episodesOf((state.details.getValue(long.id) as Load.Done).value)
        Thread.sleep(8000)
        page("title-long", long)
        exitProcess(0)
    }

    // Hard edges and strong colours: squares and stripes would show here first.
    val hard = File.createTempFile("hard", ".png").apply { deleteOnExit() }
    ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB).apply {
        createGraphics().run {
            listOf(Color.ORANGE, Color.BLUE, Color.RED, Color.GREEN, Color.WHITE, Color.MAGENTA, Color.BLACK, Color.CYAN).forEachIndexed { at, one ->
                color = one
                fillRect(at % 4 * 100, at / 4 * 100, 100, 100)
            }
        }
    }, "png", hard)
    draw("glow", 1180, 780) { Glow(hard.toURI().toString()) }
    draw("waiting", 1180, 780) { Glow(hard.toURI().toString()); WaitingRows() }
    val dark = File.createTempFile("dark", ".png").apply { deleteOnExit() }
    ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB).apply { createGraphics().run { color = Color(70, 45, 95); fillRect(0, 0, 400, 200) } }, "png", dark)
    draw("banner-dark", 900, 460) { Banner(dark.toURI().toString(), BANNER_HEIGHT, rememberLazyListState()) {} }
    if (args.getOrNull(2) == "arrange") {
        state.settingsPart = Part.HOME
        draw("arrange", 1180, 1500, frames = 20) { SettingsPage(state) }
        draw("arrange-linux", 1180, 1500, system = "linux", frames = 20) { SettingsPage(state) }
        draw("arrange-parts", 1180, 900) { SettingsPage(state); TitlePartsSheet(state) {} }
        state.arrange(listOf(Tab.HOME, Tab.FEED, Tab.ANIME, Tab.ANIME_LIST))
        draw("arrange-win", 1180, 900, system = "windows", frames = 20) { CompositionLocalProvider(LocalTitleBar provides TitleBar(ours = true)) { App(state, systemSidebar = false) } }
        SidebarTabs.reset(); state.readTabs()
        draw("arrange-win-usual", 1180, 700, system = "windows", frames = 20) { CompositionLocalProvider(LocalTitleBar provides TitleBar(ours = true)) { App(state, systemSidebar = false) } }
        exitProcess(0)
    }
    if (args.getOrNull(2) == "sources") {
        ani.dantotsu.settings.screens.SettingsScreens.all = listOf(SourcesHere)
        state.settingsPart = Part.SOURCES
        draw("sources-off", 1180, 760, frames = 20) { SettingsPage(state) }
        ani.dantotsu.settings.saving.PrefManager.setVal(ani.dantotsu.settings.saving.PrefName.TorrentEnabled, true)
        draw("sources-on", 1180, 1000, frames = 20) { SettingsPage(state) }
        draw("sources-all", 900, 900, frames = 20) { Column(Modifier.padding(32.dp)) { FoundSettings("torrent") } }
        draw("sources-win", 1180, 760, system = "windows", frames = 20) { Column(Modifier.padding(32.dp)) { FoundSettings("proxy") } }
        draw("proxy", 1180, 760, frames = 30) { ProxySheet {} }
        draw("agent", 1180, 760, frames = 30) { UserAgentSheet {} }
        draw("own", 1180, 760, frames = 30) { OwnTorrentSheet(state, AsksForOwnTorrent()) {} }
        SourcesHere.question = SourcesHere.Question.RESTART
        draw("restart", 1180, 760, frames = 30) { SettingsPage(state) }
        exitProcess(0)
    }
    if (args.getOrNull(2) == "options") {
        state.settingsPart = Part.APPEARANCE
        draw("looks", 1180, 1500, frames = 20) { SettingsPage(state) }
        state.change(look.copy(theme = Look.own(0xFFE0527A.toInt())))
        draw("looks-own", 1180, 1500, system = "windows", frames = 20) { SettingsPage(state) }
        state.change(look)
        val some = (1..7).map { val name = listOf("Guitar Hero", "A very long name that needs two whole lines", "Blue")[it % 3]; Media(anime = ani.dantotsu.media.anime.Anime(), id = it, name = name, nameRomaji = name, userPreferredName = name, isAdult = false).apply { meanScore = 60 + it * 4; userProgress = it } }
        for ((name, taste) in listOf("usual" to Taste(), "round" to Taste(shape = ani.dantotsu.media.CoverShape.ROUND, size = ani.dantotsu.media.CoverSize.LARGE),
            "square" to Taste(shape = ani.dantotsu.media.CoverShape.SQUARE, size = ani.dantotsu.media.CoverSize.SMALL, titles = false, score = false))) {
            draw("covers-$name", 1180, 360, frames = 30) { CompositionLocalProvider(LocalTaste provides taste) { Column { CoverRow("Recently updated", some, "x", { _, _ -> }) } } }
        }
        state.settingsPart = Part.DATA
        draw("data", 1180, 800, frames = 20) { SettingsPage(state) }
        draw("data-backup", 1180, 800) { SettingsPage(state); BackupSheet {} }
        val saved = File(args[0]).resolve("Editotsu_2027-01-01.ani").apply { writeBytes(ani.dantotsu.settings.data.BackupFile.create(ani.dantotsu.settings.saving.internal.BackupSection.entries.toSet(), null)) }
        draw("data-restore", 1180, 800) { SettingsPage(state); RestoreSheet(saved) {} }
        saved.delete()
        state.settingsPart = Part.PLAYER
        draw("player-options", 1180, 3900, frames = 20) { SettingsPage(state) }
        draw("player-options-win", 1180, 1500, system = "windows", frames = 20) { SettingsPage(state) }
        draw("player-options-linux", 1180, 1500, system = "linux", frames = 20) { SettingsPage(state) }
        draw("player-options-narrow", 390, 1500, frames = 20) { CompositionLocalProvider(LocalPageStart provides 16.dp) { SettingsPage(state) } }
        draw("player-options-found", 900, 700, frames = 20) { Column(Modifier.padding(32.dp)) { FoundSettings("subtitle") } }
        draw("colour", 900, 700, frames = 40) { ColourSheet("Subtitle background", androidx.compose.ui.graphics.Color(0xB3406080), clear = true, {}) {} }
        exitProcess(0)
    }
    val onlyHome = args.getOrNull(2) == "home"
    if (!onlyHome) {
        draw("settings-wide", 1180, 760) { SettingsPage(state) }
        draw("settings-narrow", 390, 700) { CompositionLocalProvider(LocalPageStart provides 16.dp) { SettingsPage(state) } }
        state.change(look.copy(theme = Look.SYSTEM))
        draw("settings-system", 1180, 760) { SettingsPage(state) }
        state.change(look.copy(theme = Look.SYSTEM, mode = Look.LIGHT))
        draw("settings-system-light", 1180, 760) { SettingsPage(state) }
        state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
        draw("settings-light", 1200, 600) { SettingsPage(state) }
        settingsChange(to, state)
        if (args.getOrNull(2) == "settings") exitProcess(0)
        state.change(look)
        if (args.getOrNull(2) != "filters") editors()
    }
    state.searchAnywhere("guitar", SearchIn.ALL)
    Thread.sleep(4000)
    draw("search-all", 1300, 860) { SearchPage(state, ownField = false) }
    if (!onlyHome) {
        state.browse(Kind.ANIME)
        state.filter(state.filters.copy(genres = mutableListOf("Music"), excludedGenres = mutableListOf("Drama"), season = "FALL"))
        state.loadGenres()
        Thread.sleep(4000)
        draw("search-panel", 1300, 860) { SearchPage(state, ownField = false) }
        draw("search-over-closed", 900, 700) { SearchPage(state, ownField = false) }
        state.togglePanel()
        draw("search-over-open", 900, 700) { SearchPage(state, ownField = false) }
        state.change(look.copy(theme = "SAIKOU", mode = Look.DARK))
        draw("search-panel-saikou", 1300, 860) { SearchPage(state, ownField = false) }
        state.change(look.copy(theme = "SAIKOU", mode = Look.LIGHT))
        draw("search-panel-light", 1300, 860) { SearchPage(state, ownField = false) }
        if (args.getOrNull(2) == "filters") exitProcess(0)
        state.change(look)
    }
    if (onlyHome) {
        state.browse(Kind.ANIME)
        for (wait in 1..40) { if (state.found?.load is Load.Done) break; Thread.sleep(250) }
    }
    val titles = (state.found?.load as? Load.Done)?.value.orEmpty()
    titles.forEachIndexed { index, it -> it.userProgress = index + 2 }
    draw("home-continue", 1300, 330) { Column { ContinueRow("Continue watching", titles, { _, _ -> }) } }
    draw("hover-card", 300, 340) { Column { Facts(titles.first(), state) } }
    // What only a signed in person sees, with titles from the search in place of their own.
    titles.forEachIndexed { index, it -> it.userStatus = if (index % 3 == 0) "PLANNING" else "CURRENT" }
    val now = ZonedDateTime.now()
    state.put("account", Account("guitarhero", null, null, 1240, 310))
    state.put("home", Load.Done(listOf(
        HomeRow("Continue watching", HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING).orEmpty(), titles.take(8)), HomeRow("Planned", "planned", titles.drop(8)),
    )))
    state.put("week", Load.Done((0L..3L).associate { day -> now.toLocalDate().plusDays(day) to titles.drop(day.toInt() * 3).take(3).map { Airing(it, "4", now.plusDays(day)) } }))
    state.lists[Kind.ANIME] = Load.Done(linkedMapOf("Watching" to titles.take(9), "Completed" to titles.drop(9), "Planned" to titles.takeLast(2)))
    if (!state.panel.isOpen(PanelOf.HOME)) state.panel.toggle(PanelOf.HOME)
    if (!state.panel.isOpen(PanelOf.LIST)) state.panel.toggle(PanelOf.LIST)
    draw("home-wide", 1440, 900, frames = 30) { HomePage(state) }
    for (top in listOf(HomeTop.PROFILE, HomeTop.NONE)) { state.choose(top); draw("home-top-${top.id}", 1180, 760, frames = 30) { HomePage(state) } }
    state.choose(HomeTop.WATCHING)
    draw("home-windows", 1180, 760, "windows", frames = 30) { HomePage(state) }
    draw("home-linux", 1180, 760, "linux", frames = 30) { HomePage(state) }
    state.change(look.copy(theme = "PINK", mode = Look.LIGHT))
    draw("home-light", 900, 760, frames = 30) { HomePage(state) }
    if (args.getOrNull(2) == "home") exitProcess(0)
    draw("list-wide", 1440, 900) { ListPage(Kind.ANIME, state) }
    draw("list-narrow", 900, 700) { ListPage(Kind.ANIME, state) }
    state.filterList(Kind.ANIME, state.listFilters.getValue(Kind.ANIME).copy(query = "nothing is called this"))
    draw("list-nothing", 1440, 500) { ListPage(Kind.ANIME, state) }
    state.filterList(Kind.ANIME, state.listFilters.getValue(Kind.ANIME).copy(query = ""))
    state.put("account", null)
    // Pressed between two pictures: the mark has to be on its way in one of them.
    var chosen by mutableStateOf(0)
    val pills = ImageComposeScene(1200, 72, Density(SCALE)) {
        EditotsuTheme(state.look, mac = true) { Surface { Pills(listOf("Watching" to 12, "Completed" to 340, "Planned" to 80, "Paused" to 4), chosen, Modifier.padding(8.dp)) { chosen = it } } }
    }
    repeat(5) { pills.render(it * 16_000_000L).close() }
    chosen = 2
    listOf(6, 9, 12, 40).forEach { at ->
        repeat(3) { pills.render((at * 16 + it) * 1_000_000L).close() }
        to.resolve("pills-$at.png").writeBytes(checkNotNull(pills.render((at * 16 + 4) * 1_000_000L).encodeToData()).bytes)
    }
    pills.close()
    // Two fingers on a trackpad: many small pushes, then none. Everything has to stop at a picture.
    fun push(name: String, x: Float, y: Float, by: Float, go: (suspend () -> Unit)? = null, content: @Composable () -> Unit) {
        val letGo = mutableStateOf(false)
        val scene = ImageComposeScene((1180 * SCALE).toInt(), (520 * SCALE).toInt(), Density(SCALE), coroutineContext = Dispatchers.Unconfined) {
            EditotsuTheme(state.look, mac = true) { Surface(Modifier.fillMaxSize(), content = content) }
            if (letGo.value) LaunchedEffect(Unit) { go?.invoke() }
        }
        var at = 0L
        fun frames(count: Int) = repeat(count) {
            at += 16_000_000L
            scene.render(at).close()
            Thread.sleep(8)
        }
        frames(60)
        repeat(12) {
            scene.sendPointerEvent(PointerEventType.Scroll, Offset(x, y), scrollDelta = Offset(by, 0f), timeMillis = at / 1_000_000)
            frames(1)
        }
        to.resolve("$name-pushed.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
        letGo.value = true
        frames(140)
        to.resolve("$name-stopped.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
        scene.close()
    }
    val row = LazyListState()
    push("row", 900f, 200f, 0.9f) { ArrowRow(200.dp, row) { items(40) { Box(Modifier.size(140.dp, 200.dp).background(MaterialTheme.colorScheme.primary)) } } }
    println("row stopped at ${row.firstVisibleItemIndex}, off by ${row.layoutInfo.visibleItemsInfo.minOf { abs(it.offset) }}")
    check(row.firstVisibleItemIndex + row.firstVisibleItemScrollOffset > 0) { "the row did not move" }
    check(row.layoutInfo.visibleItemsInfo.any { it.offset == 0 }) { "the row stopped between two pictures" }
    // Pushed hard and let go of: it goes on by itself, and still stops at a picture.
    val thrown = LazyListState()
    push("thrown", 900f, 200f, 0.9f, go = { thrown.settle(3000f, calm = false) }) { ArrowRow(200.dp, thrown) { items(40) { Box(Modifier.size(140.dp, 200.dp).background(MaterialTheme.colorScheme.primary)) } } }
    println("thrown to ${thrown.firstVisibleItemIndex}")
    check(thrown.firstVisibleItemIndex > row.firstVisibleItemIndex + 3) { "the push was lost" }
    check(thrown.layoutInfo.visibleItemsInfo.any { it.offset == 0 }) { "the thrown row stopped between two pictures" }
    if (args.getOrNull(2) == "rows") exitProcess(0)
    if (args.getOrNull(2) == "notes") {
        // Cards as narrow as the calendar makes them at 100 %, and smaller. The longest line has to fit.
        push("notes", 1f, 1f, 0f) {
            Row(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                listOf(130 to "Ep 12", 130 to "Ep 1100", 110 to "Ep 12", 110 to "Ep 1100").forEachIndexed { index, (width, episode) ->
                    CoverCard(titles[index], "notes $index", state::open, Modifier.width(width.dp), note = Note(null, "10:30\u202FAM • $episode"))
                }
            }
        }
        exitProcess(0)
    }
    push("trending", 900f, 200f, 1.5f) { Trending(titles.take(6), rememberLazyListState(), state) }
    // A page swiped halfway, let go of, and then gone for good.
    val title = titles.first()
    val app = ImageComposeScene((1180 * SCALE).toInt(), (780 * SCALE).toInt(), Density(SCALE), coroutineContext = Dispatchers.Unconfined) {
        EditotsuTheme(state.look, mac = true) { App(state, systemSidebar = false) }
    }
    var at = 0L
    fun frames(name: String, count: Int) {
        repeat(count) {
            at += 16_000_000L
            app.render(at).close()
            Thread.sleep(6)
        }
        to.resolve("swipe-$name.png").writeBytes(checkNotNull(app.render(at).encodeToData()).bytes)
    }
    state.open(title, "search ${title.id}")
    state.open(title, "again")
    check(state.opened.size == 1) { "the same page was opened twice" }
    frames("0-open", 70)
    listOf(0.15f, 0.3f, 0.45f).forEach { state.swipe(it, false); frames("1-${(it * 100).toInt()}", 3) }
    state.swipe(1f, true)
    frames("2-let-go", 1)
    frames("3-after", 4)
    frames("4-end", 45)
    check(state.opened.isEmpty())
    state.open(title, "search ${title.id}")
    frames("5-open", 60)
    state.swipe(0.4f, false); frames("6-back-40", 3)
    state.swipe(0f, false); frames("7-stays", 45)
    check(state.opened.size == 1)
    app.close()
    exitProcess(0)
}

/** Two fingers go away, come back and go away for good without a pause: the page below has to be there soon after. */
/** One part of the settings for another: one picture for each of the first frames. */
private fun settingsChange(to: File, state: AppState) {
    state.settingsPart = Part.HOME
    val scene = ImageComposeScene(1180, 760, Density(1f)) { EditotsuTheme(state.look, mac = true) { Surface(Modifier.fillMaxSize()) { SettingsPage(state) } } }
    var at = 0L
    fun frame() = scene.render(at).also { at += 16_000_000L }
    repeat(60) { frame().close() }
    state.settingsPart = Part.EXTENSIONS
    repeat(12) { to.resolve("settings-change-%02d.png".format(it)).writeBytes(checkNotNull(frame().encodeToData()).bytes) }
    scene.close()
}

/** The whole window as it is on Windows, below the title bar. */
private fun windowsLook(to: File, state: AppState) {
    fun draw(name: String, width: Int, height: Int, look: Look) {
        val scene = ImageComposeScene((width * 1.25f).toInt(), (height * 1.25f).toInt(), Density(1.25f)) {
            EditotsuTheme(look, mac = false) { CompositionLocalProvider(LocalTitleBar provides TitleBar(ours = true)) { App(state, systemSidebar = false) } }
        }
        // Pictures come from the network, so for a few seconds.
        repeat(220) { scene.render(it * 16_000_000L).close(); Thread.sleep(16) }
        to.resolve("windows-$name.png").writeBytes(checkNotNull(scene.render(4_000_000_000L).encodeToData()).bytes)
        scene.close()
    }
    val dark = state.look.copy(theme = "GREEN", mode = Look.DARK)
    state.select(Tab.ANIME)
    draw("anime", 1180, 740, dark)
    draw("anime-narrow", 900, 640, dark)
    state.openSettings()
    draw("settings", 1180, 740, dark)
    draw("settings-light", 1180, 740, dark.copy(mode = Look.LIGHT))
    // Windows' contrast themes "Night sky" and "Desert". They go before the app's own theme, also where that is light and they are dark.
    fun contrast(vararg colours: Long) = colours.map { androidx.compose.ui.graphics.Color(it) }.let { (page, words, chosen, onChosen) -> Contrast(page, words, chosen, onChosen) }
    val contrasts = listOf("night" to contrast(0xFF000000, 0xFFFFFFFF, 0xFFD6B4FD, 0xFF2B2B2B), "desert" to contrast(0xFFFFFAEF, 0xFF3D3D3D, 0xFF903909, 0xFFFFF5E3))
    for ((name, contrast) in contrasts) { systemContrast = contrast; draw("settings-$name", 1180, 740, dark.copy(mode = Look.LIGHT)) }
    systemContrast = null
    state.back()
    state.browse(Kind.ANIME)
    draw("search", 1300, 740, dark)
    for ((name, contrast) in contrasts) { systemContrast = contrast; draw("search-$name", 1300, 740, dark) }
    systemContrast = null
    draw("search-narrow", 900, 640, dark)
}

/** The list under the search field on Windows, and the cross that empties the field. */
private fun windowsSuggestions(to: File, state: AppState) {
    val bold = standingOut("K-ON! and bacon, k-on", "k-on").spanStyles
    check(bold.map { it.start to it.end } == listOf(0 to 4, 17 to 21)) { bold }
    check(standingOut("Bacon", "con").spanStyles.isEmpty() && standingOut("Bacon", " ").spanStyles.isEmpty())
    state.select(Tab.ANIME)
    state.searchAnywhere("k-on")
    for (mode in listOf(Look.DARK, Look.LIGHT)) {
        val scene = ImageComposeScene(1475, 925, Density(1.25f)) {
            EditotsuTheme(state.look.copy(theme = "GREEN", mode = mode), mac = false) { CompositionLocalProvider(LocalTitleBar provides TitleBar(ours = true)) { App(state, systemSidebar = false) } }
        }
        var at = 0L
        fun frames(count: Int) = repeat(count) { at += 16_000_000L; scene.render(at).close(); Thread.sleep(16) }
        fun press(x: Float, y: Float) {
            val spot = Offset(x * 1.25f, y * 1.25f)
            listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release).forEach { scene.sendPointerEvent(it, spot, timeMillis = at / 1_000_000, button = PointerButton.Primary.takeIf { _ -> it != PointerEventType.Move }); frames(2) }
        }
        frames(60)
        press(80f, 62f); frames(200)
        to.resolve("suggestions-$mode.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
        check(state.suggestions.any { it.title != null } && state.suggestions.last().title == null) { "offers ${state.suggestions}" }
        if (mode == Look.LIGHT) {
            press(192f, 62f); frames(30)
            check(state.tab == Tab.ANIME && state.suggestions.isNotEmpty()) { "the cross didn't empty the field: ${state.tab}, ${state.suggestions.size}" }
            to.resolve("suggestions-empty.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
        }
        scene.close()
    }
    println("the suggestions hold")
}

private fun windowsParts(to: File) {
    check(windowsColour(0xFF0078D7.toInt()) == 0xD77800)
    check(accentIn("\r\nHKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\DWM\r\n    AccentColor    REG_DWORD    0xffd77800\r\n") == 0xFF0078D7.toInt())
    check(accentIn("ERROR: The system was unable to find the specified registry key or value.") == null)
    val command = linkCommand("C:\\My Apps\\Editotsu", "C:\\My Apps\\Editotsu\\java")
    check(command.startsWith("\"C:\\My Apps\\Editotsu\\java\\bin\\javaw.exe\" ") && command.endsWith(" \"%1\"")) { command }
    // A second start gives its link to the first, also after one that ended without tidying up.
    val file = File.createTempFile("one", "").apply { delete() }
    val heard = java.util.concurrent.LinkedBlockingQueue<String>()
    check(!OneApp(file).tell("early"))
    file.writeText("left behind")
    check(!OneApp(file).tell("early"))
    OneApp(file).listen(heard::add)
    listOf("editotsu://one", "").forEach {
        check(OneApp(file).tell(it))
        check(heard.poll(2, java.util.concurrent.TimeUnit.SECONDS) == it)
    }
    // Windows' Credential Manager, with a made-up secret in a made-up place.
    if (Windows.here) {
        val place = to.resolve("windows secrets ż")
        val secrets = WindowsSecrets(place)
        // About as long as a real one, and with letters that take more than one byte.
        val secret = "made-up.".repeat(140) + "ż"
        try {
            check(secrets.get("token") == null)
            check(secrets.set("token", "older") && secrets.set("token", secret) && secrets.get("token") == secret) { "not kept" }
            check(WindowsSecrets(to).get("token") == null) { "another copy's login" }
            // The app then leaves it where it was.
            check(!secrets.set("token", "x".repeat(3000)) && secrets.get("token") == secret) { "too long" }
        } finally {
            secrets.delete("token")
        }
        check(secrets.get("token") == null) { "still there" }
    }
    // Teal is this app's icon. The purple one in the mipmap folders is the old app's.
    val icon = appIcon(256).toPixelMap()
    check(icon[128, 55].let { it.green > 0.6f && it.red < 0.4f } && icon[0, 0].alpha == 0f) { "not the app's icon" }
    // Places in the title bar, as Windows asks for them: a window of 1000 x 700 with edges of 8.
    val bar = TitleBar()
    bar.strip = Rect(0f, 0f, 1000f, 48f)
    bar.parts["back"] = Rect(4f, 6f, 44f, 42f)
    bar.buttons[Spot.MAXIMIZE] = Rect(908f, 0f, 954f, 48f)
    bar.buttons[Spot.CLOSE] = Rect(954f, 0f, 1000f, 48f)
    fun at(x: Int, y: Int, fills: Boolean = false) = bar.spot(Offset(x.toFloat(), y.toFloat()), 1000f, 8f, fills)
    check(at(500, 20) == Spot.TITLE && at(20, 20) == Spot.PAGE && at(500, 300) == Spot.PAGE)
    check(at(920, 20) == Spot.MAXIMIZE && at(999, 20) == Spot.CLOSE)
    check(at(500, 2) == Spot.TOP && at(3, 2) == Spot.TOP_LEFT && at(995, 2) == Spot.TOP_RIGHT)
    // In a window that fills the screen, the corner closes it.
    check(at(999, 0, fills = true) == Spot.CLOSE && at(500, 0, fills = true) == Spot.TITLE)
    check(TitleBar.command(Spot.MAXIMIZE, fills = true) == 0xF120L && TitleBar.command(Spot.MAXIMIZE, fills = false) == 0xF030L)
    check(listOf("pageAsked", "frameAsked").all { bar.callable(it).address() != 0L })
    // A window around a video of 16:9 that somebody pulls larger: 16 beside the video, 40 above and below it, at most 1600 wide.
    val room = VideoRoom(16.0 / 9, across = 16, down = 40, least = 480, most = 1600)
    fun pulled(side: Int, left: Int, top: Int, right: Int, bottom: Int) = room.pulled(Edges(left, top, right, bottom), side)
    check(pulled(2, 100, 100, 916 + 160, 590) == Edges(100, 100, 1076, 680)) { "the right edge, and the lower one follows" }
    check(pulled(1, 300, 100, 1116, 590) == Edges(300, 100, 1116, 590)) { "nothing to do" }
    check(pulled(6, 100, 100, 916, 680) == Edges(100, 100, 1076, 680)) { "the lower edge, and the right one follows" }
    check(pulled(3, 100, 10, 916, 590) == Edges(100, 10, 1076, 590)) { "the upper edge goes up, the lower one stays" }
    check(pulled(4, 0, 90, 916, 590) == Edges(0, 44, 916, 590)) { "the corner across stays" }
    check(pulled(8, 0, 0, 4000, 200) == Edges(0, 0, 1616, 940) && pulled(8, 0, 0, 50, 50) == Edges(0, 0, 496, 310)) { "not too large, and not too small" }
    check(Edges(100, 100, 300, 300).around(400, 100, Edges(50, 0, 1000, 1000)) == Edges(50, 150, 450, 250)) { "around its middle, on the screen" }
    println("the Windows parts hold")
}

private fun swipe(to: File, state: AppState) {
    val app = ImageComposeScene(1180, 780, Density(1f), coroutineContext = Turns) { EditotsuTheme(state.look, mac = true) { App(state, systemSidebar = false) } }
    var at = 0L
    fun frames(count: Int, name: String? = null): Int {
        repeat(count) {
            at += 16_000_000L
            Turns.take()
            app.render(at).close()
            Thread.sleep(6)
        }
        val picture = app.render(at)
        if (name != null) to.resolve("back-$name.png").writeBytes(checkNotNull(picture.encodeToData()).bytes)
        // Bright spots right of the sidebar: the letters and theme dots of the settings.
        val pixels = org.jetbrains.skia.Bitmap.makeFromImage(picture)
        return (300 until 1180 step 2).sumOf { x -> (60 until 780 step 2).count { y -> pixels.getColor(x, y).let { (it shr 16 and 255) + (it shr 8 and 255) + (it and 255) } > 380 } }
    }
    val media = Media(anime = Anime(totalEpisodes = 13), id = 1, name = "Guitar Hero", nameRomaji = "Guitar Hero", userPreferredName = "Guitar Hero", isAdult = false)
    listOf("straight" to listOf(0.15f, 0.3f, 0.45f), "there and back" to listOf(0.1f, 0.2f, 0.05f, 0f, 0.1f, 0.25f, 0.4f, 0.5f),
        "after a rest" to listOf(0.1f, 0.2f, 0.05f) + List(12) { 0f } + listOf(0.1f, 0.25f, 0.4f, 0.5f)).forEach { (name, way) ->
        state.openSettings()
        val whole = frames(45, "0-below")
        state.open(media, "none")
        frames(45, "1-open")
        way.forEach { state.swipe(it, false); frames(if (it == 0f) 4 else 2) }
        state.swipe(way.last(), true)
        val seen = List(6) { frames(4, "$name-${it + 1}") }
        println("$name: $whole bright spots below, then every 64 ms $seen")
        check(seen[2] > whole * 0.8) { "$name: the page below is missing" }
        state.back()
        frames(30)
    }
    app.close()
}

/** The picture at the top of a page is there and moves, but only in the window in front and only when the settings say so. */
private fun banner(to: File, state: AppState) {
    val lines = File.createTempFile("lines", ".png").apply { deleteOnExit() }
    ImageIO.write(BufferedImage(1900, 400, BufferedImage.TYPE_INT_RGB).apply {
        createGraphics().run { for (x in 0 until 1900 step 40) for (y in 0 until 400 step 40) { color = Color(x * 255 / 1900, y * 255 / 400, if ((x + y) / 40 % 2 == 0) 220 else 60); fillRect(x, y, 40, 40) } }
    }, "png", lines)
    class Front(override val isWindowFocused: Boolean) : androidx.compose.ui.platform.WindowInfo
    fun changed(name: String, front: Boolean, moving: Boolean): Pair<Int, Int> {
        val scene = ImageComposeScene(1100, 420, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(state.look, mac = true) {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalWindowInfo provides Front(front), LocalMovingBanners provides moving) {
                    Banner(lines.toURI().toString(), 420.dp, androidx.compose.foundation.lazy.rememberLazyListState()) {}
                }
            }
        }
        var at = 0L
        fun pixels(ms: Int): org.jetbrains.skia.Bitmap {
            repeat(ms / 16) { at += 16_000_000L; Turns.take(); scene.render(at).close(); Thread.sleep(16) }
            return org.jetbrains.skia.Bitmap.makeFromImage(scene.render(at))
        }
        fun count(test: (Int, Int) -> Boolean) = (0 until 1100 step 4).sumOf { x -> (0 until 200 step 4).count { y -> test(x, y) } }
        val first = pixels(1500)
        val later = pixels(5000)
        to.resolve("$name.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
        scene.close()
        return count { x, y -> first.getColor(x, y) and 255 > 150 } to count { x, y -> first.getColor(x, y) != later.getColor(x, y) }
    }
    val (seen, moved) = changed("banner-moves", front = true, moving = true)
    val (_, behind) = changed("banner-behind", front = false, moving = true)
    val (_, off) = changed("banner-off", front = true, moving = false)
    println("banner: $seen points of the picture seen, $moved changed; behind other windows $behind, switched off $off")
    check(seen > 1000) { "the picture is missing" }
    check(moved > 1000 && behind == 0 && off == 0) { "moves when it shouldn't, or doesn't when it should" }
}

/** From one page with posts to another with the same posts: nobody's picture may leave its card. */
@OptIn(ExperimentalSharedTransitionApi::class)
private fun faces(to: File, state: AppState) {
    val red = File.createTempFile("red", ".png").apply { deleteOnExit() }
    ImageIO.write(BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB).apply { createGraphics().run { color = Color.RED; fillRect(0, 0, 64, 64) } }, "png", red)
    val writer = User(id = 7, name = "guitarhero", avatar = UserAvatar(medium = red.toURI().toString()))
    val posts = List(6) { Activity("TextActivity", it, null, null, 7, "TEXT", 0, null, null, "Post $it", null, null, null, null, 0, false, null, null, 0, writer, null, null, null, null, null) }
    var second by mutableStateOf(false)
    val scene = ImageComposeScene(900, 560, Density(1f), coroutineContext = Dispatchers.Unconfined) {
        EditotsuTheme(state.look, mac = true) {
            Surface(Modifier.fillMaxSize()) {
                SharedTransitionLayout {
                    AnimatedContent(second, transitionSpec = { pageChange(1, false) }) { profile ->
                        CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalPage provides this) {
                            Column(Modifier.padding(start = if (profile) 480.dp else 0.dp, top = if (profile) 60.dp else 0.dp).width(400.dp)) {
                                posts.take(4).forEach { PostCard(it, state, atWriter = profile) {} }
                            }
                        }
                    }
                }
            }
        }
    }
    var at = 0L
    fun frames(count: Int) = repeat(count) {
        at += 16_000_000L
        val picture = ImageIO.read(checkNotNull(scene.render(at).encodeToData()).bytes.inputStream())
        // Between the two columns there is nothing, unless a picture flies from one to the other.
        check((410..470).none { x -> (0 until 560).any { y -> Color(picture.getRGB(x, y)).run { getRed() > 200 && getGreen() < 60 } } }) { "a face left its card" }
        Thread.sleep(8)
    }
    frames(50)
    second = true
    listOf(3, 5, 6, 10, 40).forEach {
        frames(it)
        to.resolve("faces-$it.png").writeBytes(checkNotNull(scene.render(at).encodeToData()).bytes)
    }
    scene.close()
}

/** Only the app itself changes these. */
@Suppress("UNCHECKED_CAST")
internal fun AppState.put(name: String, value: Any?) {
    val held = AppState::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(this)
    (held as MutableState<Any?>).value = value
}
