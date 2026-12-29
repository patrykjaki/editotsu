package ani.dantotsu.media.anime.nextup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinaleTest {
    private val last = EndedEpisode(12.0, totalEpisodes = 12, moreInList = false, showFinished = true, moreToAir = false)

    private fun offer(
        ended: EndedEpisode = last,
        shownBefore: Boolean = false,
        canScore: Boolean = true,
        adult: Boolean = false,
        sequels: List<RelatedTitle> = emptyList(),
        similar: List<RelatedTitle> = emptyList(),
    ) = Finale.offer(ended, shownBefore, canScore, adult, sequels, similar)

    private fun anime(id: Int, status: String? = null, adult: Boolean = false) = RelatedTitle(id, true, adult, status)

    @Test
    fun `only the last episode of the show counts`() {
        assertTrue(Finale.isLastEpisode(last))
        assertFalse("a source that is missing episodes", Finale.isLastEpisode(last.copy(number = 9.0)))
        assertFalse(Finale.isLastEpisode(last.copy(moreInList = true)))
        assertTrue("the finale came out today", Finale.isLastEpisode(last.copy(showFinished = false)))
        assertFalse(
            "a second season counted on from the first",
            Finale.isLastEpisode(last.copy(number = 13.0, showFinished = false, moreToAir = true)),
        )
    }

    @Test
    fun `an unknown count or a film without a number needs a finished show`() {
        assertTrue(Finale.isLastEpisode(last.copy(totalEpisodes = null)))
        assertFalse(Finale.isLastEpisode(last.copy(totalEpisodes = null, showFinished = false)))
        assertTrue(Finale.isLastEpisode(last.copy(number = null, totalEpisodes = 1)))
        assertFalse(Finale.isLastEpisode(last.copy(number = null)))
    }

    @Test
    fun `the sequel goes before other tips`() {
        val both = offer(sequels = listOf(anime(2)), similar = listOf(anime(3)))
        assertEquals(FinaleOffer(true, FinaleNext.SEQUEL, listOf(2)), both)
    }

    @Test
    fun `a seen sequel or a manga gives way to tips`() {
        val sequels = listOf(anime(2, "COMPLETED"), anime(5, "DROPPED"), RelatedTitle(4, isAnime = false))
        assertEquals(listOf(3), offer(sequels = sequels, similar = listOf(anime(3)))?.titleIds)
        assertEquals("a started sequel stays", listOf(2), offer(sequels = listOf(anime(2, "CURRENT")))?.titleIds)
    }

    @Test
    fun `tips are at most three new titles fit for this show`() {
        val tips = listOf(anime(1, "CURRENT"), anime(2, adult = true), anime(3, "PLANNING"), anime(3), anime(4), anime(5), anime(6))
        assertEquals(FinaleOffer(true, FinaleNext.SIMILAR, listOf(3, 4, 5)), offer(similar = tips))
        assertEquals(listOf(2, 3, 4), offer(similar = tips, adult = true)?.titleIds)
    }

    @Test
    fun `signed out still gets the sequel, and nothing to offer means no sheet`() {
        assertEquals(FinaleOffer(false, FinaleNext.SEQUEL, listOf(2)), offer(canScore = false, sequels = listOf(anime(2))))
        assertNull(offer(canScore = false))
        assertEquals(FinaleOffer(true, FinaleNext.NOTHING, emptyList()), offer())
        assertNull(offer(shownBefore = true, sequels = listOf(anime(2))))
    }

    @Test
    fun `the score is saved on a finished entry`() {
        assertEquals(FinishedEntry(12, "COMPLETED"), Finale.finishedEntry(12, 24.0, "CURRENT"))
        assertEquals(FinishedEntry(7, "COMPLETED"), Finale.finishedEntry(null, 7.0, null))
        assertEquals("REPEATING", Finale.finishedEntry(12, 12.0, "REPEATING")?.status)
        assertNull(Finale.finishedEntry(null, null, null))
    }

    @Test
    fun `save works once per change and again after a failure`() {
        val open = FinaleState(offer()!!)
        assertFalse(open.canSave)
        val edited = open.edit(80)
        assertTrue(edited.canSave)
        assertFalse(edited.startSaving().canSave)
        assertTrue(edited.startSaving().finishSaving(ok = false).canSave)
        val saved = edited.startSaving().finishSaving(ok = true)
        assertFalse(saved.canSave)
        assertTrue(saved.edit(90).canSave)
        assertFalse(saved.edit(null).canSave)
    }

    @Test
    fun `the log survives storage and broken text`() {
        val log = FinaleLog() + 5 + 7 + 5
        assertEquals(listOf(5, 7), log.shown)
        assertEquals("""{"version":1,"shown":[5,7]}""", log.encode())
        assertEquals(log, FinaleLog.decode(log.encode()))
        assertTrue(7 in FinaleLog.decode("""{"version":2,"shown":[7],"later":true}"""))
        assertEquals(FinaleLog(), FinaleLog.decode(""))
    }
}
