package ani.dantotsu.media.manga

import android.util.LruCache

class MangaCache {
    // HOLD2 bitmap-cache correction: the M4 candidate added a Bitmap LRU
    // here, but its budget was 30 KiB (sizeOf KiB vs maxSize 30), it had no
    // put callers, and sharing decoded Bitmaps across adapter/dialog owners
    // that recycle() them risks recycled-bitmap crashes. The unused path is
    // removed rather than claimed; ImageData caching is unchanged.
    private val maxEntries = 500
    private val cache = LruCache<String, ImageData>(maxEntries)

    @Synchronized
    fun put(key: String, imageDate: ImageData) {
        cache.put(key, imageDate)
    }

    @Synchronized
    fun get(key: String): ImageData? = cache.get(key)

    @Synchronized
    fun remove(key: String) {
        cache.remove(key)
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
    }

    fun size(): Int = cache.size()


}
