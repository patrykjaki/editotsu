package ani.dantotsu.media

import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.PendingProgressStore
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.malUpdatesEnabled
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * Saves a short edit made by hand to AniList (in rescue mode: to the queue) and to MAL when it
 * follows. False when every list that was tried refused it. A null [isPrivate] leaves that alone.
 */
suspend fun saveListEntry(
    media: Media,
    progress: Int?,
    status: String,
    score: Int?,
    malScore: Int?,
    isPrivate: Boolean?,
): Boolean {
    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
    var anilistOk = true
    var malOk = true
    var malAttempted = false
    if (rescueMode) {
        val pending = PendingProgressUpdate(
            mediaId = media.id,
            idMAL = media.idMAL,
            isAnime = media.anime != null,
            progress = progress ?: 0,
            status = status,
            score = score,
            isPrivate = isPrivate ?: false,
        )
        PendingProgressStore.update { PendingProgressRules.editByHand(it, pending) }
    } else {
        anilistOk = Anilist.mutation.editList(
            mediaID = media.id,
            progress = progress,
            progressVolumes = media.userProgressVolumes,
            score = score,
            status = status,
            private = isPrivate,
        )
    }
    if (malUpdatesEnabled() && MAL.token != null && media.idMAL != null) {
        malAttempted = true
        malOk = MAL.query.editList(
            media.idMAL,
            media.anime != null,
            progress,
            malScore,
            status,
            start = media.userStartedAt,
            end = media.userCompletedAt,
        )
    }
    return (rescueMode && !malAttempted) || (!rescueMode && anilistOk) || (malAttempted && malOk)
}
