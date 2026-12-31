package ani.dantotsu.connections

import ani.dantotsu.connections.anilist.api.FuzzyDate
import kotlinx.serialization.Serializable

/**
 * A list edit that still has to reach AniList and/or MAL.
 *
 * Stored with java serialization; fields added later must keep a JVM default
 * (false / 0) that means the old behaviour, so entries written by older
 * builds still read as "AniList pending, MAL not involved".
 */
@Serializable
data class PendingProgressUpdate(
    val mediaId: Int,
    val idMAL: Int?,
    val isAnime: Boolean,
    val progress: Int,
    val status: String,
    val score: Int? = null,
    val rewatch: Int? = null,
    val notes: String? = null,
    val isPrivate: Boolean = false,
    val startDate: FuzzyDate? = null,
    val endDate: FuzzyDate? = null,
    val customLists: List<String>? = null,
    /** AniList already has this edit; only the MAL part is left. */
    val anilistDone: Boolean = false,
    /** MAL still needs this edit. */
    val malPending: Boolean = false,
    /** Sync runs in which a send was tried and failed. */
    val failedAttempts: Int = 0,
    /** Saved by watching or reading, not by the list editor: must never move the list back. */
    val onlyForward: Boolean = false,
) : java.io.Serializable {
    val isComplete: Boolean get() = anilistDone && !malPending

    companion object {
        private const val serialVersionUID = 2L
    }
}

/** What the user's list says about a title. */
sealed interface ListEntry {
    data class Found(val progress: Int, val status: String?) : ListEntry
    data object None : ListEntry
    /** The list could not be read. */
    data object Unknown : ListEntry
}

/** Pure rules for progress updates and the pending queue. */
object PendingProgressRules {
    /** A queued entry is dropped after this many failed sync runs (bad data never succeeds). */
    const val MAX_FAILED_ATTEMPTS = 10

    /** Only a forward update is sent; an equal or lower episode/chapter is ignored. */
    fun shouldSend(target: Int, current: Int?): Boolean = target > (current ?: -1)

    /**
     * The same for a title whose page didn't know its list entry. Marking it as started (0) needs
     * a readable list; a watched episode is kept, the queue checks the list again before sending.
     */
    fun shouldSend(target: Int, entry: ListEntry): Boolean = when (entry) {
        is ListEntry.Found -> shouldSend(target, entry.progress)
        ListEntry.None -> true
        ListEntry.Unknown -> target > 0
    }

    /** Leaving the player or opening a menu saves the same episode again; that is said only once. */
    fun alreadyQueued(queue: List<PendingProgressUpdate>, update: PendingProgressUpdate): Boolean =
        queue.any { it.mediaId == update.mediaId && it.isAnime == update.isAnime && (it.progress ?: -1) >= (update.progress ?: -1) }

    data class Decision(
        /** Set media.userProgress and show "Setting progress to N". */
        val advanceLocal: Boolean,
        /** Entry to put into the pending queue, or null. */
        val queue: PendingProgressUpdate?,
    )

    /**
     * Whether a watched episode is tracked at all. Rescue mode without any account is
     * watch-only: nothing is queued, so signing in later can't write old progress to a list.
     */
    fun tracksProgress(rescueMode: Boolean, malSignedIn: Boolean, anilistSignedIn: Boolean): Boolean =
        anilistSignedIn || (rescueMode && malSignedIn)

    /** Rescue mode has MAL as its primary tracker, so it always writes there. */
    fun sendsToMal(rescueMode: Boolean, followsAniList: Boolean): Boolean =
        rescueMode || followsAniList

    /**
     * Result of one progress update.
     *
     * Normal mode: AniList is the primary tracker, so local progress advances
     * only when AniList accepted it. Rescue mode: AniList is not called (it is
     * always queued, as before) and MAL is the primary.
     * Whatever failed is queued; MAL "ok" also covers "nothing to send"
     * (no MAL login or no MAL id).
     */
    fun decide(
        base: PendingProgressUpdate,
        rescueMode: Boolean,
        anilistOk: Boolean,
        malOk: Boolean,
    ): Decision {
        return if (rescueMode) {
            Decision(
                advanceLocal = malOk,
                queue = base.copy(anilistDone = false, malPending = !malOk),
            )
        } else {
            Decision(
                advanceLocal = anilistOk,
                queue = if (anilistOk && malOk) null
                else base.copy(anilistDone = anilistOk, malPending = !malOk),
            )
        }
    }

