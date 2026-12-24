package ani.dantotsu.others

import com.bumptech.glide.load.Key
import com.bumptech.glide.load.engine.cache.DiskCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NonEmptyDiskCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val key = Key { }

    private inner class Files(var file: File?) : DiskCache {
        override fun get(key: Key) = file
        override fun put(key: Key, writer: DiskCache.Writer) = Unit
        override fun delete(key: Key) { file = null }
        override fun clear() = Unit
    }

    @Test
    fun anEmptyFileIsDroppedAndLoadedAgain() {
        val files = Files(tmp.newFile())
        assertNull(NonEmptyDiskCache(files).get(key))
        assertNull(files.file)
    }

    @Test
    fun aPictureIsKept() {
        val picture = tmp.newFile().apply { writeText("x") }
        assertEquals(picture, NonEmptyDiskCache(Files(picture)).get(key))
    }
}
