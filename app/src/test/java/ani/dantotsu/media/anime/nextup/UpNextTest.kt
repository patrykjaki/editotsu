package ani.dantotsu.media.anime.nextup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpNextTest {
    private val episode = 24 * 60_000L
    private val ending = 22 * 60_000L

    private fun at(positionMs: Long) = UpNextMoment(
        positionMs, episode, endingStartsMs = listOf(ending), hasNext = true, autoplays = true,
    )

    private fun shown(moment: UpNextMoment) = UpNext().stateAt("5", moment) is UpNextState.Shown

    @Test
    fun `it comes with the ending`() {
        assertFalse(shown(at(ending - 1)))
        assertEquals(UpNextState.Shown(0f), UpNext().stateAt("5", at(ending)))
    }

    @Test
    fun `without a known ending it comes near the end`() {
        assertEquals(episode - 30_000L, UpNext.startMs(episode, emptyList()))
        assertEquals("a short episode", 54_000L, UpNext.startMs(60_000L, emptyList()))
        assertNull(UpNext.startMs(0L, listOf(5L)))
    }

    @Test
    fun `an ending in the wrong place is not believed`() {
        assertEquals(episode - 30_000L, UpNext.startMs(episode, listOf(60_000L)))
        assertEquals("ending after the near-end mark", episode - 30_000L, UpNext.startMs(episode, listOf(episode - 5_000L)))
    }

    @Test
    fun `the ring is full when the episode ends`() {
        assertEquals(UpNextState.Shown(0.5f), UpNext().stateAt("5", at((ending + episode) / 2)))
        assertEquals(UpNextState.Shown(1f), UpNext().stateAt("5", at(episode)))
        assertEquals(UpNextState.Shown(1f), UpNext().stateAt("5", at(episode + 500)))
    }

    @Test
    fun `no ring when only a tap goes on`() {
        assertEquals(UpNextState.Shown(null), UpNext().stateAt("5", at(episode).copy(autoplays = false)))
    }

    @Test
    fun `each reason to stay away is enough`() {
        val now = at(ending + 1_000)
        assertTrue(shown(now))
        assertFalse(shown(now.copy(hasNext = false)))
        assertFalse(shown(now.copy(overlaysBlocked = true)))
        assertFalse(shown(now.copy(sleepsBeforeNext = true)))
        assertFalse(shown(now.copy(placeTaken = true)))
        assertEquals(UpNextState.Hidden, UpNext().stateAt(null, now))
    }

    @Test
    fun `stopping lasts for that episode, also after seeking back`() {
        val upNext = UpNext()
        assertFalse(upNext.isStopped("5"))
        upNext.stop("5")
        assertTrue(upNext.isStopped("5"))
        assertEquals(UpNextState.Hidden, upNext.stateAt("5", at(ending)))
        assertEquals(UpNextState.Hidden, upNext.stateAt("5", at(episode)))
        assertFalse(upNext.isStopped("6"))
        assertFalse(upNext.isStopped(null))
        assertEquals(UpNextState.Shown(0f), upNext.stateAt("6", at(ending)))
    }
}
