package ani.dantotsu.settings.data

import eu.kanade.tachiyomi.util.storage.DiskUtil
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemSettingStorageBinding
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.novel.NovelDownloaderService
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.openForOverwrite
import ani.dantotsu.toast
import ani.dantotsu.torrent.TorrentCacheManager
import ani.dantotsu.util.LauncherWrapper
import ani.dantotsu.util.SizeFormatter
import com.anggrayudi.storage.file.getAbsolutePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings > Data & storage ([DataScreen]). The rows live in [DataScreen]; this activity
 * holds what they need from an activity: file pickers, the purge-done receiver and the
 * cache size, which is measured in the background.
 */
class SettingsDataActivity : SettingsScreenActivity() {
    override val screen get() = DataScreen

    internal lateinit var folderPicker: LauncherWrapper
    internal lateinit var openBackup: ActivityResultLauncher<Array<String>>
    private var createDocumentLauncher: ActivityResultLauncher<String>? = null
    private val pendingBackup by lazy { PendingBackup(cacheDir) }
    private var purgeDoneReceiver: android.content.BroadcastReceiver? = null

    /** Bytes in the app cache dirs; null until measured. */
    internal var cacheSize: Long? = null
        private set

    /** Empty until measured. */
    internal var torrentCacheSize: String = ""
        private set

    override fun onScreenCreate(savedInstanceState: Bundle?) {
        folderPicker = LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())
        openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreFromUri(uri) }
        createDocumentLauncher =
            registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
                // User-chosen destination; one stream write, a failure deletes nothing else.
                if (uri == null) {
                    pendingBackup.clear()
                } else {
                    try {
                        val payload = pendingBackup.take() ?: throw Exception("Nothing to back up")
                        contentResolver.openForOverwrite(uri)?.use { out -> out.write(payload) }
                            ?: throw Exception("Could not open destination")
                        toast(getString(R.string.backup_saved,
                            DocumentFile.fromSingleUri(this, uri)?.name.orEmpty()))
                    } catch (e: Exception) {
                        e.printStackTrace()
                        toast(getString(R.string.error_saving_settings))
                    }
                }
            }
        // A new screen has no picker open, so this would be a leftover.
        if (savedInstanceState == null) pendingBackup.clear()
        calculateCacheSize()
        lifecycleScope.launch(Dispatchers.IO) { measureTorrentCache() }
        registerPurgeDoneReceivers()
    }

    /** Ask where to save [payload] as [name]. */
    internal fun saveBackup(payload: ByteArray, name: String) {
        try {
            pendingBackup.put(payload)
        } catch (e: java.io.IOException) {
            pendingBackup.clear()
            toast(getString(R.string.error_saving_settings))
            return
        }
        createDocumentLauncher?.launch(name)
    }

    /**
     * Purge completion arrives from the services (cancel, join, purge, report). Refresh
     * storage on either outcome; say so when it timed out instead of pretending success.
     */
    private fun registerPurgeDoneReceivers() {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                val success = intent?.getBooleanExtra(AnimeDownloaderService.EXTRA_PURGE_SUCCESS, true) != false &&
                    intent?.getBooleanExtra(NovelDownloaderService.EXTRA_PURGE_SUCCESS, true) != false
                refresh()
                if (!success) toast(getString(R.string.purge_incomplete))
            }
        }
        purgeDoneReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            android.content.IntentFilter().apply {
                addAction(AnimeDownloaderService.ACTION_PURGE_ALL_ANIME_DONE)
                addAction(NovelDownloaderService.ACTION_PURGE_ALL_NOVEL_DONE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onDestroy() {
        purgeDoneReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
            purgeDoneReceiver = null
        }
        super.onDestroy()
    }

    /** Fills the storage card. */
    internal fun bindStorage(b: ItemSettingStorageBinding) {
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.blockCountLong * stat.blockSizeLong
            val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
            val usedBytes = totalBytes - availableBytes
            b.storageProgressBar.progress = if (totalBytes > 0) ((usedBytes * 100) / totalBytes).toInt() else 0
            b.storageAvailableText.text = getString(
                R.string.storage_available_info,
                Formatter.formatFileSize(this, availableBytes),
                Formatter.formatFileSize(this, totalBytes),
            )
            b.storageDirectoryText.text = getString(R.string.storage_downloads_path, downloadsPath())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Restore from a picked file; asks first, since it replaces what is set up here. */
    private fun restoreFromUri(uri: Uri?) {
        if (uri != null) BackupRestore.restoreFromUriAsync(this, uri, confirm = true)
    }

    internal fun downloadsPath(): String =
        ani.dantotsu.util.StoragePermissions.readableDownloadsPath(this, PrefManager.getVal(PrefName.DownloadsDir))

    internal fun calculateCacheSize() {
        lifecycleScope.launch(Dispatchers.IO) {
            val size = listOfNotNull(cacheDir, externalCacheDir).sumOf(DiskUtil::getDirectorySize)
            withContext(Dispatchers.Main) {
                cacheSize = size
                refresh()
            }
        }
    }

    /** Reads every file's size, so never on the main thread. */
    internal fun measureTorrentCache() {
        val size = SizeFormatter.formatBytes(TorrentCacheManager.getInstance(this).measureTorrentCache())
        runOnUiThread {
            torrentCacheSize = size
            refresh()
        }
    }


    internal fun clearAppCache() {
        lifecycleScope.launch(Dispatchers.IO) {
            val sizeToClear = cacheSize ?: 0L
            try {
                cacheDir?.deleteRecursively()
                externalCacheDir?.deleteRecursively()
            } catch (e: Exception) {
                e.printStackTrace()
            }
            withContext(Dispatchers.Main) {
                cacheSize = 0L
                toast(getString(R.string.cache_cleared, formatStorageSize(sizeToClear)))
                refresh()
                calculateCacheSize()
            }
        }
    }
}
