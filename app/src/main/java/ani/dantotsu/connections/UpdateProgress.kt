package ani.dantotsu.connections

import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaType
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
            CoroutineScope(Dispatchers.IO).launch {
                sendProgress(media, progressInt, rescueMode, ::tellProgress)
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
