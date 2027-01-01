package ani.dantotsu

import ani.dantotsu.media.isUnlinkedId
import ani.dantotsu.media.localMediaId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tachiyomi.source.local.entries.anime.LocalAnimeSource
import java.io.File

/** Bugs found in the review before 1.0 that a line of code brings back. */
class ReviewGuardTest {
    private fun source(path: String) = File("src/main/java/ani/dantotsu/$path").readText()

    @Test
    fun `the automatic backup keeps its name and finds its old copies`() {
        val worker = source("settings/data/AutoBackupWorker.kt")
        assertFalse("MIME_TYPE, \"application/json\"" in worker)
        assertTrue("editotsu_autobackup_%.ani%" in worker)
    }

    @Test
    fun `options only HLS knows are not given to other downloads`() {
        val file = File("src/main/java").walkTopDown().first { it.name == "NativeVideoDownloader.kt" }.readText()
        val fallback = file.substringAfter("Falling back to embedded FFmpeg downloader").substringBefore("executeWithArgumentsAsync")
        assertFalse("allowed_extensions" in fallback)
        assertTrue("wholeFileClient" in file)
    }

    @Test
    fun `an AniList notification says what kind of title it opens`() {
        val query = source("connections/anilist/AnilistQueries.kt").lines().single { "on AiringNotification" in it }
        assertFalse("media{id,title" in query)
        assertTrue("putExtra(\"mediaType\"" in File("src/main/java").walkTopDown().first { it.name == "AnilistNotificationTask.kt" }.readText())
    }

    @Test
    fun `the sleep timer pauses through the player, not behind its back`() {
        val timer = source("media/anime/PlayerActivity.kt")
            .substringAfter("sleepTimer.onDeadline(").substringBefore("\n    }")
        assertTrue("playerManager.pause()" in timer)
        assertFalse("engine.pause()" in timer)
    }

    @Test
    fun `a torrent setting reaches the running engine`() {
        val screen = source("settings/screens/SourcesScreen.kt")
        assertEquals(4, screen.split("TorrentSwitch.settingsChanged()").size - 1)
    }

    @Test
    fun `only the dress decides which look an open player has`() {
        val player = File("src/main/java/ani/dantotsu").let { listOf(File(it, "media/anime"), File(it, "together")) }
            .flatMap { it.walkTopDown() }
            .filter { it.extension == "kt" && it.name !in setOf("PlayerLook.kt", "PlayerDress.kt") }
        assertEquals(emptyList<String>(), player.filter { "PlayerLook.chosen()" in it.readText() }.map { it.name })
        val wear = source("media/anime/player/PlayerDress.kt").substringAfter("fun wear()").substringBefore("private fun touched")
        assertTrue(wear.indexOf("PlayerLook.wearChosen()") in 0 until wear.indexOf("PlayerLook.worn.lively"))
    }

    @Test
    fun `an open sheet is closed before the next episode is chosen`() {
        val change = source("media/anime/PlayerActivity.kt")
            .substringAfter("private fun changeEpisode(").substringBefore("\n    }")
        val closed = change.indexOf("dismissNow()")
        assertTrue(closed >= 0 && closed < change.indexOf("selectedEpisode = newEpKey"))
    }

    @Test
    fun `the start page is chosen before the pages are laid out`() {
        val main = source("MainActivity.kt")
        assertTrue("\n            mainViewPager.setCurrentItem(selectedOption, false)" in main)
    }

    @Test
    fun `the player is never empty between two songs`() {
        val session = source("animethemes/ThemeAudioSession.kt")
        assertFalse("clearMediaItems()" in session)
        listOf("loadTrackAt(targetIndex", "loadNextRadioTrack()").forEach { name ->
            val body = session.substringAfter("private fun $name").substringBefore("\n    }")
            assertTrue(name, "holdWithSilence(" in body)
            assertFalse(name, ".stop()" in body)
        }
    }

    @Test
    fun `no server can replace the pictures in the app`() {
        listOf("Functions.kt", "notifications/comment/CommentNotificationTask.kt", "settings/saving/Preferences.kt")
            .forEach { assertFalse(it, Regex("PrefName\\.ImageUrl|^ +ImageUrl\\(", RegexOption.MULTILINE).containsMatchIn(source(it))) }
    }

