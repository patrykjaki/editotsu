package ani.dantotsu.connections

import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.emptyMedia
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.findValidName
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Whether progress and list edits made in the app should also be written to MAL. */
fun malUpdatesEnabled(): Boolean = PendingProgressRules.sendsToMal(
    PrefManager.getVal(PrefName.RescueMode),
    PrefManager.getVal(PrefName.MalFollowsAniList),
)

fun updateProgress(media: Media, number: String) {
    // M7A G2: unlinked synthetic entries never sync — first line, before any
    // prefs/network touch, so this holds for every caller even logged in.
    if (media.isUnlinkedPlayback()) return
    val incognito: Boolean = PrefManager.getVal(PrefName.Incognito)
    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)

    val autoDelete = PrefManager.getCustomVal("auto_delete_downloads", false)
    if (autoDelete) {
        val type = if (media.anime != null) MediaType.ANIME else if (media.format == "NOVEL") MediaType.NOVEL else MediaType.MANGA
        val downloadsManager = Injekt.get<DownloadsManager>()
        val downloadedTypes = when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
        }
        val targetNum = ani.dantotsu.media.MediaNameAdapter.findChapterNumber(number)
        val downloadedType = downloadedTypes.find {
            it.titleName == media.mainName().findValidName() &&
            (it.chapterName == number.findValidName() ||
             (targetNum != null && ani.dantotsu.media.MediaNameAdapter.findChapterNumber(it.chapterName) == targetNum))
        }
        if (downloadedType != null) {
            if (type == MediaType.MANGA) {
                // Authoritative chapter delete via the service ownership barrier:
                // fire-and-forget removeDownload() would delete outside the barrier
                // and race a live or fresh re-download of the same chapter.
                val command = ani.dantotsu.download.manga.MangaAutoDelete.commandFor(downloadedType)
                currContext()?.let { context ->
                    val intent = android.content.Intent(
                        context,
                        ani.dantotsu.download.manga.MangaDownloaderService::class.java
                    ).apply {
                        action = ani.dantotsu.download.manga.MangaDownloaderService.ACTION_DELETE_CHAPTER
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_TITLE, command.title)
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_CHAPTER, command.chapter)
                        putExtra(ani.dantotsu.download.manga.MangaDownloaderService.EXTRA_UNIQUE_NUMBER, command.uniqueNumber)
                    }
                    androidx.core.content.ContextCompat.startForegroundService(context, intent)
                }
            } else {
                downloadsManager.removeDownload(downloadedType, toast = false) {}
            }
        }
    }

    val progressInt = ani.dantotsu.media.MediaNameAdapter.findEpisodeNumber(number)?.toInt()
        ?: number.toFloatOrNull()?.toInt()
        ?: return

    if (!incognito) {
        if (PendingProgressRules.tracksProgress(rescueMode, MAL.token != null, Anilist.token != null || Anilist.userid != null)) {
            val a = progressInt
            CoroutineScope(Dispatchers.IO).launch {
                // The page may have loaded without the account: ask the list before writing over it.
                val entry = if (rescueMode || media.userProgress != null) null else Anilist.query.listEntry(media.id)
                if (entry is ListEntry.Found) {
                    media.userProgress = entry.progress
                    media.userStatus = entry.status
                }
                val status = if (media.userStatus == "REPEATING") media.userStatus!! else "CURRENT"
                val send = if (entry == null) PendingProgressRules.shouldSend(a, media.userProgress)
                else PendingProgressRules.shouldSend(a, entry)
                if (send) {
                    // Rescue mode does not call AniList; the update is queued for it.
                    // Neither does a list that can't be read: the queue looks again before sending.
                    val anilistOk = !rescueMode && entry != ListEntry.Unknown && Anilist.mutation.editList(
                        media.id,
                        a,
                        status = status
                    )
                    val malOk = when {
                        !malUpdatesEnabled() || MAL.token == null || media.idMAL == null -> true
                        entry == ListEntry.Unknown -> false
                        else -> MAL.query.editList(media.idMAL, media.anime != null, a, null, status)
                    }
                    val decision = PendingProgressRules.decide(
                        PendingProgressUpdate(
                            mediaId = media.id,
                            idMAL = media.idMAL,
                            isAnime = media.anime != null,
                            progress = a,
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
                            PendingProgressRules.raiseQueuedProgress(list, media.id, a)
                        } else list
                        decision.queue?.let { PendingProgressRules.enqueue(raised, it) } ?: raised
                    }
                    if (decision.advanceLocal) {
                        // Upstream aa98472a anti-regression: userProgress advances
                        // only after the primary tracker accepted the update.
                        media.userProgress = a
                        tellProgress(R.string.progress_saved_episode, R.string.setting_progress, a)
                    } else if (!known) {
                        tellProgress(R.string.progress_sync_later, R.string.progress_sync_later, a)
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
        } else if (!rescueMode) {
            toast(currContext()?.getString(R.string.login_to_anilist_first))
        }
    } else {
        toast("Sneaky sneaky :3")
    }
}

/** What happened to the progress: on the player's own pill while it is open, elsewhere as a toast. */
private fun tellProgress(inPlayer: Int, elsewhere: Int, progress: Int) {
    val player = (currActivity() as? ani.dantotsu.media.anime.PlayerActivity)?.takeUnless { it.isFinishing }
    if (player != null) player.showProgressPill(player.getString(inPlayer, progress))
    else toast(currContext()?.getString(elsewhere, progress))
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

/**
 * Retries the pending queue when a network becomes available, and a few times after a run that
 * failed. Armed once per process, the first time an update stays queued; app start syncs on its own.
 */
object PendingProgressRetry {
    private const val RETRY_DELAY_MS = 5_000L
    private val AFTER_FAILURE_MS = listOf(30_000L, 120_000L, 600_000L)
    private val armed = java.util.concurrent.atomic.AtomicBoolean(false)
    private var job: kotlinx.coroutines.Job? = null

    fun arm() {
        if (!armed.compareAndSet(false, true)) return
        val context = currContext()?.applicationContext
        val cm = context?.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm == null) {
            armed.set(false)
            return
        }
        try {
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    schedule(RETRY_DELAY_MS, retry = 0)
                }
            })
        } catch (e: RuntimeException) {
            armed.set(false)
        }
    }

    /** After a run that left something behind; [retry] is the number of that run. */
    fun afterFailure(retry: Int) {
        arm()
        AFTER_FAILURE_MS.getOrNull(retry)?.let { schedule(it, retry + 1) }
    }

    @Synchronized
    private fun schedule(delayMs: Long, retry: Int) {
        job?.cancel()
        job = CoroutineScope(Dispatchers.IO).launch {
            kotlinx.coroutines.delay(delayMs)
            syncPendingProgressUpdates(retry)
        }
    }
}

