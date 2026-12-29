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
}
