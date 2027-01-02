package ani.dantotsu.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import ani.dantotsu.R
import ani.dantotsu.animethemes.*
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlinx.coroutines.runBlocking

@OptIn(InternalComposeUiApi::class)
internal fun songsPageCheck(to: File, work: File, state: AppState) {
    val prevFavourites = PrefManager.getVal<String>(PrefName.AnimeThemesFavourites)
    val prevKinds = PrefManager.getVal<Int>(PrefName.AnimeThemesRadioKinds)
    val prevAudioOnly = PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
    val prevWindowSystem = windowSystem

    try {
        // 1. Sidebar tab registration and icon metadata.
        SidebarTabs.reset()
        check(Tab.SONGS in SidebarTabs.load().shown) { "Songs tab missing from default sidebar" }
        check(Tab.SONGS.icon == Icons.Sound) { "Songs tab icon mismatch" }
        check(Tab.SONGS.drawing == "note" && Tab.SONGS.symbol == "music.note") { "Songs tab native icon metadata mismatch" }

        // 2. Saved.localSong() round-trip with song.json and legacy fallback.
        val tempDir = Files.createTempDirectory("local-song-check").toFile()
        try {
            val copyDir = tempDir.resolve("copy-song").apply { mkdirs() }
            val audioFile = copyDir.resolve("0").apply { writeBytes(ByteArray(32) { 1 }) }
            val coverFile = copyDir.resolve("cover").apply { writeBytes(testCover(31)) }
            val richTrack = ThemeTrack(
                themeId = 404,
                tag = "OP 2",
                songTitle = "Harbour Lights",
                artist = "Glass Lantern",
                episodes = "13-24",
                url = "https://example.invalid/op2.webm",
                fallbackUrls = emptyList(),
                warning = ThemeWarningType.NONE,
                entryId = 909,
                version = 2,
                versionCount = 2,
                audioUrl = "https://example.invalid/op2.ogg",
                isEnding = false,
                mediaId = 777,
                showTitle = "Flowers After Rain",
                coverUrl = coverFile.toURI().toString(),
            )
            writeSongMeta(copyDir, richTrack)
            val info = CopyInfo(
                Medium.Song, 777, "Flowers After Rain", ThemeFileKind.AUDIO.name,
                ThemeDownloadNames.key(richTrack, ThemeFileKind.AUDIO), ThemeQueue.label(richTrack), 404.0, false,
            )
            copyDir.resolve("copy.json").writeText(info.json().put("count", 1).put("bytes", audioFile.length()).toString())
            val restored = Saved.read(copyDir).localSong()
            check(restored.themeId == 404 && restored.entryId == 909) { "ids lost: $restored" }
            check(restored.tag == "OP 2" && restored.songTitle == "Harbour Lights") { "title/tag lost: $restored" }
            check(restored.artist == "Glass Lantern" && restored.episodes == "13-24") { "artist/episodes lost: $restored" }
            check(restored.version == 2 && restored.versionCount == 2 && !restored.isEnding) { "version/kind lost: $restored" }
            check(restored.mediaId == 777 && restored.showTitle == "Flowers After Rain") { "show metadata lost: $restored" }
            check(restored.url == audioFile.absolutePath && restored.audioUrl == audioFile.absolutePath) { "local path lost: $restored" }
            check(restored.coverUrl == coverFile.toURI().toString()) { "cover url lost: $restored" }

            // Legacy copy without song.json still splits label and keeps mediaId/showTitle.
            copyDir.resolve("song.json").delete()
            val legacy = Saved.read(copyDir).localSong()
            check(legacy.themeId == 404 && legacy.entryId == 909 && legacy.mediaId == 777) { "legacy ids lost: $legacy" }
            check(legacy.tag == "OP 2 v2" && legacy.songTitle == "Harbour Lights") { "legacy split failed: $legacy" }
            check(legacy.showTitle == "Flowers After Rain") { "legacy showTitle lost: $legacy" }
        } finally {
            tempDir.deleteRecursively()
        }

        // 3. Favourites filtering (All / Openings / Endings) and radio shuffle with fixtures.
        val covers = (0..3).map { i ->
            File(work, "songs-cover-$i.png").apply { writeBytes(testCover(31 + i % 3)) }.toURI().toString()
        }
        val tracks = listOf(
            ThemeTrack(101, "OP 1", "Rain on the Harbour", "Made Up Band", "1-12", "fixture-op1", emptyList(), ThemeWarningType.NONE, entryId = 1, audioUrl = "fixture-op1.ogg", isEnding = false, mediaId = 701, showTitle = "Flowers After Rain", coverUrl = covers[0]),
            ThemeTrack(102, "ED 1", "Two Moons", "Night Ferry", "1-12", "fixture-ed1", emptyList(), ThemeWarningType.NONE, entryId = 2, audioUrl = "fixture-ed1.ogg", isEnding = true, mediaId = 701, showTitle = "Flowers After Rain", coverUrl = covers[0]),
            ThemeTrack(103, "OP 1", "Paper Lanterns", "South Pier", "1-24", "fixture-op2", emptyList(), ThemeWarningType.NONE, entryId = 3, audioUrl = "fixture-op2.ogg", isEnding = false, mediaId = 702, showTitle = "The Long Way Home", coverUrl = covers[1]),
            ThemeTrack(104, "ED 2", "Winter Station", "East Line", "13-24", "fixture-ed2", emptyList(), ThemeWarningType.NONE, entryId = 4, version = 2, versionCount = 2, audioUrl = "fixture-ed2.ogg", isEnding = true, mediaId = 703, showTitle = "Winter Harbor", coverUrl = covers[2]),
        )
        val fixtureFavs = tracks.mapIndexed { i, t -> FavouriteTheme(t.mediaId, t.showTitle, t, addedAt = 1000L + i) }
        PrefManager.setVal(PrefName.AnimeThemesFavourites, ThemeFavouriteList.encode(fixtureFavs))
        ThemeFavourites.reload()

        check(ThemeRadio.filterFavourites(fixtureFavs, ThemeKinds.BOTH).size == 4)
        check(ThemeRadio.filterFavourites(fixtureFavs, ThemeKinds.OPENINGS).map { it.track.themeId } == listOf(101, 103))
        check(ThemeRadio.filterFavourites(fixtureFavs, ThemeKinds.ENDINGS).map { it.track.themeId } == listOf(102, 104))
        check(ThemeRadio.favouritesQueue(fixtureFavs, ThemeKinds.ENDINGS, shuffle = true, Random(42)).map { it.themeId }.toSet() == setOf(102, 104))

        // Completed-show radio session using fake lookup (no network).
        val shows = listOf(
            RadioShow(701, null, "Flowers After Rain", covers[0]),
            RadioShow(702, null, "The Long Way Home", covers[1]),
        )
        fun fakeData(mediaId: Int): AnimeThemesData {
            val v = ThemeVideoUiModel(mediaId, "fixture-$mediaId.webm", 1080, true, "BD", null, null, false, "1080p", "fixture-$mediaId.ogg")
            val op = ThemeUiModel(mediaId * 10 + 1, "OP", 1, "OP 1", "Opening $mediaId", "Artist $mediaId", listOf(ThemeVersionUiModel(mediaId * 10 + 1, 1, "1-12", false, false, listOf(v))))
            val ed = ThemeUiModel(mediaId * 10 + 2, "ED", 1, "ED 1", "Ending $mediaId", "Artist $mediaId", listOf(ThemeVersionUiModel(mediaId * 10 + 2, 1, "1-12", false, false, listOf(v))))
            return AnimeThemesData(mediaId, "show-$mediaId", listOf(op), listOf(ed))
        }
        ThemeRadioSession.start(shows, ThemeKinds.OPENINGS, ThemePlaybackPreferences(), seed = 7L)
        val radioFirst = runBlocking { ThemeRadioSession.next(lookup = { fakeData(it.mediaId) }) }
        val radioSecond = runBlocking { ThemeRadioSession.next(lookup = { fakeData(it.mediaId) }) }
        val radioDone = runBlocking { ThemeRadioSession.next(lookup = { fakeData(it.mediaId) }) }
        check(radioFirst != null && !radioFirst.isEnding) { "radio first opening missing" }
        check(radioSecond != null && !radioSecond.isEnding && radioSecond.mediaId != radioFirst.mediaId) { "radio second opening mismatch" }
        check(radioDone == null) { "radio should end after all shows" }
        ThemeRadioSession.stop()

        check(formatSongTime(0L) == "0:00" && formatSongTime(42_000L) == "0:42" && formatSongTime(90_000L) == "1:30")

        // 4. Media session, media keys, and persistence across tab navigation.
        var publishedNow: MediaNow? = null
        var lastActiveNow: MediaNow? = null
        var lastActiveControls: MediaControls? = null
        var lastSeeked = -1L
        windowSystem = object : WindowSystem by prevWindowSystem {
            override fun mediaSession(now: MediaNow?, controls: MediaControls?) {
                publishedNow = now
                if (now != null) lastActiveNow = now
                if (controls != null) lastActiveControls = controls
            }
            override fun mediaSeeked(positionMs: Long) { lastSeeked = positionMs }
        }

        PrefManager.setVal(PrefName.AnimeThemesAudioOnly, true)
        PrefManager.setVal(PrefName.AnimeThemesRadioKinds, ThemeKinds.BOTH.value)
        state.songPlayer.audioOnly = true
        state.songPlayer.showFixture(
            tracks = tracks,
            at = 0,
            title = "Flowers After Rain",
            radioMode = true,
            position = 42_000L,
            duration = 90_000L,
            isPaused = false,
            artwork = covers[0],
        )

        fun render(name: String, look: Look, system: String, width: Int, height: Int, content: @Composable () -> Unit) {
            val scene = ImageComposeScene((width * 1.5f).toInt(), (height * 1.5f).toInt(), Density(1.5f)) {
                EditotsuTheme(look, mac = system == "mac", fluent = system == "windows", gtkFont = FontFamily.Default.takeIf { system == "linux" }) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content)
                }
            }
            repeat(20) { scene.render(it * 150_000_000L).close() }
            to.resolve("$name.png").writeBytes(checkNotNull(scene.render(3_000_000_000L).encodeToData()).bytes)
            scene.close()
            println("drew $name")
        }

        val dark = Look("OCEAN", Look.DARK, black = false)
        val light = dark.copy(mode = Look.LIGHT)

        // Wide dark & light Songs page with floating SongBar + verify SongMediaSession publishes and cleans up.
        state.select(Tab.SONGS)
        state.change(dark)
        render("songs-page-dark", dark, "mac", 1180, 780) { App(state, systemSidebar = false) }
        check(lastActiveNow?.title == "Rain on the Harbour") { "mediaSession title mismatch: $lastActiveNow" }
        check(lastActiveNow?.playing == true && lastActiveNow?.canNext == true) { "mediaSession playback state mismatch: $lastActiveNow" }
        check(lastActiveControls != null) { "mediaSession controls missing" }
        check(publishedNow == null) { "mediaSession did not clear on dispose" }

        // Test media panel controls & media keys without real mpv or network.
        lastActiveControls!!.pause()
        check(state.songPlayer.paused) { "mediaControls.pause did not pause" }
        lastActiveControls!!.play()
        check(!state.songPlayer.paused) { "mediaControls.play did not resume" }
        lastActiveControls!!.seekTo(15_000L)
        check(state.songPlayer.positionMs == 15_000L && lastSeeked == 15_000L) { "mediaControls.seekTo mismatch" }
        check(state.songPlayer.key(KeyEvent(Key.MediaPlayPause, KeyEventType.KeyDown)) && state.songPlayer.paused) { "MediaPlayPause key failed" }
        check(state.songPlayer.key(KeyEvent(Key.MediaPlay, KeyEventType.KeyDown)) && !state.songPlayer.paused) { "MediaPlay key failed" }
        state.songPlayer.seekTo(42_000L)

        state.change(light)
        render("songs-page-light", light, "mac", 1180, 780) { App(state, systemSidebar = false) }

        // Narrow window (dark & light): 1-column grouped favourites + compact SongBar.
        state.change(dark)
        render("songs-page-narrow-dark", dark, "linux", 560, 700) {
            CompositionLocalProvider(LocalHeaderAbove provides true) { App(state, systemSidebar = true) }
        }
        state.change(light)
        render("songs-page-narrow-light", light, "linux", 560, 700) {
            CompositionLocalProvider(LocalHeaderAbove provides true) { App(state, systemSidebar = true) }
        }

        // Expanded Now Playing sheet (dark & light).
        state.songPlayer.expanded = true
        state.change(dark)
        render("songs-now-playing-dark", dark, "mac", 900, 720) { NowPlayingSheet(state) }
        state.change(light)
        render("songs-now-playing-light", light, "mac", 900, 720) { NowPlayingSheet(state) }
        state.songPlayer.expanded = false

        // Persistent SongBar survives navigating to another tab.
        val browseMedia = (0..3).map { i ->
            Media(
                anime = Anime(totalEpisodes = 12),
                id = 701 + i,
                name = "Title ${i + 1}",
                nameRomaji = "Title ${i + 1}",
                userPreferredName = listOf("Flowers After Rain", "The Long Way Home", "Winter Harbor", "Two Moons")[i],
                isAdult = false,
                status = text(R.string.status_releasing),
                cover = covers[i],
                meanScore = 84,
            )
        }
        state.rows[Kind.ANIME] = Load.Done(mapOf("popular" to browseMedia))
        state.select(Tab.ANIME)
        check(state.songPlayer.active) { "Song player stopped on tab switch" }
        state.change(dark)
        render("songs-bar-other-page-dark", dark, "mac", 1180, 780) { App(state, systemSidebar = false) }

        // Stop clears media session cleanly.
        lastActiveControls!!.stop()
        check(!state.songPlayer.active) { "mediaControls.stop did not stop songPlayer" }
        // Filtered empty state: keep only openings, filter by Endings.
        PrefManager.setVal(PrefName.AnimeThemesFavourites, ThemeFavouriteList.encode(fixtureFavs.filterNot { it.track.isEnding }))
        ThemeFavourites.reload()
        PrefManager.setVal(PrefName.AnimeThemesRadioKinds, ThemeKinds.ENDINGS.value)
        state.select(Tab.SONGS)
        state.change(dark)
        render("songs-page-empty-dark", dark, "mac", 1180, 780) { App(state, systemSidebar = false) }
        println("ok: songs page, radio, localSong metadata, media controls and persistent bar")
    } finally {
        state.songPlayer.stop()
        windowSystem = prevWindowSystem
        PrefManager.setVal(PrefName.AnimeThemesFavourites, prevFavourites)
        ThemeFavourites.reload()
        PrefManager.setVal(PrefName.AnimeThemesRadioKinds, prevKinds)
        PrefManager.setVal(PrefName.AnimeThemesAudioOnly, prevAudioOnly)
    }
}
