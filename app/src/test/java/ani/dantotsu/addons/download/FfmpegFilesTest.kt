package ani.dantotsu.addons.download

import android.os.ParcelFileDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class FfmpegFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `picked files are handed over open and closed afterwards`() {
        val handed = mutableListOf<ParcelFileDescriptor>()
        val modes = mutableListOf<String>()
        val files = FfmpegFiles { _, mode ->
            modes += mode
            if (mode == "rwt") throw IllegalArgumentException("unknown mode")
            ParcelFileDescriptor.open(folder.newFile(), ParcelFileDescriptor.MODE_READ_WRITE).also { handed += it }
        }
        val input = files.input("content://folder/a.mkv")
        val output = files.output("content://folder/b.mkv")
        assertEquals("-fd ${handed[0].fd} -i fd:", input)
        assertEquals("-f matroska -fd ${handed[1].fd} -y fd:", output)
        assertEquals(listOf("r", "rwt", "rw"), modes)
        files.close()
        assertFalse(handed.any { it.fileDescriptor.valid() })
    }

    @Test
    fun `an old file is emptied when the provider can not do it`() {
        val old = folder.newFile().apply { writeText("a longer old video") }
        FfmpegFiles { _, mode ->
            if (mode == "rwt") throw IllegalArgumentException("unknown mode")
            ParcelFileDescriptor.open(old, ParcelFileDescriptor.MODE_READ_WRITE)
        }.use { it.output("content://folder/b.mkv") }
        assertEquals(0L, old.length())
    }

    @Test
    fun `the input is closed when the output can not be opened`() {
        val handed = mutableListOf<ParcelFileDescriptor>()
        val files = FfmpegFiles { address, _ ->
            if (address.endsWith("b.mkv")) throw java.io.FileNotFoundException(address)
            ParcelFileDescriptor.open(folder.newFile(), ParcelFileDescriptor.MODE_READ_ONLY).also { handed += it }
        }
        runCatching { files.closeIfFailed { files.input("content://folder/a.mkv") + files.output("content://folder/b.mkv") } }
        assertEquals(1, handed.size)
        assertFalse(handed.single().fileDescriptor.valid())
    }

    @Test
    fun `plain paths stay as they are`() {
        val files = FfmpegFiles { _, _ -> error("nothing to open") }
        assertEquals("-i \"/a/b c.ts\"", files.input("/a/b c.ts"))
        assertEquals("-y \"/a/b.mkv\"", files.output("/a/b.mkv"))
    }

    /** mpv's libavformat is the one in the app and does not know "saf:", so nothing could be saved with it. */
    @Test
    fun `no command uses the saf protocol`() {
        val users = File("src/main/java/ani/dantotsu").walkTopDown()
            .filter { it.extension == "kt" && "getSafParameter" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }

    @Test
    fun `the length is read from the log`() {
        assertEquals(1_425_000L, FfmpegFiles.durationMs("  Duration: 00:23:45.09, start: 0.000000, bitrate: 1 kb/s"))
        assertEquals(null, FfmpegFiles.durationMs("  Duration: N/A, bitrate: N/A"))
    }
}
