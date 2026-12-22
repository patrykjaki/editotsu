package ani.dantotsu.cloudstream

import java.io.File
import java.io.IOException

/** Swaps a plugin file without ever losing the one that works. */
internal object PluginFile {

    /**
     * Puts [fresh] in the place of [file] and tries it with [load]. When it does not load, the
     * previous file comes back, or nothing is left when there was none.
     */
    fun replace(file: File, fresh: File, load: () -> Boolean): Boolean {
        // Android 14+ refuses to load a writable dex file.
        if (!fresh.setReadOnly()) throw IOException("Cannot make ${fresh.name} read-only")
        val previous = File(file.parentFile, file.name + ".old")
        previous.delete()
        if (file.exists() && !file.renameTo(previous)) throw IOException("Cannot replace ${file.name}")
        val loaded = fresh.renameTo(file) && load()
        if (loaded) {
            previous.delete()
        } else {
            file.delete()
            previous.renameTo(file)
        }
        return loaded
    }
}
