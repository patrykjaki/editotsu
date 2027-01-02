package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.mal.DesktopMalStore
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.mal.MALOAuth
import ani.dantotsu.connections.mal.MalListSync
import ani.dantotsu.connections.mal.MalListSync.Side
import ani.dantotsu.media.Media
import ani.dantotsu.media.SourcedTitle
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.WatchTitle
import ani.dantotsu.media.anime.WatchedEpisode
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.ReadingRecord
import ani.dantotsu.media.manga.mangareader.ChapterProgressSync
import ani.dantotsu.settings.AppMode
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import eu.kanade.tachiyomi.source.model.SChapterImpl
import java.io.File
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

private class FakeSecretStore : SecretStore {
    val map = LinkedHashMap<String, String>()
    override fun get(key: String): String? = map[key]
    override fun set(key: String, value: String): Boolean {
        // Mirror Windows Credential Manager's 2560-byte limit to verify MAL tokens fit cleanly.
        if (value.encodeToByteArray().size > 2560) return false
        map[key] = value
        return true
    }
    override fun delete(key: String) {
        map.remove(key)
    }
}

private fun fakeJwt(expEpochSeconds: Long): String {
    val enc = Base64.getUrlEncoder().withoutPadding()
    val header = enc.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
    val payload = enc.encodeToString("""{"sub":"42","exp":$expEpochSeconds}""".toByteArray())
    return "$header.$payload.sig"
}

