package ani.dantotsu.addons.download

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.FileNotFoundException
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
            if (mode == "rwt") open(address, "rw") else throw e
        }
        opened += file
        return file.fd
    }

    override fun close() {
        opened.forEach { runCatching { it.close() } }
        opened.clear()
    }

    companion object {
        fun isAddress(path: String) = path.startsWith("content://")
    }
}
