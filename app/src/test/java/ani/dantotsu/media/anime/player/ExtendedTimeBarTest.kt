package ani.dantotsu.media.anime.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtendedTimeBarTest {
    @Test
    fun `the played part stays inside the bar`() {
        assertEquals(0f, playedShare(5_000L, 0L), 0f)
        assertEquals(0.5f, playedShare(5_000L, 10_000L), 0f)
        assertEquals(1f, playedShare(12_000L, 10_000L), 0f)
        assertEquals(0f, playedShare(-1L, 10_000L), 0f)
    }
}
