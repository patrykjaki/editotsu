package ani.dantotsu.addons.download

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * FFmpeg arguments for files that may sit in a folder the user picked. Those have no path, only an
 * address, so they are opened here and handed over as a number ("fd:"). FFmpegKit's own way ("saf:")
 * needs its own libavformat, and the one in the app is mpv's. Close it once FFmpeg is done.
 */
internal class FfmpegFiles(private val open: (address: String, mode: String) -> ParcelFileDescriptor) : Closeable {
    constructor(resolver: ContentResolver) : this({ address, mode ->
        resolver.openFileDescriptor(Uri.parse(address), mode) ?: throw IOException("Could not open the file")
    })

    private val opened = mutableListOf<ParcelFileDescriptor>()

    fun input(path: String): String =
        if (isAddress(path)) "-fd ${number(path, "r")} -i fd:" else "-i \"$path\""

    fun output(path: String): String =
        if (isAddress(path)) "-f matroska -fd ${number(path, "rwt")} -y fd:" else "-y \"$path\""

    private fun number(address: String, mode: String): Int {
        val file = try {
            open(address, mode)
        } catch (e: FileNotFoundException) {
            throw e
        } catch (e: IllegalArgumentException) {
            // Not every provider knows how to empty the file while opening it
            if (mode == "rwt") open(address, "rw").also(::empty) else throw e
        }
        opened += file
        return file.fd
    }

    /** The old end would stay behind a shorter new file. Not closed: the stream only borrows the open file. */
    private fun empty(file: ParcelFileDescriptor) {
        runCatching { FileOutputStream(file.fileDescriptor).channel.truncate(0) }
    }

    /** For a command that runs on after [start]: closes the files here when it could not be started at all. */
    inline fun <T> closeIfFailed(start: () -> T): T = try {
        start()
    } catch (e: Throwable) {
        close()
        throw e
    }

    override fun close() {
        opened.forEach { runCatching { it.close() } }
        opened.clear()
    }

    companion object {
        private val DURATION = Regex("""Duration: (\d+):(\d\d):(\d\d)""")

        /** The length FFmpeg names in its [log] when it opens a file, the first one's; null when it doesn't say. */
        fun durationMs(log: CharSequence): Long? = DURATION.find(log)?.destructured?.let { (h, m, s) ->
            ((h.toLong() * 60 + m.toLong()) * 60 + s.toLong()) * 1000
        }?.takeIf { it > 0 }

        fun isAddress(path: String) = path.startsWith("content://")
    }
}
