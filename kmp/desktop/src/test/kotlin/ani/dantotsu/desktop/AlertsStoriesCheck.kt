package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.Mapper
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.api.User as ApiUser
import ani.dantotsu.connections.anilist.api.UserAvatar
import ani.dantotsu.connections.discord.rpc.DesktopDiscordIpcTransport
import ani.dantotsu.connections.discord.rpc.DesktopDiscordPresence
import ani.dantotsu.connections.discord.rpc.DiscordIpcFraming
import ani.dantotsu.connections.discord.rpc.DiscordIpcPipe
import ani.dantotsu.connections.discord.rpc.DiscordPresence
import ani.dantotsu.connections.discord.rpc.PresenceTransport
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.notifications.AlertIntervals
import ani.dantotsu.notifications.DesktopAlerts
import ani.dantotsu.notifications.StoriesHelper
import ani.dantotsu.notifications.comment.CommentNotificationWorker
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.profile.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private class FakeDiscordPipe(private val inbound: LinkedBlockingQueue<ByteArray>) : DiscordIpcPipe {
    val sent = mutableListOf<Pair<Int, String>>()
    var closed = false
    private val readBuffer = ByteArrayOutputStream()
    private var readPos = 0

    override fun write(bytes: ByteArray) {
        val pipe = object : DiscordIpcPipe {
            var at = 0
            override fun write(bytes: ByteArray) = Unit
            override fun readFully(size: Int): ByteArray = bytes.copyOfRange(at, at + size).also { at += size }
            override fun close() = Unit
        }
        sent += DiscordIpcFraming.readFrame(pipe)
    }

    override fun readFully(size: Int): ByteArray {
        while (readBuffer.size() - readPos < size) {
            val next = inbound.poll(2, TimeUnit.SECONDS) ?: throw EOFException("timeout")
            readBuffer.write(next)
        }
        val all = readBuffer.toByteArray()
        val slice = all.copyOfRange(readPos, readPos + size)
        readPos += size
        return slice
    }

    override fun close() {
        closed = true
    }
}

