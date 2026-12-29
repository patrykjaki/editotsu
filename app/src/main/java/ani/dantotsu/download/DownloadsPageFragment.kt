package ani.dantotsu.download

import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.media.MediaType
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.snackString
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What was downloaded, one card per title. */
abstract class DownloadsPageFragment(
    @StringRes private val title: Int,
    @StringRes private val searchHint: Int,
    @StringRes private val emptyTitle: Int,
    @StringRes private val emptyBody: Int,
    private val settingsPage: SettingsDialogFragment.Companion.PageType,
) : OfflinePageFragment() {

    protected val downloadManager = Injekt.get<DownloadsManager>()
    private var loadJob: Job = Job()
    private var loaded = false

    /** Every download that belongs on this page, in the order it is shown. */
    protected abstract fun downloads(): List<DownloadedType>

    /** Runs in the background before the downloads are read. */
    protected open suspend fun beforeLoad() {}

    protected open fun delete(title: String, type: MediaType) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            downloadManager.removeMedia(title, type)
            withContext(Dispatchers.Main) { if (isAdded) load() }
        }
    }

    override fun onPageCreated() {
        binding.animeSearchBarText.hint = getString(searchHint)
        binding.offlineActionButton.setSafeOnClickListener {
            SettingsDialogFragment.newInstance(settingsPage).show(parentFragmentManager, "dialog")
        }
    }

    override fun load() {
        loadJob.cancel()
        loadJob = Job()
        val context = requireContext().applicationContext
        CoroutineScope(Dispatchers.IO + loadJob).launch {
            beforeLoad()
            val found = downloads().distinctBy { it.type to it.titleName.findValidName() }.map { download ->
                val item = loadOfflineItem(context, download)
                if (item.title == "unknown") item.copy(title = download.titleName) else item
            }
            withContext(Dispatchers.Main) {
                if (!isAdded || bindingOrNull == null) return@withContext
                loaded = true
                showItems(found)
            }
        }
    }

    override fun onItemClick(item: OfflineItem) {
        // A manga and a novel often share their title.
        val type = MediaType.fromText(item.type)
        val download = downloads().firstOrNull { it.type == type && it.titleName.compareName(item.title) }
        if (download == null) {
            snackString("Couldn't open this download")
            return
        }
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val media = withContext(Dispatchers.IO) { loadSavedMedia(context, download) }
            if (media == null) snackString("Couldn't open this download") else openMedia(media)
        }
    }

    override val onItemLongClick: (OfflineItem) -> Unit = { item ->
        val type = MediaType.fromText(item.type)
        if (type != null) requireContext().customAlertDialog().apply {
            setTitle("Delete ${item.title}?")
            setMessage(R.string.offline_delete_message)
            setPosButton(R.string.yes) { delete(item.title, type) }
            setNegButton(R.string.no) {}
        }.show()
    }

    override fun updateState() {
        val count = shownCount
        showHeading(title, count.takeIf { it > 0 }?.toString())
        when {
            count > 0 -> showGridOnly(true)
            !loaded -> showGridOnly(false)
            query.isNotBlank() -> showNothingFound()
            else -> showEmptyState(R.drawable.ic_download_24, emptyTitle, getString(emptyBody))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        loaded = false
        loadJob.cancel()
    }
}