    @Test
    fun `subtitle choices do not load the episode again`() {
        val sheet = source("media/anime/SubtitleDialogFragment.kt")
        val reloads = sheet.lines().filter { "model.setEpisode(" in it }
        assertEquals(1, reloads.size)
        assertTrue("startsWith(\"http\")" in reloads.single())
    }

    @Test
    fun `a cancelled download also ends in aria2`() {
        val downloader = source("addons/download/NativeVideoDownloader.kt")
        assertTrue("aria2.forceRemove" in downloader)
        assertTrue("aria2Process?.isAlive == true" in downloader)
    }

    @Test
    fun `idle torrents stay while a player is open`() {
        assertTrue("if (openPlayers.get() == 0) torrentManager.removeIdleTorrents()" in source("media/anime/PlayerActivity.kt"))
    }

    @Test
    fun `the welcome logo is drawn again after a theme change`() {
        val body = source("home/OnboardingActivity.kt").substringAfter("if (!logoAnimated) {")
        assertTrue(body.indexOf("} else {") in 0 until body.indexOf("onboardingLogo.showFinished()"))
    }

    @Test
    fun `the lock page is gone after unlocking`() {
        val success = source("others/calc/CalcActivity.kt").substringAfter("private fun success()").substringBefore("\n    }")
        assertTrue(success.trimEnd().endsWith("finish()"))
    }

    @Test
    fun `search counts its columns again when the phone turns`() {
        val turned = source("media/SearchFragment.kt").substringAfter("override fun onConfigurationChanged").substringBefore("\n    }")
        assertTrue("applyKeyline()" in turned)
        assertTrue("headerAdaptor.onWidthChanged(screenWidth)" in turned)
    }

    @Test
    fun `the page number is drawn over its outline`() {
        val draw = source("others/OutlineTextView.kt").substringAfter("override fun onDraw")
        assertTrue(draw.indexOf("setTextColor(strokeColor)") in 0 until draw.indexOf("setTextColor(letterColor)"))
    }

    @Test
    fun `a page opens at the edge without half a chapter title above it`() {
        val body = source("media/manga/mangareader/MangaReaderActivity.kt")
            .substringAfter("private fun showPageFromStart").substringBefore("\n    }")
        assertTrue("recycler.paddingTop" in body)
        assertTrue("belowCamera - listSpace" in body)
    }

    /** Material's button style sets start and end, which win over paddingHorizontal: labels were cut with room left. */
    @Test
    fun `shared rows of buttons set their side space so that it counts`() {
        val button = Regex("<com\\.google\\.android\\.material\\.button\\.MaterialButton\\b[^>]*>")
        val ignored = File("src/main/res").listFiles { dir -> dir.name.startsWith("layout") }!!
            .flatMap { it.listFiles()!!.toList() }
            .filter { file ->
                button.findAll(file.readText()).any {
                    "Widget.Editotsu.Segment\"" in it.value && "layout_width=\"0dp\"" in it.value &&
                        "android:paddingHorizontal" in it.value
                }
            }
        assertTrue("ignored side space in ${ignored.map { it.name }}", ignored.isEmpty())
    }

    @Test
    fun `no restore starts the first setup again`() {
        val apply = source("settings/data/BackupRestore.kt").substringAfter("private fun apply(")
        val done = apply.indexOf("PrefName.OnboardingDone, true")
        assertTrue(done >= 0 && done < apply.indexOf("ProcessRestart.restart("))
    }

    @Test
    fun `sheets with a search or address field know what they are for after a rotation`() {
        val repositories = source("settings/AddRepositoryBottomSheet.kt").substringAfter("class AddRepositoryBottomSheet")
        assertFalse("private var mediaType" in repositories)
        assertFalse("onRepositoryAdded?." in repositories)
        assertTrue("STATE_TYPED, typed" in source("media/TitleSearchSheet.kt"))
        assertFalse("var folderName" in source("media/LocalMappingSearchDialog.kt"))
        assertFalse("var isNovel" in source("media/SourceSearchDialogFragment.kt"))
        // The actions cannot be saved: the pages hand them to a sheet that is still open.
        assertTrue("findFragmentByTag(LocalMappingSearchDialog.TAG)" in source("media/MediaDetailsActivity.kt"))
        assertTrue("findFragmentByTag(SourceSearchDialogFragment.NOVEL_TAG)" in source("media/novel/NovelReadAdapter.kt"))
    }