internal fun alertsStoriesCheck(to: File, workDir: File, state: AppState) {
    val ctx = checkNotNull(currContext())
    val posterA = File(workDir, "alerts-cover-a.png").apply { writeBytes(testCover(31)) }.absolutePath
    val posterB = File(workDir, "alerts-cover-b.png").apply { writeBytes(testCover(32)) }.absolutePath
    val posterC = File(workDir, "alerts-cover-c.png").apply { writeBytes(testCover(33)) }.absolutePath

    // 1. Subscriptions & alert store checks (all local prefs in temp workDir, no account writes)
    val anime = Media(
        anime = Anime(totalEpisodes = 24),
        id = 9101,
        name = "Flowers After Rain",
        nameRomaji = "Ame no Ato no Hana",
        userPreferredName = "Flowers After Rain",
        isAdult = false,
        cover = posterA,
        banner = posterB,
        userProgress = 4,
    )
    val manga = Media(
        manga = Manga(totalChapters = 88),
        id = 9102,
        name = "Winter Harbor",
        nameRomaji = "Fuyu no Minato",
        userPreferredName = "Winter Harbor",
        isAdult = false,
        cover = posterC,
        userProgress = 12,
    )
    DesktopAlerts.setSubscribed(anime, true, "HarborSub", 6f)
    DesktopAlerts.setSubscribed(manga, true, "PagesMirror", 14f)
    check(SubscriptionHelper.isSubscribedOn(anime.id, "HarborSub"))
    check(!SubscriptionHelper.isSubscribedOn(anime.id, "OtherSource"))
    check(SubscriptionHelper.getSubscriptions().size == 2)
    check(DesktopAlerts.addSubscriptionAlert(SubscriptionStore(anime.userPreferredName, "Episode 7 - Newly released!", anime.id, image = posterA, banner = posterB)))
    check(!DesktopAlerts.addSubscriptionAlert(SubscriptionStore(anime.userPreferredName, "Episode 7 - Newly released!", anime.id, image = posterA, banner = posterB)))
    check(DesktopAlerts.readSubscriptionAlerts().size == 1)
    check(DesktopAlerts.addCommentAlert(CommentStore("New comment reply", "Mina replied to your comment in Flowers After Rain", CommentNotificationWorker.NotificationType.COMMENT_REPLY, anime.id, 77)))
    check(DesktopAlerts.readCommentAlerts().size == 1)
    check(AlertIntervals.label(ctx, 0).isNotBlank())
    check(AlertIntervals.label(ctx, 1440).isNotBlank())

    // 2. Notification filtering & hide-the-dot checks
    val now = (System.currentTimeMillis() / 1000).toInt()
    val safeA = posterA.replace("\\", "\\\\")
    val safeB = posterB.replace("\\", "\\\\")
    val apiMedia = Mapper.parse<ani.dantotsu.connections.anilist.api.Media>(
        """{"id":9101,"title":{"romaji":"Flowers After Rain","english":"Flowers After Rain","userPreferred":"Flowers After Rain"},"type":"ANIME","coverImage":{"medium":"$safeA","large":"$safeA","extraLarge":"$safeA"},"bannerImage":"$safeB"}""",
    )
    val userMina = ApiUser(id = 41, name = "Mina", avatar = UserAvatar(large = posterA, medium = posterA))
    val userRen = ApiUser(id = 42, name = "Ren", avatar = UserAvatar(large = posterC, medium = posterC))
    val sampleAlerts = listOf(
        Notification("AiringNotification", 1, notificationType = NotificationType.AIRING.value, mediaId = 9101, episode = 7, createdAt = now - 900, media = apiMedia),
        Notification("ActivityReplyNotification", 2, userId = 41, notificationType = NotificationType.ACTIVITY_REPLY.value, activityId = 801, createdAt = now - 3600, user = userMina),
        Notification("ActivityLikeNotification", 3, userId = 42, notificationType = NotificationType.ACTIVITY_LIKE.value, activityId = 801, createdAt = now - 7200, user = userRen),
        Notification("FollowingNotification", 4, userId = 41, notificationType = NotificationType.FOLLOWING.value, createdAt = now - 14400, user = userMina),
    )
    check(sampleAlerts.filter(DesktopAlerts::isMediaNotification).map { it.id } == listOf(1))
    check(sampleAlerts.filter(DesktopAlerts::isUserNotification).map { it.id } == listOf(2, 3, 4))
    check(DesktopAlerts.filterMuted(sampleAlerts, setOf(NotificationType.ACTIVITY_LIKE.value)).map { it.id } == listOf(1, 2, 4))

    PrefManager.setVal(PrefName.UnreadUserNotifications, 2)
    PrefManager.setVal(PrefName.UnreadMediaNotifications, 1)
    PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, 1)
    state.refreshUnreadCount()
    check(state.unread >= 4 && state.shownUnread == state.unread)
    state.changeHideAlertDot(true)
    check(state.hideAlertDot && state.shownUnread == 0 && state.unread >= 4)
    state.changeHideAlertDot(false)
    check(!state.hideAlertDot && state.shownUnread == state.unread)

    // 3. Stories state, watched tracking & viewer navigation checks
    val listActivity = Activity(
        "ListActivity", 501, null, null, 41, "ANIME_LIST", replyCount = 2,
        status = "watched episode", progress = "7", text = null, message = null, siteUrl = null,
        isLocked = false, isSubscribed = false, likeCount = 5, isLiked = false, isPinned = false, isPrivate = false,
        createdAt = now - 1800, user = userMina, recipient = null, messenger = null, media = apiMedia, replies = null, likes = null,
    )
    val textActivity = Activity(
        "TextActivity", 502, null, null, 41, "TEXT", replyCount = 1,
        status = null, progress = null,
        text = "The harbour lighting in episode 7 was **incredible**. ||Wait for the final scene!||",
        message = null, siteUrl = null, isLocked = false, isSubscribed = false, likeCount = 9, isLiked = true,
        isPinned = false, isPrivate = false, createdAt = now - 600, user = userMina, recipient = null, messenger = null,
        media = null, replies = null, likes = null,
    )
    val renActivity = listActivity.copy(id = 503, userId = 42, user = userRen, status = "completed", progress = null, likeCount = 3, replyCount = 0)
    val storyUsers = listOf(
        User(id = 41, name = "Mina", pfp = posterA, banner = posterB, activity = listOf(listActivity, textActivity)),
        User(id = 42, name = "Ren", pfp = posterC, banner = posterA, activity = listOf(renActivity)),
    )
    val viewer = StoriesViewerState(storyUsers, 0, initialWatched = emptySet())
    check(viewer.currentStory?.id == 501)
    viewer.markCurrentWatched()
    check(501 in StoriesHelper.watchedIds())
    check(viewer.nextStory() && viewer.currentStory?.id == 502)
    check(viewer.nextStory() && viewer.currentUser?.id == 42 && viewer.currentStory?.id == 503)
    check(!viewer.nextStory())
    check(viewer.prevStory() && viewer.currentUser?.id == 41)
    viewer.togglePause()
    check(viewer.isPaused)
    viewer.togglePause()
    check(!viewer.isPaused)

    // 4. Discord local IPC framing, handshake (no user token), PING/PONG, suppression checks
    val handshake = DiscordIpcFraming.encodeHandshake()
    check("client_id" in handshake && "token" !in handshake.lowercase())
    val desktopPayload = DiscordIpcFraming.encodeDesktopSetActivity(
        DiscordPresence(name = "Flowers After Rain", details = "The Storm", state = "Episode 7 of 24", startTimestamp = 1_700_000_000_000L),
        pid = 1234,
        nonce = "n-1",
    )
    val parsedPayload = Json.parseToJsonElement(desktopPayload).jsonObject
    val activityObj = parsedPayload["args"]!!.jsonObject["activity"]!!.jsonObject
    check("application_id" !in activityObj && "name" !in activityObj)
    check(activityObj["details"]?.jsonPrimitive?.content == "Flowers After Rain")
    check(activityObj["state"]?.jsonPrimitive?.content == "Episode 7 of 24 • The Storm")
    check(activityObj["timestamps"]?.jsonObject?.get("start")?.jsonPrimitive?.content == "1700000000")

    val inbound = LinkedBlockingQueue<ByteArray>()
    inbound.put(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_FRAME, """{"cmd":"DISPATCH","evt":"READY","data":{}}"""))
    inbound.put(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_PING, """{"ping":1}"""))
    inbound.put(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_FRAME, """{"cmd":"SET_ACTIVITY","nonce":"n-1"}"""))
    inbound.put(DiscordIpcFraming.encodeFrame(DiscordIpcFraming.OP_FRAME, """{"cmd":"SET_ACTIVITY","nonce":"n-2"}"""))
    val fakePipe = FakeDiscordPipe(inbound)
    val transport = DesktopDiscordIpcTransport(pid = 42, pipeOpener = { fakePipe })
    transport.setPresence(DiscordPresence(name = "Flowers After Rain", state = "Episode 7"))
    transport.clearPresence()
    transport.shutdown()
    val deadline = System.currentTimeMillis() + 3_000L
    while (!fakePipe.closed && System.currentTimeMillis() < deadline) Thread.sleep(20)
    check(fakePipe.closed) { "Discord IPC pipe did not close" }
    check(fakePipe.sent.any { it.first == DiscordIpcFraming.OP_HANDSHAKE })
    check(fakePipe.sent.any { it.first == DiscordIpcFraming.OP_PONG })
    check(fakePipe.sent.count { it.first == DiscordIpcFraming.OP_FRAME } == 2)

    // Publisher suppression checks using fake PresenceTransport (no real Discord socket)
    val published = mutableListOf<DiscordPresence>()
    val cleared = CountDownLatch(1)
    DesktopDiscordPresence.setTransportForTests(object : PresenceTransport {
        override fun setPresence(presence: DiscordPresence) { published += presence }
        override fun clearPresence() { cleared.countDown() }
        override fun shutdown() = Unit
    })
    try {
        val token = DesktopDiscordPresence.createAnimeToken()
        PrefManager.setVal(PrefName.DiscordRichPresenceEnabled, false)
        DesktopDiscordPresence.publishAnime(token, anime, "7", "Harbor", 10_000L, 1_440_000L, true)
        check(published.isEmpty())
        PrefManager.setVal(PrefName.DiscordRichPresenceEnabled, true)
        PrefManager.setVal(PrefName.DiscordRPCDisableAdultMedia, true)
        DesktopDiscordPresence.publishAnime(token, anime.copy(isAdult = true), "7", null, 0L, 0L, true)
        check(published.isEmpty())
        DesktopDiscordPresence.publishAnime(token, anime, "7", "Harbor", 10_000L, 1_440_000L, true)
        check(published.size == 1 && published.first().name == "Flowers After Rain")
        DesktopDiscordPresence.clear(token)
        check(cleared.await(1, TimeUnit.SECONDS))
    } finally {
        DesktopDiscordPresence.setTransportForTests(null)
        PrefManager.setVal(PrefName.DiscordRichPresenceEnabled, false)
    }

    // 5. Render dark, light, and narrow screenshots with fixtures only
    fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(width, height, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(state.look, mac = true) {
                CompositionLocalProvider(LocalPageStart provides 24.dp, LocalApp provides state) {
                    Surface(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        try {
            repeat(20) { Turns.take(); scene.render(it * 32_000_000L).close() }
            scene.render(700_000_000L).use { to.resolve("$name.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
        } finally {
            scene.close()
        }
        println("drew $name")
    }

    state.put("account", Account("Mina", posterA, posterB, 142, 38))
    val listing = Listing(CoroutineScope(SupervisorJob() + Turns), { it: Notification -> it.id }) {
        Batch(sampleAlerts, false)
    }
    val subAlerts = DesktopAlerts.readSubscriptionAlerts()
    val commentAlerts = DesktopAlerts.readCommentAlerts()

    val darkLook = Look("OCEAN", Look.DARK, black = false)
    val lightLook = Look("OCEAN", Look.LIGHT, black = false)

    for ((tag, mode, w) in listOf(Triple("dark", darkLook, 1180), Triple("light", lightLook, 1180), Triple("narrow", darkLook, 460))) {
        state.change(mode)
        draw("alerts-$tag", w, 760) { AlertsContent(state, listing, subAlerts, commentAlerts, AlertKind.ALL) }
        state.settingsPart = Part.NOTIFICATIONS
        draw("alerts-settings-$tag", w, 860) { SettingsPage(state) }
    }

    for ((tag, mode) in listOf("dark" to darkLook, "light" to lightLook)) {
        state.change(mode)
        draw("subscriptions-sheet-$tag", 760, 640) { SubscriptionsSheet(state) {} }
        draw("stories-rail-$tag", 980, 180) {
            Column { StoriesRail(state, users = storyUsers, loading = false, watchedOverride = setOf(501)) }
        }
    }

    val listViewer = StoriesViewerState(storyUsers, 0, initialWatched = emptySet()).apply { progress = 0.45f }
    val textViewer = StoriesViewerState(storyUsers, 0, initialWatched = setOf(501)).apply {
        progress = 0.6f
        linkPreviews[502] = listOf(anime)
    }
    state.change(darkLook)
    draw("story-viewer-dark", 1280, 780) { StoryViewerOverlay(state, listViewer, liveTimer = false) }
    draw("story-viewer-text-dark", 1280, 780) { StoryViewerOverlay(state, textViewer, liveTimer = false) }
    draw("story-viewer-narrow", 460, 760) { StoryViewerOverlay(state, listViewer, liveTimer = false) }
    state.change(lightLook)
    draw("story-viewer-light", 1280, 780) { StoryViewerOverlay(state, listViewer, liveTimer = false) }

    // Clean up local test subscriptions so state stays tidy
    SubscriptionHelper.deleteSubscription(anime.id, false)
    SubscriptionHelper.deleteSubscription(manga.id, false)
    state.change(darkLook)
    println("ok: subscriptions, alerts filter/dot, stories viewer and local Discord IPC verified")
}
