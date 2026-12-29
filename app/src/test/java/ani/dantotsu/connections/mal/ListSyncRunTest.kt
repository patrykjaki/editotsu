package ani.dantotsu.connections.mal

import ani.dantotsu.connections.mal.MalListSync.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListSyncRunTest {
    private fun write(vararg outcomes: Outcome): Pair<ListSyncWorker.Run, Boolean> {
        val run = ListSyncWorker.Run()
        return run to runBlocking { run.write(outcomes.toList()) { it } }
    }

    @Test
    fun `an entry that can not be written does not stop the ones after it`() {
        val (run, finished) = write(Outcome.FAILED, Outcome.WRITTEN, Outcome.FAILED, Outcome.FAILED, Outcome.WRITTEN)
        assertTrue(finished)
        assertEquals(2, run.written)
    }

    @Test
    fun `titles the other service does not have are no failure`() {
        val (run, finished) = write(*Array(10) { Outcome.NOT_THERE }, Outcome.WRITTEN)
        assertTrue(finished)
        assertEquals(1, run.written)
    }

    @Test
    fun `nothing getting through ends the run for now`() {
        val (run, finished) = write(*Array(ListSyncWorker.MAX_FAILED_IN_A_ROW) { Outcome.FAILED }, Outcome.WRITTEN)
        assertFalse(finished)
        assertEquals(0, run.written)
    }
}
