package ani.dantotsu.connections

import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Whether progress and list edits made in the app should also be written to MAL. */
fun malUpdatesEnabled(): Boolean = PendingProgressRules.sendsToMal(
    PrefManager.getVal(PrefName.RescueMode),
    PrefManager.getVal(PrefName.MalFollowsAniList),
)

/** Reads and writes the pending progress queue; all changes go through [update]. */
object PendingProgressStore {
    private val lock = Any()

    fun read(): List<PendingProgressUpdate> = synchronized(lock) {
        try {
            PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
        } catch (e: Exception) {
            PrefManager.setVal(PrefName.PendingProgressUpdates, listOf<PendingProgressUpdate>())
            listOf()
        }
    }

    fun update(change: (List<PendingProgressUpdate>) -> List<PendingProgressUpdate>) {
        synchronized(lock) {
            PrefManager.setVal(PrefName.PendingProgressUpdates, change(read()))
        }
    }
}
