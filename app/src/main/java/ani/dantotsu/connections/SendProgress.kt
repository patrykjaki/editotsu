package ani.dantotsu.connections

import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.media.Media
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.Refresh

/** Writes [progress] to the lists in use, or queues it. [tell] gets the words for the player, those for elsewhere, and the number. */
internal suspend fun sendProgress(media: Media, progress: Int, rescueMode: Boolean, tell: (inPlayer: Int, elsewhere: Int, progress: Int) -> Unit) {
    // The page may have loaded without the account: ask the list before writing over it.
    val entry = if (rescueMode || media.userProgress != null) null else Anilist.query.listEntry(media.id)
    if (entry is ListEntry.Found) {
        media.userProgress = entry.progress
        media.userStatus = entry.status
    }
    val status = if (media.userStatus == "REPEATING") media.userStatus!! else "CURRENT"
    val send = if (entry == null) PendingProgressRules.shouldSend(progress, media.userProgress)
    else PendingProgressRules.shouldSend(progress, entry)
    if (send) {
        // Rescue mode does not call AniList; the update is queued for it.
        // Neither does a list that can't be read: the queue looks again before sending.
        val anilistOk = !rescueMode && entry != ListEntry.Unknown && Anilist.mutation.editList(
            media.id,
            progress,
            status = status
        )
        val malOk = when {
            !malUpdatesEnabled() || MAL.token == null || media.idMAL == null -> true
            entry == ListEntry.Unknown -> false
            else -> MAL.query.editList(media.idMAL, media.anime != null, progress, null, status)
        }
        val decision = PendingProgressRules.decide(
            PendingProgressUpdate(
                mediaId = media.id,
                idMAL = media.idMAL,
                isAnime = media.anime != null,
                progress = progress,
                status = status,
                onlyForward = true,
            ),
            rescueMode = rescueMode,
            anilistOk = anilistOk,
            malOk = malOk,
        )
        val known = decision.queue?.let { PendingProgressRules.alreadyQueued(PendingProgressStore.read(), it) } == true
        PendingProgressStore.update { list ->
            val raised = if (decision.advanceLocal) {
                PendingProgressRules.raiseQueuedProgress(list, media.id, progress)
            } else list
            decision.queue?.let { PendingProgressRules.enqueue(raised, it) } ?: raised
        }
        if (decision.advanceLocal) {
            // Upstream aa98472a anti-regression: userProgress advances
            // only after the primary tracker accepted the update.
            media.userProgress = progress
            tell(R.string.progress_saved_episode, R.string.setting_progress, progress)
        } else if (!known) {
            tell(R.string.progress_sync_later, R.string.progress_sync_later, progress)
        }
        if (decision.queue != null && !(rescueMode && malOk)) {
            PendingProgressRetry.arm()
        }
    }
    // Upstream 5ffa682b: progress updates must drop stale home/stories
    // caches (editList also invalidates them itself).
    Anilist.query.markHomePageCacheOld()
    Anilist.query.invalidateUserStatusCache()
    Refresh.all()
}

/**
 * Pure progress-sync decision (M7A G2): mirrors the exact gate in
 * `PlayerProgressManager.updateAniProgress` so the matrix can simulate a
 * logged-in user on plain JVM. Unlinked synthetic entries never sync —
 * checked first, independent of login/completion state.
 */
fun shouldSyncProgress(
    media: Media,
    incognito: Boolean,
    loggedIn: Boolean,
    episodeEnd: Boolean,
    episode0: Boolean,
    saveProgress: Boolean,
    updateForH: Boolean,
): Boolean {
    if (media.isUnlinkedPlayback()) return false
    if (incognito) return false
    if (!episodeEnd && !episode0) return false
    if (!loggedIn) return false
    if (!saveProgress) return false
    if (media.isAdult && !updateForH) return false
    return true
}
