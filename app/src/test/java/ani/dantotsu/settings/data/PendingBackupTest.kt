package ani.dantotsu.settings.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PendingBackupTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun `a recreated screen still finds the backup`() {
        val payload = byteArrayOf(1, 2, 3)
        PendingBackup(dir.root).put(payload)
        assertArrayEquals(payload, PendingBackup(dir.root).take())
    }

    @Test
    fun `nothing stays behind once the backup is taken or dropped`() {
        val pending = PendingBackup(dir.root)
        pending.put(byteArrayOf(1))
        pending.take()
        assertNull(pending.take())
        pending.put(byteArrayOf(2))
        pending.clear()
        assertNull(pending.take())
        assertEquals(0, dir.root.listFiles()!!.size)
    }
}
