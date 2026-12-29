package ani.dantotsu.torrent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UtpTrialTest {
    private fun UtpTrial.on(wifiOnly: Boolean = false, proxy: Boolean = false, tcpOnly: Boolean = true) =
        isRunning(tcpOnly, wifiOnly, proxy)

    @Test
    fun `uTP is on until the last torrent that needs it is gone`() {
        val trial = UtpTrial()
        assertFalse(trial.on())
        assertTrue(trial.begin("ab"))
        assertFalse(trial.begin("AB"))
        assertTrue(trial.begin("cd"))
        assertTrue(trial.end("AB"))
        assertTrue(trial.on())
        assertTrue(trial.end("cd"))
        assertFalse(trial.end("cd"))
        assertFalse(trial.on())
    }

    @Test
    fun `no try against the network settings`() {
        val trial = UtpTrial().apply { begin("ab") }
        assertFalse(trial.on(wifiOnly = true))
        assertFalse(trial.on(proxy = true))
        assertFalse(trial.on(tcpOnly = false))
    }

    @Test
    fun `the setting itself is never written by the engine`() {
        val engine = File("src/main/java/ani/dantotsu/torrent/TorrentServerManager.kt").readText()
        assertFalse("setVal(PrefName.TorrentDisableUtp" in engine)
    }
}
