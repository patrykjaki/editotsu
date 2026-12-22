package ani.dantotsu.download.manga

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsPageFragment
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.snackString

class OfflineMangaFragment : DownloadsPageFragment(
    title = R.string.offline_manga_novels,
    searchHint = R.string.offline_search_manga,
    emptyTitle = R.string.offline_empty_manga_title,
    emptyBody = R.string.offline_empty_manga_body,
    settingsPage = SettingsDialogFragment.Companion.PageType.OfflineMANGA,
) {
    /**
     * Ordered scope-delete completion (whole-title / purge-all). Refreshes the grid
     * only on success; on failure the entries stay (files + metadata intact) and the
     * failure surfaces instead.
     */
    private val scopeDeleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != MangaDownloaderService.ACTION_MANGA_SCOPE_DELETED) return
            if (intent.getBooleanExtra(MangaDownloaderService.EXTRA_MANGA_DELETE_FAILED, false)) {
                snackString("Couldn't delete it")
                return
            }
            if (intent.getBooleanExtra(MangaDownloaderService.EXTRA_MANGA_DELETED, false)) load()
        }
    }

    override fun downloads() = downloadManager.mangaDownloadedTypes + downloadManager.novelDownloadedTypes

    /** Drops manga entries whose pages are incomplete, so a stale COMPLETE marker is not trusted. */
    override suspend fun beforeLoad() {
        downloadManager.reconcileIncompleteDownloads()
    }

    override fun delete(title: String, type: MediaType) {
        if (type != MediaType.MANGA) return super.delete(title, type)
        // Authoritative title delete via the non-exported service.
        val intent = Intent(requireContext(), MangaDownloaderService::class.java).apply {
            action = MangaDownloaderService.ACTION_DELETE_TITLE
            putExtra(MangaDownloaderService.EXTRA_TITLE, title)
        }
        ContextCompat.startForegroundService(requireContext(), intent)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ContextCompat.registerReceiver(
            requireContext(),
            scopeDeleteReceiver,
            IntentFilter(MangaDownloaderService.ACTION_MANGA_SCOPE_DELETED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        runCatching { requireContext().unregisterReceiver(scopeDeleteReceiver) }
    }
}