    /**
     * Put [new] into [existing]. One entry per media: an older entry's extra
     * fields (score, notes, dates from the list editor) are kept, progress
     * never goes backwards, and a part still owed by either entry stays owed.
     */
    fun enqueue(
        existing: List<PendingProgressUpdate>,
        new: PendingProgressUpdate,
    ): List<PendingProgressUpdate> {
        val old = existing.firstOrNull { it.mediaId == new.mediaId }
            ?: return existing + new
        val merged = new.copy(
            progress = maxOf(old.progress, new.progress),
            score = new.score ?: old.score,
            rewatch = new.rewatch ?: old.rewatch,
            notes = new.notes ?: old.notes,
            startDate = new.startDate ?: old.startDate,
            endDate = new.endDate ?: old.endDate,
            customLists = new.customLists ?: old.customLists,
            isPrivate = new.isPrivate || old.isPrivate,
            onlyForward = old.onlyForward && new.onlyForward,
            anilistDone = old.anilistDone && new.anilistDone,
            malPending = old.malPending || new.malPending,
            failedAttempts = 0,
        )
        return existing.filterNot { it.mediaId == new.mediaId } + merged
    }

    /**
     * Put an edit made by hand into [existing]. It replaces the queued one, progress may go down;
     * what [new] doesn't touch (null) stays as it was queued.
     */
    fun editByHand(
        existing: List<PendingProgressUpdate>,
        new: PendingProgressUpdate,
    ): List<PendingProgressUpdate> {
        val old = existing.firstOrNull { it.mediaId == new.mediaId }
        val edit = new.copy(
            score = new.score ?: old?.score,
            rewatch = new.rewatch ?: old?.rewatch,
            notes = new.notes ?: old?.notes,
            startDate = new.startDate ?: old?.startDate,
            endDate = new.endDate ?: old?.endDate,
            customLists = new.customLists ?: old?.customLists,
        )
        return existing.filterNot { it.mediaId == new.mediaId } + edit
    }

    /** What the queue holds after an edit by hand; null when it was not saved anywhere, so nothing is queued. */
    fun afterEdit(
        existing: List<PendingProgressUpdate>,
        edit: PendingProgressUpdate,
        rescueMode: Boolean,
        /** Null when that tracker was not asked. */
        anilistOk: Boolean?,
        malOk: Boolean?,
    ): List<PendingProgressUpdate>? {
        val saved = anilistOk == true || malOk == true || (rescueMode && malOk == null)
        if (!saved) return null
        val old = existing.firstOrNull { it.mediaId == edit.mediaId }
        // What an older edit still owes stays owed, but with the new values.
        val anilistOwed = rescueMode || anilistOk == false || old?.anilistDone == false
        val malOwed = malOk == false || old?.malPending == true
        if (!anilistOwed && !malOwed) return existing
        return editByHand(existing, edit.copy(anilistDone = !anilistOwed, malPending = malOwed))
    }

    /**
     * After a direct update to [progress] succeeded, a queued entry for the
     * same media must not later send a lower value and move the tracker back.
     */
    fun raiseQueuedProgress(
        existing: List<PendingProgressUpdate>,
        mediaId: Int,
        progress: Int,
    ): List<PendingProgressUpdate> = existing.map {
        if (it.mediaId == mediaId && it.progress < progress) it.copy(progress = progress) else it
    }

    /**
     * Write back the result of a sync run. [results] maps each entry the run
     * worked on to what is left of it (null = fully synced). Entries added or
     * replaced while the run was going are kept as they are.
     */
    fun applySyncResults(
        current: List<PendingProgressUpdate>,
        results: Map<PendingProgressUpdate, PendingProgressUpdate?>,
    ): List<PendingProgressUpdate> = current.mapNotNull { entry ->
        if (results.containsKey(entry)) results[entry] else entry
    }

    /** A tracker that could not be reached did not refuse the edit: as if it was not asked. */
    fun answer(ok: Boolean?, reachable: Boolean): Boolean? = ok.takeUnless { it == false && !reachable }

    /**
     * What is left of [update] after one sync run; null when nothing is left or it gave up.
     * [countFailure] is false for the quick retries after a run.
     */
    fun afterSyncRun(
        update: PendingProgressUpdate,
        anilistOk: Boolean?,
        malOk: Boolean?,
        countFailure: Boolean = true,
    ): PendingProgressUpdate? {
        var u = update
        if (anilistOk == true) u = u.copy(anilistDone = true)
        if (malOk == true) u = u.copy(malPending = false)
        if (u.isComplete) return null
        val failed = anilistOk == false || malOk == false
        if (failed && countFailure) u = u.copy(failedAttempts = u.failedAttempts + 1)
        return if (u.failedAttempts >= MAX_FAILED_ATTEMPTS) null else u
    }
}