internal fun trackingCheck(to: File, work: File, state: AppState) {
    val prevSecretStore = secretStore
    val prevAnilistToken = Anilist.token
    val prevAnilistUserId = Anilist.userid
    val prevAnilistName = Anilist.username
    val prevAnilistAvatar = Anilist.avatar
    val prevAnilistBg = Anilist.bg
    val prevLook = state.look
    val fakeStore = FakeSecretStore()

    try {
        secretStore = fakeStore
        DesktopMalStore.install(
            hasStore = { secretStore != null },
            get = { secretStore?.get(it) },
            set = { key, value -> secretStore?.set(key, value) == true },
            delete = { secretStore?.delete(it) },
        )

        // 1. MAL OAuth + secretStore persistence (fake network & fake secretStore, never real accounts)
        DesktopMalStore.setTestClientId("fixture-client")
        check(MAL.isLoginAvailable()) { "MAL login should be available when client ID is set" }
        val longAccess = "a".repeat(1100)
        val longRefresh = "r".repeat(1100)
        DesktopMalStore.setTestNetworkClient { _, data ->
            check(data["grant_type"] == "authorization_code") { "unexpected grant_type: ${data["grant_type"]}" }
            MAL.MALNetworkResponse(
                200,
                """{"token_type":"Bearer","expires_in":3600,"access_token":"$longAccess","refresh_token":"$longRefresh"}""",
            )
        }
        val session = checkNotNull(MALOAuth.SessionStore.createSession()) { "in-memory OAuth session failed" }
        val callback = "editotsu://mal?code=fake-code&state=${session.state}"
        val parsed = MALOAuth.parseCallback(callback) as MALOAuth.CallbackResult.Success
        val verifier = checkNotNull(MALOAuth.SessionStore.consumeSession(parsed.state)) { "state check failed" }
        check(MALOAuth.SessionStore.consumeSession(parsed.state) == null) { "session must not replay" }
        val exchanged = runBlocking { MAL.exchangeAuthorizationCode(parsed.code, verifier) }
        check(exchanged) { "fake token exchange should succeed" }
        check(fakeStore.map[DesktopMalStore.KEY_ACCESS] == longAccess) { "access token missing in secretStore" }
        check(fakeStore.map[DesktopMalStore.KEY_REFRESH] == longRefresh) { "refresh token missing in secretStore" }
        check(!fakeStore.map[DesktopMalStore.KEY_META].isNullOrBlank()) { "token meta missing in secretStore" }
        check(PrefManager.getVal<String>(PrefName.MALEncryptedToken, "").isBlank()) { "token must not sit in PrefManager when secretStore exists" }

        // Restore from secretStore cleanly, then sign out wipes secretStore
        MAL.token = null
        check(runBlocking { MAL.getSavedToken() } && MAL.token == longAccess) { "MAL token restore from secretStore failed" }
        MAL.removeSavedToken()
        check(fakeStore.map.isEmpty() && MAL.token == null) { "MAL sign-out must wipe secretStore" }

        // Blank client ID disables MAL login UI cleanly (no dead button)
        DesktopMalStore.setTestClientId("")
        check(!MAL.isLoginAvailable()) { "blank client ID must hide MAL login" }
        DesktopMalStore.setTestClientId("fixture-client")

        // 2. Rescue mode tile rules (Incognito + Rescue coexist; Offline clears both; Rescue/Incognito clear Offline)
        if (state.incognito) state.toggleMode(AppMode.INCOGNITO)
        if (state.rescueMode) state.toggleMode(AppMode.RESCUE)
        if (state.offlineMode) state.toggleMode(AppMode.OFFLINE)

        state.toggleMode(AppMode.INCOGNITO)
        state.toggleMode(AppMode.RESCUE)
        check(state.incognito && state.rescueMode && !state.offlineMode) { "Incognito and Rescue must coexist" }
        state.toggleMode(AppMode.OFFLINE)
        check(!state.incognito && !state.rescueMode && state.offlineMode) { "Offline must clear both Incognito and Rescue" }
        state.toggleMode(AppMode.RESCUE)
        check(!state.incognito && state.rescueMode && !state.offlineMode) { "Rescue must clear Offline" }
        state.toggleMode(AppMode.RESCUE)
        check(!state.rescueMode) { "Rescue toggle off failed" }

        // MAL follows AniList & Rescue mode rules
        check(PendingProgressRules.sendsToMal(rescueMode = false, followsAniList = true))
        check(!PendingProgressRules.sendsToMal(rescueMode = false, followsAniList = false))
        check(PendingProgressRules.sendsToMal(rescueMode = true, followsAniList = false))

        // 3. Six tracking switches in player (WatchedEpisode) and manga reader (ReadingRecord)
        Anilist.token = fakeJwt(System.currentTimeMillis() / 1000L + 30L * 86400L)
        Anilist.userid = 42
        Anilist.username = "Reader"
        state.showAccount()
        check(!state.tokenExpired && (state.anilistExpiryDays ?: 0L) >= 29L) { "valid JWT should not be expired" }

        val animeMedia = Media(anime = Anime(totalEpisodes = 12), id = 9101, name = "Harbor Rain", nameRomaji = "Harbor Rain", userPreferredName = "Harbor Rain", isAdult = false)
        val adultAnime = animeMedia.copy(id = 9102, isAdult = true)
        fun makeWatchTitle(m: Media): WatchTitle {
            val deadScope = CoroutineScope(SupervisorJob().apply { cancel() })
            val wt = WatchTitle(m, deadScope)
            SourcedTitle::class.java.getDeclaredField("found").apply { isAccessible = true }.set(
                wt,
                linkedMapOf("1" to Episode("1"), "2" to Episode("2")),
            )
            WatchTitle::class.java.getDeclaredMethod("show").apply { isAccessible = true }.invoke(wt)
            return wt
        }
        val wt = makeWatchTitle(animeMedia)
        val ep1 = WatchedEpisode(wt, "1")
        val ep2 = WatchedEpisode(wt, "2")
        val adultEp1 = WatchedEpisode(makeWatchTitle(adultAnime), "1")

        // Reset per-title prefs for fixtures
        listOf(9101, 9102, 9201, 9202).forEach { id ->
            PrefManager.removeCustomVal("${id}_progressDialog")
            PrefManager.removeCustomVal("${id}_save_progress")
        }

        PrefManager.setVal(PrefName.AskIndividualPlayer, true)
        PrefManager.setVal(PrefName.ChapterZeroPlayer, true)
        PrefManager.setVal(PrefName.UpdateForHPlayer, false)
        check(ep1.asksToTrack) { "AskIndividualPlayer=true should ask on first episode" }
        check(!ep1.countsFromZero()) { "ChapterZeroPlayer must be inactive while AskIndividualPlayer=true" }
        check(!adultEp1.asksToTrack && !adultEp1.syncs(ended = true)) { "UpdateForHPlayer=false must block adult anime" }
        ep1.answerTracking(false)
        check(!ep1.asksToTrack && !ep1.syncs(ended = true)) { "answering No must skip player progress sync" }
        ep1.answerTracking(true)
        check(ep1.syncs(ended = true)) { "answering Yes must allow player progress sync" }

        PrefManager.setVal(PrefName.AskIndividualPlayer, false)
        check(!ep1.asksToTrack && ep1.countsFromZero() && ep1.syncs(ended = false)) { "ChapterZeroPlayer=true must allow ep 1 episode-0 sync" }
        check(!ep2.countsFromZero() && !ep2.syncs(ended = false) && ep2.syncs(ended = true)) { "ChapterZeroPlayer must only fire for ep 1" }
        PrefManager.setVal(PrefName.UpdateForHPlayer, true)
        check(adultEp1.syncs(ended = true)) { "UpdateForHPlayer=true must allow adult anime sync" }

        val mangaMedia = Media(manga = Manga(totalChapters = 40), id = 9201, name = "Harbor Pages", nameRomaji = "Harbor Pages", userPreferredName = "Harbor Pages", isAdult = false)
        val adultManga = mangaMedia.copy(id = 9202, isAdult = true)
        val ch1 = MangaChapter("1", "ch1", sChapter = SChapterImpl())
        val ch2 = MangaChapter("2", "ch2", sChapter = SChapterImpl())
        val rec = ReadingRecord(mangaMedia)
        val adultRec = ReadingRecord(adultManga)

        PrefManager.setVal(PrefName.AskIndividualReader, true)
        PrefManager.setVal(PrefName.ChapterZeroReader, true)
        PrefManager.setVal(PrefName.UpdateForHReader, false)
        check(rec.sync() == ChapterProgressSync.ASK) { "AskIndividualReader=true should return ASK" }
        check(!rec.countsFromZero(ch1)) { "ChapterZeroReader must be inactive while AskIndividualReader=true" }
        check(adultRec.sync() == ChapterProgressSync.NONE) { "UpdateForHReader=false must block adult manga" }
        rec.answerTracking(false)
        check(rec.sync() == ChapterProgressSync.NONE) { "answering No must disable manga sync" }
        PrefManager.setVal(PrefName.AskIndividualReader, false)
        check(rec.sync() == ChapterProgressSync.UPDATE) { "turning AskIndividualReader off should resume auto-updates" }
        check(rec.countsFromZero(ch1) && !rec.countsFromZero(ch2)) { "ChapterZeroReader must match chapter 1 only" }
        PrefManager.setVal(PrefName.UpdateForHReader, true)
        check(adultRec.sync() == ChapterProgressSync.UPDATE) { "UpdateForHReader=true must allow adult manga sync" }

        // 4. Expired AniList token detection
        Anilist.token = fakeJwt(System.currentTimeMillis() / 1000L - 2L * 86400L)
        state.showAccount()
        check(state.tokenExpired && (state.anilistExpiryDays ?: 1L) <= 0L) { "past JWT exp must trigger tokenExpired" }

        // 5. Two-way List Sync diff + fake writer + bounded daily sync runner
        val cover1 = File(work, "sync-1.png").apply { writeBytes(testCover(31)) }.absolutePath
        val cover2 = File(work, "sync-2.png").apply { writeBytes(testCover(32)) }.absolutePath
        val cover3 = File(work, "sync-3.png").apply { writeBytes(testCover(33)) }.absolutePath
        val anilistAnime = listOf(
            MalListSync.Entry(101, "Flowers After Rain", "CURRENT", 8, 9, FuzzyDate(2026, 4, 1), cover = cover1),
            MalListSync.Entry(102, "The Long Way Home", "COMPLETED", 12, 8, total = 12, cover = cover2),
            MalListSync.Entry(103, "Winter Harbor", "PLANNING", 0, 0, cover = cover3),
        )
        val malAnime = listOf(
            MalListSync.Entry(101, "Flowers After Rain", "CURRENT", 5, 8, cover = cover1),
            MalListSync.Entry(102, "The Long Way Home", "COMPLETED", 12, 8, total = 12, cover = cover2),
        )
        val anilistManga = listOf(
            MalListSync.Entry(201, "Harbor Bookshop", "CURRENT", 34, 9, cover = cover2),
        )
        val malManga = listOf(
            MalListSync.Entry(201, "Harbor Bookshop", "PAUSED", 20, 7, cover = cover2),
        )
        val alToMal = MalListSync.changes(true, anilistAnime, malAnime) + MalListSync.changes(false, anilistManga, malManga)
        val malToAl = MalListSync.changes(true, malAnime, anilistAnime) + MalListSync.changes(false, malManga, anilistManga)
        check(alToMal.size == 3 && alToMal.count { it.target == null } == 1 && alToMal.count { it.target != null } == 2) {
            "expected 1 missing and 2 out-of-sync from AniList->MAL, got $alToMal"
        }
        check(malToAl.size == 2 && malToAl.all { it.target != null }) {
            "expected 2 out-of-sync from MAL->AniList, got $malToAl"
        }

        val fakeWritten = mutableListOf<Int>()
        val dailyResult = runBlocking {
            runDailyListSync(alToMal) { change ->
                fakeWritten += change.main.idMal
                if (change.main.idMal == 103) MalListSync.Outcome.NOT_THERE else MalListSync.Outcome.WRITTEN
            }
        }
        check(dailyResult.written == 2 && !dailyResult.stoppedEarly && fakeWritten == listOf(101, 103, 201)) {
            "daily sync runner failed: $dailyResult / $fakeWritten"
        }
        val stopped = runBlocking {
            runDailyListSync(listOf(1, 2, 3, 4)) { MalListSync.Outcome.FAILED }
        }
        check(stopped.written == 0 && stopped.stoppedEarly) { "3 consecutive failures must stop daily sync" }

        // 6. Render dark, light, and narrow previews with fixtures only (zero real writes)
        val avatar = File(work, "tracking-avatar.png").apply { writeBytes(testCover(31)) }.absolutePath
        val banner = File(work, "tracking-banner.png").apply { writeBytes(testCover(33)) }.absolutePath
        Anilist.username = "Reader"
        Anilist.avatar = avatar
        Anilist.bg = banner
        state.showAccount()
        MAL.token = longAccess
        MAL.username = "MalReader"
        MAL.avatar = cover2
        state.showMalAccount()
        PrefManager.setVal(PrefName.MalFollowsAniList, true)
        PrefManager.setVal(PrefName.AskIndividualPlayer, true)
        PrefManager.setVal(PrefName.AskIndividualReader, false)

        fun render(name: String, look: Look, width: Int, height: Int, content: @Composable () -> Unit) {
            val scene = androidx.compose.ui.ImageComposeScene((width * 1.5f).toInt(), (height * 1.5f).toInt(), Density(1.5f), coroutineContext = Turns) {
                EditotsuTheme(look, mac = true, fluent = false) {
                    CompositionLocalProvider(LocalApp provides state) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content)
                    }
                }
            }
            repeat(24) {
                Turns.take()
                scene.render(it * 150_000_000L).close()
                Thread.sleep(15)
            }
            to.resolve("$name.png").writeBytes(checkNotNull(scene.render(3_600_000_000L).encodeToData()).bytes)
            scene.close()
            println("drew $name")
        }

        val dark = Look("OCEAN", Look.DARK, black = false)
        val light = dark.copy(mode = Look.LIGHT)

        // Settings > Account (expired banner + AniList + MAL + MAL follows AniList + Sync lists + 6 switches)
        state.settingsPart = Part.ACCOUNT
        state.change(dark)
        render("tracking-account-dark", dark, 1100, 960) { SettingsPage(state) }
        state.change(light)
        render("tracking-account-light", light, 1100, 960) { SettingsPage(state) }
        state.change(dark)
        render("tracking-account-narrow", dark, 600, 960) { SettingsPage(state) }

        // First Start > Account step (AniList + MAL)
        state.change(dark)
        render("tracking-first-start-dark", dark, 640, 520) {
            Box(Modifier.fillMaxSize().padding(24.dp)) { FirstStart(state, {}, SetupStep.ACCOUNT) }
        }
        state.change(light)
        render("tracking-first-start-light", light, 440, 520) {
            Box(Modifier.fillMaxSize().padding(20.dp)) { FirstStart(state, {}, SetupStep.ACCOUNT) }
        }

        // Two-way List Sync sheet (fixtures + fake writer)
        val fixtureLoader: suspend (Side) -> List<MalListSync.Change> = { side ->
            if (side == Side.ANILIST) alToMal else malToAl
        }
        val fakeWriter: suspend (MalListSync.Change, Side) -> Boolean = { _, _ -> true }
        state.change(dark)
        render("tracking-list-sync-dark", dark, 1100, 820) {
            ListSyncSheet(state, {}, loadChanges = fixtureLoader, writeChange = fakeWriter)
        }
        state.change(light)
        render("tracking-list-sync-light", light, 1100, 820) {
            ListSyncSheet(state, {}, loadChanges = fixtureLoader, writeChange = fakeWriter)
        }
        state.change(dark)
        render("tracking-list-sync-narrow", dark, 640, 780) {
            ListSyncSheet(state, {}, loadChanges = fixtureLoader, writeChange = fakeWriter)
        }

        // Sidebar with 3-tile AccountTray (Incognito + Rescue active together) + ExpiredTokenBanner
        val homeTitles = listOf(
            Media(anime = Anime(totalEpisodes = 12), id = 9301, name = "Flowers After Rain", nameRomaji = "Flowers After Rain", userPreferredName = "Flowers After Rain", isAdult = false, cover = cover1, meanScore = 84),
            Media(anime = Anime(totalEpisodes = 12), id = 9302, name = "The Long Way Home", nameRomaji = "The Long Way Home", userPreferredName = "The Long Way Home", isAdult = false, cover = cover2, meanScore = 81),
        )
        state.put("home", Load.Done(listOf(HomeRow("Continue watching", HomeLayoutDefaults.keyOf(HomeLayoutDefaults.CONTINUE_WATCHING).orEmpty(), homeTitles))))
        if (!state.incognito) state.toggleMode(AppMode.INCOGNITO)
        if (!state.rescueMode) state.toggleMode(AppMode.RESCUE)
        state.accountTrayOpen = true
        for ((tag, modeLook) in listOf("dark" to dark, "light" to light)) {
            state.change(modeLook)
            render("tracking-tray-$tag", modeLook, 960, 740) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) { HomePage(state) }
                    Sidebar(state)
                    ExpiredTokenBanner(
                        onReconnect = {},
                        onDismiss = {},
                        modifier = Modifier.align(Alignment.TopCenter).padding(start = pageStart, end = PAGE_END, top = 12.dp),
                    )
                }
            }
        }
        println("ok: tracking check (MAL secretStore, Rescue mode rules, 6 switches, expired token banner, two-way list sync)")
    } finally {
        state.accountTrayOpen = false
        if (state.incognito) state.toggleMode(AppMode.INCOGNITO)
        if (state.rescueMode) state.toggleMode(AppMode.RESCUE)
        if (state.offlineMode) state.toggleMode(AppMode.OFFLINE)
        DesktopMalStore.setTestNetworkClient(null)
        DesktopMalStore.setTestClientId(null)
        MAL.removeSavedToken()
        state.showMalAccount()
        Anilist.token = prevAnilistToken
        Anilist.userid = prevAnilistUserId
        Anilist.username = prevAnilistName
        Anilist.avatar = prevAnilistAvatar
        Anilist.bg = prevAnilistBg
        state.showAccount()
        state.change(prevLook)
        secretStore = prevSecretStore
    }
}
