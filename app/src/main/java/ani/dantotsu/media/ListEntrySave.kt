package ani.dantotsu.media

import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.saveListEdit

/**
 * Saves a short edit made by hand to the trackers in use; what one of them did not take waits in the
 * queue. False when none took it. A null [isPrivate] leaves that alone.
 */
suspend fun saveListEntry(
    media: Media,
    progress: Int?,
    status: String,
    score: Int?,
    malScore: Int?,
    isPrivate: Boolean?,
): Boolean = saveListEdit(
    PendingProgressUpdate(
        mediaId = media.id,
        idMAL = media.idMAL,
        isAnime = media.anime != null,
        progress = progress ?: media.userProgress ?: 0,
        status = status,
        score = score,
        isPrivate = isPrivate ?: false, // the queue only ever sends "make private"
    ),
    toAniList = {
        Anilist.mutation.editList(
            mediaID = media.id,
            progress = progress,
            progressVolumes = media.userProgressVolumes,
            score = score,
            status = status,
            private = isPrivate,
        )
    },
    toMal = {
        MAL.query.editList(
            media.idMAL,
            media.anime != null,
            progress,
            malScore,
            status,
            start = media.userStartedAt,
            end = media.userCompletedAt,
        )
    },
)
