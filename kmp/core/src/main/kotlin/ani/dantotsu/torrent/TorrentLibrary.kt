package ani.dantotsu.torrent

import ani.dantotsu.currContext
import ani.dantotsu.util.Logger
import java.io.File
import java.net.JarURLConnection

/** The engine's native part. It comes inside a jar, and the system can load it only from a file. */
object TorrentLibrary {
    val isThere: Boolean by lazy {
        runCatching {
            val system = System.getProperty("os.name").lowercase()
            val arm = System.getProperty("os.arch") == "aarch64"
            val name = when {
                "mac" in system -> "libtorrent4j.dylib"
                "win" in system -> "libtorrent4j.dll"
                else -> "libtorrent4j.so"
            }
            val folders = if (arm) listOf("arm64", "arm64-v8a", "aarch64") else listOf("x86_64", "x86-64", "amd64")
            val names = listOf(name, name.removePrefix("lib"))
            val from = folders.flatMap { folder -> names.map { "/lib/$folder/$it" } }.firstNotNullOfOrNull { TorrentLibrary::class.java.getResource(it) } ?: return@runCatching false
            val inside = from.openConnection().apply { useCaches = false }
            // Two builds of it can be equally long.
            val sum = (inside as? JarURLConnection)?.jarEntry?.crc ?: inside.lastModified
            val to = File(checkNotNull(currContext()).filesDir, "native/${java.lang.Long.toHexString(sum)}-$name")
            inside.getInputStream().use { input ->
                if (to.length() == inside.contentLengthLong) return@use
                to.parentFile.deleteRecursively()
                to.parentFile.mkdirs()
                to.outputStream().use(input::copyTo)
            }
            System.setProperty("libtorrent4j.jni.path", to.path)
            org.libtorrent4j.LibTorrent.version().isNotEmpty()
        }.onFailure { Logger.log("No torrent engine: $it") }.getOrDefault(false)
    }
}
