package ani.dantotsu.connections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingProgressRulesTest {

    private fun entry(id: Int = 1, progress: Int = 5) = PendingProgressUpdate(
        mediaId = id, idMAL = 100 + id, isAnime = true, progress = progress, status = "CURRENT",
    )

    @Test
    fun `mal gets updates only when enabled or in rescue mode`() {
        assertTrue(PendingProgressRules.sendsToMal(rescueMode = false, followsAniList = true))
        assertFalse(PendingProgressRules.sendsToMal(rescueMode = false, followsAniList = false))
        assertTrue(PendingProgressRules.sendsToMal(rescueMode = true, followsAniList = false))
    }

    @Test
    fun `already ahead or equal is not sent`() {
        assertFalse(PendingProgressRules.shouldSend(4, 5))
        assertFalse(PendingProgressRules.shouldSend(5, 5))
        assertTrue(PendingProgressRules.shouldSend(6, 5))
        assertTrue(PendingProgressRules.shouldSend(0, null))
    }

    @Test
    fun `a finished title is never set back when its page did not know the list`() {
        val finished = ListEntry.Found(12, "COMPLETED")
        assertFalse(PendingProgressRules.shouldSend(0, finished))
        assertFalse(PendingProgressRules.shouldSend(1, finished))
        assertTrue(PendingProgressRules.shouldSend(13, finished))
    }

    @Test
    fun `a title is only marked as started when the list could be read`() {
        assertTrue(PendingProgressRules.shouldSend(0, ListEntry.None))
        assertFalse(PendingProgressRules.shouldSend(0, ListEntry.Unknown))
        assertTrue(PendingProgressRules.shouldSend(3, ListEntry.Unknown))
    }

    @Test
    fun `an edit made by hand may lower the progress, watching may not`() {
        val watched = entry(progress = 3).copy(onlyForward = true)
        assertTrue(PendingProgressRules.enqueue(listOf(watched), watched).single().onlyForward)
        assertFalse(PendingProgressRules.enqueue(listOf(entry()), watched).single().onlyForward)
        assertFalse(PendingProgressRules.enqueue(listOf(watched), entry()).single().onlyForward)
    }

    @Test
    fun `success on both trackers advances and queues nothing`() {
        val d = PendingProgressRules.decide(entry(), rescueMode = false, anilistOk = true, malOk = true)
        assertTrue(d.advanceLocal)
        assertNull(d.queue)
    }

    @Test
    fun `anilist failure does not advance and queues both parts that failed`() {
        val d = PendingProgressRules.decide(entry(), rescueMode = false, anilistOk = false, malOk = false)
        assertFalse(d.advanceLocal)
        val q = d.queue!!
        assertFalse(q.anilistDone)
        assertTrue(q.malPending)
    }

    @Test
    fun `mal failure alone advances and queues only the mal part`() {
        val d = PendingProgressRules.decide(entry(), rescueMode = false, anilistOk = true, malOk = false)
        assertTrue(d.advanceLocal)
        assertTrue(d.queue!!.anilistDone)
        assertTrue(d.queue!!.malPending)
    }

    @Test
    fun `rescue mode always queues anilist and advances on mal success`() {
        val ok = PendingProgressRules.decide(entry(), rescueMode = true, anilistOk = false, malOk = true)
        assertTrue(ok.advanceLocal)
        assertFalse(ok.queue!!.anilistDone)
        assertFalse(ok.queue!!.malPending)

        val fail = PendingProgressRules.decide(entry(), rescueMode = true, anilistOk = false, malOk = false)
        assertFalse(fail.advanceLocal)
        assertTrue(fail.queue!!.malPending)
    }

    @Test
    fun `enqueue keeps one entry per media, keeps editor fields and never lowers progress`() {
        val old = entry(progress = 7).copy(notes = "note", score = 80, anilistDone = true, malPending = true)
        val other = entry(id = 2)
        val list = PendingProgressRules.enqueue(listOf(old, other), entry(progress = 6))
        assertEquals(2, list.size)
        val merged = list.single { it.mediaId == 1 }
        assertEquals(7, merged.progress)
        assertEquals("note", merged.notes)
        assertEquals(80, merged.score)
        assertFalse(merged.anilistDone)
        assertTrue(merged.malPending)
    }

    @Test
    fun `a direct success raises a lower queued progress`() {
        val list = PendingProgressRules.raiseQueuedProgress(listOf(entry(progress = 3), entry(id = 2, progress = 1)), 1, 5)
        assertEquals(5, list.single { it.mediaId == 1 }.progress)
        assertEquals(1, list.single { it.mediaId == 2 }.progress)
    }

    @Test
    fun `sync run removes finished entries and counts failures`() {
        val e = entry().copy(malPending = true)
        assertNull(PendingProgressRules.afterSyncRun(e, anilistOk = true, malOk = true))
        val left = PendingProgressRules.afterSyncRun(e, anilistOk = true, malOk = false)!!
        assertTrue(left.anilistDone)
        assertEquals(1, left.failedAttempts)
        // Rescue mode: AniList not tried, MAL done; AniList part stays.
        val rescue = PendingProgressRules.afterSyncRun(e, anilistOk = null, malOk = true)!!
        assertFalse(rescue.anilistDone)
        assertEquals(0, rescue.failedAttempts)
    }

    @Test
    fun `a tracker that could not be reached never uses up the tries`() {
        val e = entry().copy(failedAttempts = PendingProgressRules.MAX_FAILED_ATTEMPTS - 1)
        val unreached = PendingProgressRules.answer(false, reachable = false)
        assertEquals(e, PendingProgressRules.afterSyncRun(e, anilistOk = unreached, malOk = null))
        assertEquals(false, PendingProgressRules.answer(false, reachable = true))
        assertEquals(true, PendingProgressRules.answer(true, reachable = false))
        // neither do the quick retries after a failed run
        assertEquals(e, PendingProgressRules.afterSyncRun(e, anilistOk = false, malOk = null, countFailure = false))
    }

    @Test
    fun `entry is dropped after too many failed runs`() {
        val e = entry().copy(failedAttempts = PendingProgressRules.MAX_FAILED_ATTEMPTS - 1)
        assertNull(PendingProgressRules.afterSyncRun(e, anilistOk = false, malOk = null))
    }

    @Test
    fun `sync results keep entries queued during the run`() {
        val a = entry(id = 1)
        val b = entry(id = 2)
        val c = entry(id = 3)
        val newerA = entry(id = 1, progress = 9)
        // Run worked on a and b; meanwhile a was replaced and c was added.
        val current = listOf(newerA, b, c)
        val out = PendingProgressRules.applySyncResults(current, mapOf(a to null, b to null))
        assertEquals(listOf(newerA, c), out)
    }

    @Test
    fun `rescue mode without any account tracks nothing`() {
        assertFalse(PendingProgressRules.tracksProgress(rescueMode = true, malSignedIn = false, anilistSignedIn = false))
        assertFalse(PendingProgressRules.tracksProgress(rescueMode = false, malSignedIn = true, anilistSignedIn = false))
    }

    @Test
    fun `rescue mode with either account keeps tracking`() {
        assertTrue(PendingProgressRules.tracksProgress(rescueMode = true, malSignedIn = true, anilistSignedIn = false))
        assertTrue(PendingProgressRules.tracksProgress(rescueMode = true, malSignedIn = false, anilistSignedIn = true))
        assertTrue(PendingProgressRules.tracksProgress(rescueMode = false, malSignedIn = false, anilistSignedIn = true))
    }

    @Test
    fun `an edit by hand replaces the queued one but keeps what it did not touch`() {
        val queued = entry(progress = 8).copy(score = 80, notes = "mine", rewatch = 2)
        val edited = PendingProgressRules.editByHand(listOf(queued, entry(id = 2)), entry(progress = 3).copy(score = 60))
        assertEquals(listOf(2, 1), edited.map { it.mediaId })
        assertEquals(entry(progress = 3).copy(score = 60, notes = "mine", rewatch = 2), edited.last())
    }

    private fun afterEdit(
        queue: List<PendingProgressUpdate> = emptyList(),
        rescue: Boolean = false,
        anilist: Boolean? = null,
        mal: Boolean? = null,
    ) = PendingProgressRules.afterEdit(queue, entry(progress = 3), rescue, anilist, mal)

    @Test
    fun `an edit only one tracker took is queued for the other`() {
        assertEquals(listOf(entry(progress = 3)), afterEdit(anilist = false, mal = true))
        assertEquals(
            listOf(entry(progress = 3).copy(anilistDone = true, malPending = true)),
            afterEdit(anilist = true, mal = false),
        )
        assertEquals(emptyList<PendingProgressUpdate>(), afterEdit(anilist = true, mal = true))
        assertEquals(emptyList<PendingProgressUpdate>(), afterEdit(anilist = true))
        assertEquals(emptyList<PendingProgressUpdate>(), afterEdit(mal = true))
    }

    @Test
    fun `an edit nobody took is not queued behind the user's back`() {
        assertNull(afterEdit(anilist = false, mal = false))
        assertNull(afterEdit(anilist = false))
        assertNull(afterEdit())
        assertNull(afterEdit(rescue = true, mal = false))
    }

    @Test
    fun `rescue mode queues for AniList once MAL took it`() {
        assertEquals(listOf(entry(progress = 3)), afterEdit(rescue = true, mal = true))
        assertEquals(listOf(entry(progress = 3)), afterEdit(rescue = true))
    }

    @Test
    fun `an older queued edit can not overwrite a newer one that went through`() {
        val queued = entry(progress = 8).copy(notes = "mine")
        assertEquals(listOf(entry(progress = 3).copy(notes = "mine")), afterEdit(listOf(queued), anilist = true))
    }

    @Test
    fun `the same episode again is not news`() {
        val queue = listOf(entry(progress = 3))
        assertTrue(PendingProgressRules.alreadyQueued(queue, entry(progress = 3)))
        assertTrue(PendingProgressRules.alreadyQueued(queue, entry(progress = 2)))
        assertFalse(PendingProgressRules.alreadyQueued(queue, entry(progress = 4)))
        assertFalse(PendingProgressRules.alreadyQueued(queue, entry(progress = 3).copy(mediaId = 999)))
        assertFalse(PendingProgressRules.alreadyQueued(emptyList(), entry(progress = 3)))
    }
}