    @Test
    fun `a second tap on install does not start a second install`() {
        assertTrue("if (!installingKeys.add(" in source("settings/paging/AvailableExtensionPaging.kt"))
        assertTrue("if (!installing.add(entry.key)) return" in source("settings/CloudstreamExtensionsFragment.kt"))
    }

    @Test
    fun `dialogs and sheets keep the direction of the app, not of the system language`() {
        assertEquals(2, source("Functions.kt").split(Regex("(?<!Dialog\\.)keepLeftToRight\\(\\)")).size - 1)
        listOf("util/AlertDialogBuilder.kt", "others/VideoPanel.kt").forEach {
            assertTrue(it, "keepLeftToRight()" in source(it))
        }
    }

    @Test
    fun `a reader without anything to show closes`() {
        val manga = source("media/manga/mangareader/MangaReaderActivity.kt")
        assertTrue("MediaSingleton.media ?: return finish()" in manga)
        assertTrue("media.manga?.chapters ?: return finish()" in manga)
        val opening = source("media/novel/novelreader/NovelReaderActivity.kt")
            .substringAfter("if (intent.data != null) {").substringBefore("private fun setupViews")
        assertTrue("finish()" in opening)
    }

    @Test
    fun `testing a broken source shows a failed result and keeps the app open`() {
        val timed = source("parsers/ExtensionTestItem.kt").substringAfter("fun <R : Any> timed(").substringBefore("return loaded")
        assertTrue("tryWithSuspend(snackbar = false) { load() }" in timed)
    }

    @Test
    fun `the 18+ label is read under the name extensions give it`() {
        val loader = File("src/main/java/eu/kanade/tachiyomi/extension/util/ExtensionLoader.kt").readText()
        assertTrue("const val XX_METADATA_NSFW = \".nsfw\"" in loader)
    }

    @Test
    fun `a backup names the CloudStream plugins too`() {
        val body = source("settings/saving/internal/PreferencePackager.kt")
            .substringAfter("private fun installedExtensions()").substringBefore("\n        }")
        assertTrue("PrefName.CloudstreamInstalledPlugins" in body)
    }

    @Test
    fun `an AniList answer is never read on the main thread`() {
        val body = source("connections/anilist/Anilist.kt")
            .substringAfter("suspend fun executeRawQuery(").substringBefore("lastError = null")
        assertTrue("withContext(Dispatchers.IO)" in body)
    }

    @Test
    fun `a downloaded subtitle is read from the device, not from the web`() {
        val body = source("media/anime/player/PlayerSubtitleManager.kt")
            .substringAfter("private fun readSubtitle(").substringBefore("\n    }")
        assertTrue(body.indexOf("openInputStream") in 0 until body.indexOf("newCall"))
    }

    @Test
    fun `the song before does not move the start of the next one`() {
        val player = source("media/anime/PlayerActivity.kt")
        assertTrue("loadTheme(track, next.url, startMs)" in player)
        val listener = player.substringAfter("private val themeListener").substringBefore("private fun formatTime")
        assertTrue(listener.indexOf("if (themeSwitching) return") in 0 until listener.indexOf("themeLastPositionMs = positionMs"))
    }

    @Test
    fun `a page of Popular that failed can be asked for again`() {
        val body = source("home/MediaPageFragment.kt")
            .substringAfter("LifecycleCoroutineScope.loadPopular(").substringBefore("\n    }")
        assertTrue("loadingMore = false" in body)
    }

    @Test
    fun `the story bar comes back after every refresh of Home`() {
        val home = source("home/HomeFragment.kt")
        val job = home.substringAfter("val statusJob").substringBefore("} else null")
        assertTrue("as soon as its own load ends", job.indexOf("initUserStatus(") in 0 until job.indexOf("showStories"))
        val end = home.substringAfter("} finally {").substringBefore("running = false")
        assertTrue("a refresh pulled during a load is kept for the next one", "if (!again) _binding?.let" in end)
        assertTrue("whatever happened", "restoreRows(b" in end)
    }

    /** As a file of its own it had another id: no list entry, no cover, and every episode started at 0:00. */
    @Test
    fun `a download opened from the local page is the title it was saved from`() {
        val local = source("offline/LocalFragment.kt")
        val click = local.substringAfter("override fun onItemClick(").substringBefore("\n    }")
        assertTrue("openDownload(download, asFiles)" in click)
        assertTrue("loadOfflineItem(" in local.substringAfter("private fun downloadedItems("))
    }

