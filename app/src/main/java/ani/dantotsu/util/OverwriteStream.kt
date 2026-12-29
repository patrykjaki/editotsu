package ani.dantotsu.util

import android.content.ContentResolver
import android.net.Uri
import java.io.OutputStream

/**
 * Opens a file that may already have content. Since Android 10 the plain mode "w" keeps the old length,
 * so a shorter new file would end with a piece of the old one.
 */
fun ContentResolver.openForOverwrite(uri: Uri): OutputStream? = openForOverwrite { openOutputStream(uri, it) }

internal fun openForOverwrite(open: (mode: String) -> OutputStream?): OutputStream? = try {
    open("wt")
} catch (e: IllegalArgumentException) {
    // Not every provider knows how to empty the file while opening it
    open("w")
}
