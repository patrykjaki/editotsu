package ani.dantotsu.others

import com.bumptech.glide.load.Key
import com.bumptech.glide.load.engine.cache.DiskCache
import java.io.File

/**
 * An interrupted download can leave an empty file behind, and the picture then stays blank for as
 * long as it is cached. An empty file counts as missing here, so the picture is loaded again.
 */
class NonEmptyDiskCache(private val files: DiskCache) : DiskCache by files {
    override fun get(key: Key): File? {
        val file = files.get(key) ?: return null
        if (file.length() > 0L) return file
        files.delete(key)
        return null
    }
}