    @Test
    fun `the main pages offer the offline pages when there is no internet`() {
        assertTrue("MainActivity.showNoInternet(asked = pulled)" in source("home/MediaPageFragment.kt"))
        assertTrue("MainActivity.showNoInternet()" in source("connections/anilist/Anilist.kt"))
        val stories = source("connections/anilist/AnilistQueries.kt").lines().single { "\"stories\"" in it }
        assertTrue("the stories don't cover that message", "isOnline(it)" in stories)
        val main = source("MainActivity.kt")
        assertTrue("R.string.go_offline to { main.goOffline() }" in main)
        assertTrue("NoInternet::class.java" in main.substringAfter("fun goOffline(").substringBefore("companion object"))
    }

    @Test
    fun `a saved episode keeps its description`() {
        val row = source("media/anime/EpisodeAdapters.kt").substringAfterLast("downloadedEpisodes.contains(episodeNumber)) {")
        assertTrue("itemEpisodeDesc.isVisible = !desc.isNullOrBlank()" in row.substringBefore("setImageResource"))
    }

    @Test
    fun `after the last song the player closes and leaves no black screen`() {
        val player = source("media/anime/PlayerActivity.kt")
        val end = player.substringAfter("private val themeListener").substringAfter("is PlaybackState.Ended ->")
            .substringBefore("is PlaybackState.Error")
        assertTrue("repeat off ends the list", "else finish()" in end)
        assertTrue("the sleep timer leaves one ready too", "wait = true" in end.substringAfter("sleep_timer_stopped"))
        val load = player.substringAfter("private fun loadTheme(").substringBefore("\n    }")
        assertTrue("it waits for play", "if (themeWaits)" in load)
    }

    /** Every song was asked for twice, and skipping through a list ended in "Could not reach AnimeThemes". */
    @Test
    fun `a song asks the server once`() {
        val player = source("media/anime/PlayerActivity.kt")
        val play = player.substringAfter("private fun playTheme(").substringBefore("\n    }")
        val afterLoad = play.substringAfter("loadTheme(track")
        assertTrue("checked only when it does not start",
            afterLoad.indexOf("delay(ThemeReach.CHECK_AFTER_MS)") in 0 until afterLoad.indexOf("ThemeReach.check("))
        assertTrue("quick skips load one song", "if (skipping) delay(" in play)
        val failed = player.substringAfter("private fun showThemeFailed(").substringBefore("\n    }")
        assertTrue("no loader between its buttons", "setBufferingState(false)" in failed)
    }

    /** It left after ten seconds, before it was read, and nothing was tracked. */
    @Test
    fun `the tracking question waits for its answer`() {
        val card = source("others/TrackingQuestion.kt")
        assertFalse("postDelayed" in card)
        for (screen in listOf("media/anime/PlayerActivity.kt", "media/manga/mangareader/MangaReaderActivity.kt")) {
            assertTrue(screen, "trackingQuestion.ask(" in source(screen))
        }
    }

    /** Swipes, seek buttons, +time and more kept their old setting until the player was opened again. */
    @Test
    fun `changed settings reach the open player`() {
        val player = source("media/anime/PlayerActivity.kt")
        assertTrue("applyChangedSettings()" in player.substringAfter("private val onChangeSettings").substringBefore("companion object"))
        val gestures = source("media/anime/player/PlayerGestureManager.kt")
        assertTrue("PlayerSwipes.chosen()" in gestures.substringAfter("override fun onScrollYClick").substringBefore("override fun onSingleClick"))
        val setup = player.substringAfter("override fun onCreate(").substringBefore("private fun applyChangedSettings()")
        for (once in listOf("SkipTime", "RotationPlayer", "Pip", "CursedSpeeds")) {
            assertFalse(once, Regex("va[lr] \\w+ = PrefManager\\.getVal(<\\w+>)?\\(PrefName\\.$once\\)\\n\\s+if").containsMatchIn(setup))
        }
    }

