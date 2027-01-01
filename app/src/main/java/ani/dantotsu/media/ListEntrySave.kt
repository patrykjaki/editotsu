package ani.dantotsu.media

import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.saveListEdit
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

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

/** All that can be set for a title on the list. */
data class ListEdit(
    val status: String,
    val progress: Int?,
    val volumes: Int?,
    val score: Int?,
    val malScore: Int?,
    val rewatches: Int?,
    val notes: String?,
    val isPrivate: Boolean,
    val started: FuzzyDate,
    val finished: FuzzyDate,
    val customLists: List<String>?,
)

/** Saves what was set in a list editor. */
suspend fun saveListEntry(media: Media, edit: ListEdit): Boolean {
    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
    // In rescue mode the page comes from MAL and doesn't know AniList's notes,
    // rewatches and dates: what wasn't changed here must not erase them.
    fun <T> T.ifEdited(shown: T): T? = takeIf { !rescueMode || it != shown }
    val rewatches = edit.rewatches?.ifEdited(media.userRepeat)
    val notes = edit.notes?.ifEdited(media.notes.orEmpty())
    val started = edit.started.ifEdited(media.userStartedAt)
    val finished = edit.finished.ifEdited(media.userCompletedAt)
    return saveListEdit(
        PendingProgressUpdate(
            mediaId = media.id,
            idMAL = media.idMAL,
            isAnime = media.anime != null,
            progress = edit.progress ?: media.userProgress ?: 0,
            status = edit.status,
            score = edit.score,
            rewatch = rewatches,
            notes = notes,
            isPrivate = edit.isPrivate,
            startDate = started,
            endDate = finished,
            customLists = edit.customLists,
        ),
        toAniList = {
            Anilist.mutation.editList(
                mediaID = media.id,
                progress = edit.progress,
                progressVolumes = edit.volumes,
                score = edit.score,
                repeat = rewatches,
                notes = notes,
                status = edit.status,
                private = edit.isPrivate,
                startedAt = started,
                completedAt = finished,
                customList = edit.customLists,
            )
        },
        toMal = {
            MAL.query.editList(media.idMAL, media.anime != null, edit.progress, edit.malScore, edit.status, rewatches, started, finished)
        },
    )
}
