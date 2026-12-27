package eu.kanade.tachiyomi.util.storage

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiskUtilTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a half loaded stream counts only what was loaded`() {
        assertEquals(49L, DiskUtil.usedBytes(length = 825, allocated = 49))
    }

    @Test
    fun `a full file counts its length, not the rounded up blocks`() {
        assertEquals(825L, DiskUtil.usedBytes(length = 825, allocated = 4096))
        assertEquals(825L, DiskUtil.usedBytes(length = 825, allocated = null))
    }

    @Test
    fun `folders add up with their subfolders`() {
        folder.newFile("a").writeBytes(ByteArray(10))
        folder.newFolder("sub").resolve("b").writeBytes(ByteArray(5))
        assertEquals(15L, DiskUtil.getDirectorySize(folder.root))
        assertEquals(0L, DiskUtil.getDirectorySize(folder.root.resolve("missing")))
    }
}
