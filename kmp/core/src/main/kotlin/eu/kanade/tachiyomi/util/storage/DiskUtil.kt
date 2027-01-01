package eu.kanade.tachiyomi.util.storage

import java.io.File

object DiskUtil {
    /** What a folder takes on the disk. A streamed file is as long as the whole episode from the start, but only loaded pieces take space. */
    fun getDirectorySize(f: File): Long {
        if (!f.exists()) return 0
        return runCatching {
            val asked = ProcessBuilder("du", "-sk", f.path).redirectErrorStream(true).start()
            asked.inputStream.bufferedReader().readText().substringBefore('\t').trim().toLong() * 1024
        }.getOrElse { f.walkTopDown().filter(File::isFile).sumOf(File::length) }
    }
}