    /** The media session read a whole episode into memory as the artwork, and Android dropped the page behind the player. */
    @Test
    fun `an episode is never read as a picture`() {
        val episode = "content://provider/tree/primary%3ALib/document/primary%3ALib%2Fanime%2FShow%2FEpisode%201.MKV"
        assertTrue(LocalAnimeSource.isVideo(episode))
        assertFalse(LocalAnimeSource.isVideo("content://provider/tree/primary%3ALib/document/primary%3ALib%2Fcover.jpg"))
        assertFalse(LocalAnimeSource.isVideo("https://example.org/cover"))
        assertTrue("!LocalAnimeSource.isVideo(request.coverUrl)" in source("media/anime/player/PlaybackEngineMedia3Player.kt"))
    }

    /** A title from the phone's files has no id: once Android dropped its page, it could not be loaded again. */
    @Test
    fun `a dropped title page keeps its title`() {
        val page = source("media/MediaDetailsActivity.kt")
        assertTrue("keptMedia[key] = media" in page.substringAfter("override fun onSaveInstanceState(").substringBefore("\n    }"))
        assertTrue("setUp(retained ?: kept ?:" in page)
        assertTrue("old tabs stay out of the new pager", "if (!startsAnew) super.onRestoreInstanceState(" in page)
        assertTrue("if (isFinishing)" in page.substringAfter("override fun onDestroy()").substringBefore("\n    }"))
    }

    /** All titles without an AniList entry had the id 0 and shared the last episode and its position. */
    @Test
    fun `every local folder has its own id`() {
        val id = localMediaId("Show", isAnime = true)
        assertEquals(id, localMediaId("Show", isAnime = true))
        assertTrue(isUnlinkedId(id))
        assertEquals(3, setOf(id, localMediaId("Other show", isAnime = true), localMediaId("Show", isAnime = false)).size)
    }

    /** "Continue" named the episode from before the player was opened. */
    @Test
    fun `continue is up to date after the player and the reader`() {
        for ((page, refresh) in listOf(
            "media/anime/AnimeWatchFragment.kt" to "headerAdapter.handleEpisodes()",
            "media/manga/MangaReadFragment.kt" to "headerAdapter.handleChapters()",
        )) {
            val resume = source(page).substringAfter("override fun onResume()").substringBefore("\n    }")
            assertTrue(page, "!continueEp" in resume && refresh in resume)
        }
    }

    /** Android delivered the download messages to nobody: rows kept spinning after a download, and stopping one did nothing. */
    @Test
    fun `messages to the app itself name the app`() {
        val allowed = setOf("SourcePage.kt", "WidgetKind.kt") // the shared helper; an explicit widget provider
        val raw = File("src/main/java/ani/dantotsu").walk()
            .filter { it.extension == "kt" && it.name !in allowed && "sendBroadcast(" in it.readText() }
            .map { it.name }.toList()
        assertEquals("use sendToApp()", emptyList<String>(), raw)
        assertTrue("setPackage(packageName)" in source("media/SourcePage.kt"))
    }

    /** Offline the player said it with a plain toast, online with its own pill. */
    @Test
    fun `the player shows saved progress the same way offline`() {
        val update = source("connections/SendProgress.kt")
        assertTrue("tell(R.string.progress_saved_episode," in update)
        assertTrue("tell(R.string.progress_sync_later," in update)
        assertTrue("sendProgress(media, progressInt, rescueMode, ::tellProgress)" in source("connections/UpdateProgress.kt"))
        assertFalse("toast(currContext()?.getString(R.string.progress_sync_later" in update)
    }

    /** Leaving the player laid out the title page again after its Songs tab was gone: the posted work crashed the app. */
    @Test
    fun `the songs tab asks nothing of itself in posted work`() {
        val place = source("animethemes/MediaThemesFragment.kt").substringAfter("val placeMiniBar = {").substringBefore("val pillMoved")
        assertFalse("resources" in place || "requireContext" in place || "requireActivity" in place)
        assertTrue("_binding?." in place)
    }

    /** Subtitles stopped at the first text with an empty line in it, saved and streamed. */
    @Test
    fun `subtitle files are repaired before ffmpeg reads them`() {
        val downloader = source("addons/download/NativeVideoDownloader.kt")
        assertTrue("WebVttRepair.repair(" in downloader.substringAfter("private fun saveSubtitle("))
        assertEquals(3, downloader.split("saveSubtitle(").size - 1)
        assertTrue("repaired = content != original" in source("media/anime/player/PlayerSubtitleManager.kt"))
    }
}