/**
 * Sends an [edit] from the list editor to the trackers in use. What one of them did not take is
 * queued. False when none took it.
 */
suspend fun saveListEdit(
    edit: PendingProgressUpdate,
    toAniList: suspend () -> Boolean,
    toMal: suspend () -> Boolean,
): Boolean {
    val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
    val anilistOk = if (rescueMode || Anilist.token == null) null else toAniList()
    val malOk = if (malUpdatesEnabled() && MAL.token != null && edit.idMAL != null) toMal() else null
    var saved = false
    PendingProgressStore.update { queue ->
        val next = PendingProgressRules.afterEdit(queue, edit, rescueMode, anilistOk, malOk)
        saved = next != null
        next ?: queue
    }
    if (anilistOk == false || malOk == false) PendingProgressRetry.arm()
    return saved
}

private val pendingSyncRunning = java.util.concurrent.atomic.AtomicBoolean(false)

/**
 * Send queued list edits: the AniList part (not in rescue mode) and the MAL
 * part. Entries queued while a run is going are kept for the next run.
 * [retry] counts the quiet runs after one that failed; 0 is a run of its own.
 */
fun syncPendingProgressUpdates(retry: Int = 0) {
    val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
    val canAnilist = !rescueMode && Anilist.userid != null
    val canMal = MAL.token != null && malUpdatesEnabled()
    if (!canAnilist && !canMal) return
    fun owed(update: PendingProgressUpdate) =
        (canAnilist && !update.anilistDone) || (canMal && update.malPending)
    val work = PendingProgressStore.read().filter(::owed)
    if (work.isEmpty()) return
    fun online() = currContext()?.let { isOnline(it) } != false
    if (!online()) return PendingProgressRetry.arm()
    if (!pendingSyncRunning.compareAndSet(false, true)) return
    if (retry == 0) toast(currContext()?.getString(R.string.syncing_progress))
    CoroutineScope(Dispatchers.IO).launch {
        val results = mutableMapOf<PendingProgressUpdate, PendingProgressUpdate?>()
        // Only what this run sees counts: an older "AniList is down" may be long over.
        var anilistDown = false
        try {
            for (update in work) {
                var anilistOk: Boolean? = null
                var malOk: Boolean? = null
                if (canAnilist && !update.anilistDone && !anilistDown) {
                    anilistOk = try {
                        val lookup = if (update.idMAL != null && update.mediaId == update.idMAL) {
                            val type = if (update.isAnime) "ANIME" else "MANGA"
                            Anilist.query.lookupMediaIdByMal(update.idMAL, type)
                        } else {
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found(update.mediaId)
                        }
                        when (lookup) {
                            is ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found -> {
                                val entry = if (update.onlyForward) Anilist.query.listEntry(lookup.anilistId) else ListEntry.None
                                when {
                                    entry == ListEntry.Unknown -> false
                                    !PendingProgressRules.shouldSend(update.progress, entry) -> {
                                        // The list is already further along, so neither tracker needs this.
                                        malOk = true
                                        true
                                    }
                                    else -> Anilist.mutation.editList(
                                        mediaID = lookup.anilistId,
                                        progress = update.progress,
                                        score = update.score,
                                        repeat = update.rewatch,
                                        notes = update.notes,
                                        // Rewatching was set elsewhere meanwhile: watching on does not end it.
                                        status = update.status.takeUnless {
                                            it == "CURRENT" && (entry as? ListEntry.Found)?.status == "REPEATING"
                                        },
                                        // false is also the field's default for queued player/reader progress,
                                        // which knows nothing about privacy: only ever send "make private".
                                        private = update.isPrivate.takeIf { it },
                                        startedAt = update.startDate,
                                        completedAt = update.endDate,
                                        customList = update.customLists,
                                    )
                                }
                            }
                            // HTTP 429 / network error: keep queued for retry instead of dropping.
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.TransientError -> false
                            // Confirmed HTTP 200 with Media == null: genuinely not on AniList.
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.NotFound ->
                                !Anilist.anilistDisabledSignal
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                if (canMal && update.malPending && malOk == null) {
                    malOk = try {
                        MAL.query.editList(
                            update.idMAL,
                            update.isAnime,
                            update.progress,
                            update.score,
                            update.status,
                            update.rewatch,
                            update.startDate,
                            update.endDate,
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                if (anilistOk == false) anilistDown = Anilist.anilistDisabledSignal || !online()
                results[update] = PendingProgressRules.afterSyncRun(
                    update,
                    PendingProgressRules.answer(anilistOk, reachable = !anilistDown),
                    PendingProgressRules.answer(malOk, reachable = online()),
                    countFailure = retry == 0,
                )
            }
        } finally {
            PendingProgressStore.update { PendingProgressRules.applySyncResults(it, results) }
            pendingSyncRunning.set(false)
        }
        if (results.values.none { it != null && owed(it) }) {
            toast(currContext()?.getString(R.string.progress_synced))
        } else {
            if (retry == 0) toast(currContext()?.getString(R.string.progress_sync_failed))
            PendingProgressRetry.afterFailure(retry)
        }
        val sent = results.any { (before, after) ->
            after == null || after.anilistDone != before.anilistDone || after.malPending != before.malPending
        }
        if (sent) Refresh.all()
    }
}

private val pendingDeletionsRunning = java.util.concurrent.atomic.AtomicBoolean(false)

// sync changes to anilist in background
fun syncPendingDeletions() {
    if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) return
    if (Anilist.userid == null) return
    val pending: List<PendingDeletion> = try {
        PrefManager.getVal(PrefName.PendingDeletions, listOf())
    } catch (e: Exception) {
        PrefManager.setVal(PrefName.PendingDeletions, listOf<PendingDeletion>())
        return
    }
    if (pending.isEmpty()) return
    if (!pendingDeletionsRunning.compareAndSet(false, true)) return
    toast(currContext()?.getString(R.string.syncing_deletions, pending.size))
    CoroutineScope(Dispatchers.IO).launch {
        try {
            val completed = mutableSetOf<PendingDeletion>()
            for (deletion in pending) {
                if (Anilist.anilistDisabledSignal) break
                try {
                    val anilistId: Int = if (deletion.idMAL != null && deletion.mediaId == deletion.idMAL) {
                        val type = if (deletion.isAnime) "ANIME" else "MANGA"
                        when (val lookup = Anilist.query.lookupMediaIdByMal(deletion.idMAL, type)) {
                            is ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.Found -> lookup.anilistId
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.NotFound -> {
                                completed.add(deletion)
                                continue
                            }
                            ani.dantotsu.connections.anilist.AnilistQueries.MalLookupResult.TransientError -> continue
                        }
                    } else {
                        deletion.mediaId
                    }
                    // An unreadable list looks like "not on it", which would drop the deletion.
                    if (Anilist.query.listEntry(anilistId) == ListEntry.Unknown) continue
                    val fakeMedia = emptyMedia().copy(id = anilistId, idMAL = deletion.idMAL)
                    val listId = Anilist.query.userMediaDetails(fakeMedia).userListId
                    if (listId != null) {
                        val deleted = Anilist.mutation.deleteList(listId)
                        if (!deleted) continue
                    }
                    val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                    PrefManager.setCustomVal("removeList", removeList.minus(anilistId.toString()))
                    PendingProgressStore.update { current ->
                        current.filterNot { update ->
                            update.mediaId == deletion.mediaId ||
                                (deletion.idMAL != null && update.idMAL == deletion.idMAL && update.mediaId == update.idMAL)
                        }
                    }
                    if (!Anilist.anilistDisabledSignal) {
                        completed.add(deletion)
                    }
                } catch (_: Exception) {
                }
            }
            val latestPending: List<PendingDeletion> = try {
                PrefManager.getVal(PrefName.PendingDeletions, listOf())
            } catch (_: Exception) {
                pending
            }
            val remaining = latestPending.filterNot { it in completed }
            PrefManager.setVal(PrefName.PendingDeletions, remaining)
            if (remaining.isEmpty()) {
                toast(currContext()?.getString(R.string.sync_complete))
            } else {
                toast(currContext()?.getString(R.string.sync_partial))
            }

            Refresh.all()
        } finally {
            pendingDeletionsRunning.set(false)
        }
    }
}
