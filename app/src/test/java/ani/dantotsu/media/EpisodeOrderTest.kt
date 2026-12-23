package ani.dantotsu.media

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class EpisodeOrderTest {
    @Test
    fun `without a choice titles follow the setting`() {
        assertEquals(false, PrefName.NewestFirst.data.default)
        assertEquals(false, EpisodeOrder.resolve(EpisodeOrder.firstChoice(saved = false), newestFirst = false))
        assertEquals(true, EpisodeOrder.resolve(EpisodeOrder.firstChoice(saved = false), newestFirst = true))
    }

    @Test
    fun `a title turned around before keeps its order`() {
        assertEquals(true, EpisodeOrder.resolve(EpisodeOrder.firstChoice(saved = true), newestFirst = false))
    }

    @Test
    fun `the choice on a title's page wins`() {
        assertEquals(false, EpisodeOrder.resolve(EpisodeOrder.OLDEST, newestFirst = true))
        assertEquals(true, EpisodeOrder.resolve(EpisodeOrder.NEWEST, newestFirst = false))
    }

    @Test
    fun `holding a cover edits the list entry unless changed`() {
        assertEquals(CoverHold.EDIT.ordinal, PrefName.CoverHold.data.default)
    }
}
