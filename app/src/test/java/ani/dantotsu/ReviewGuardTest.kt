package ani.dantotsu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun `an open player keeps the look it started with`() {
        val player = File("src/main/java/ani/dantotsu/media/anime").walkTopDown()
            .filter { it.extension == "kt" && it.name != "PlayerLook.kt" }
        assertEquals(emptyList<String>(), player.filter { "PlayerLook.chosen()" in it.readText() }.map { it.name }.toList())
        val activity = source("media/anime/PlayerActivity.kt")
        assertTrue(activity.indexOf("PlayerLook.wearChosen()") in 0 until activity.indexOf("if (PlayerLook.worn.lively)"))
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
}
