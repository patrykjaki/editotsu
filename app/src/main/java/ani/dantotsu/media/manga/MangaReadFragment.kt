package ani.dantotsu.media.manga

import ani.dantotsu.media.EpisodeOrder
import ani.dantotsu.media.refreshed
import ani.dantotsu.media.DownloadBroadcast
import ani.dantotsu.media.registerDownloadReceiver
import ani.dantotsu.media.setGrid
import ani.dantotsu.media.bindScrollTop
import ani.dantotsu.media.endAboveBottomBar
import ani.dantotsu.media.withDownloadFolder
import ani.dantotsu.media.setSubscribed
import ani.dantotsu.media.openExtensionSettings
import ani.dantotsu.settings.settings
import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentMediaSourceBinding
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.mangareader.ChapterLoaderDialog
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.MangaParser
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.setNavigationTheme
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

open class MangaReadFragment : Fragment(), ScanlatorSelectionListener, ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        _binding?.mediaSourceRecycler?.let { ani.dantotsu.others.scrollToTop(it) }
    }
    private var _binding: FragmentMediaSourceBinding? = null
    private val binding get() = _binding!!
    private val model: MediaDetailsViewModel by activityViewModels()

    private lateinit var media: Media

    private var start = 0
    private var end: Int? = null
    private var style: Int? = null
    private var reverse = false

    private lateinit var headerAdapter: MangaReadAdapter
    private lateinit var chapterAdapter: MangaChapterAdapter

    val downloadManager = Injekt.get<DownloadsManager>()

    var screenWidth = 0f
    private var progress = View.VISIBLE

    var continueEp: Boolean = false
    val resumeAsked: Boolean get() = model.resumeAsked
    var loaded = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        _binding = FragmentMediaSourceBinding.inflate(inflater, container, false)
        return _binding?.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        registerDownloadReceiver(downloadStatusReceiver)

        binding.endAboveBottomBar(activity)
        val gridLayoutManager = binding.setGrid { position, columns ->
            if (position > 0 && chapterAdapter.getItemViewType(position) == 1) 1 else columns
        }

        binding.mediaSourceSwipeRefresh.apply {
            holdWhileRefreshing = true
            setOnRefreshListener {
                if (!this@MangaReadFragment::media.isInitialized) {
                    isRefreshing = false
                    return@setOnRefreshListener
                }
                val appContext = requireContext().applicationContext
                lifecycleScope.launch(Dispatchers.IO) {
                    val offline = !isOnline(appContext) || PrefManager.getVal(PrefName.OfflineMode)
                    if (offline && media.format != "LOCAL") {
                        model.showDownloads()
                        media.selected!!.sourceIndex = model.mangaReadSources!!.list.lastIndex
                    }
                    model.followSource(media)
                    model.loadMangaChapters(media, media.selected!!.sourceIndex, invalidate = true)
                    withContext(Dispatchers.Main) {
                        _binding?.mediaSourceSwipeRefresh?.isRefreshing = false
                    }
                }
            }
        }

        binding.bindScrollTop(gridLayoutManager)
        model.scrolledToTop.observe(viewLifecycleOwner) {
            if (it) binding.mediaSourceRecycler.scrollToPosition(0)
        }

        continueEp = model.continueMedia ?: false
        model.getMedia().observe(viewLifecycleOwner) {
            if (it != null) {
                if (this::media.isInitialized) {
                    if (it.manga != null && it.manga?.chapters == null) {
                        it.manga?.chapters = media.manga?.chapters
                    }
                }
                media = it
                progress = View.GONE
                binding.mediaInfoProgressBar.visibility = progress

                if (media.format in setOf("MANGA", "ONE SHOT", "MANHWA", "MANHUA", "ONE_SHOT", "DOUJINSHI") || (media.format == "LOCAL" && media.manga != null)) {
                    // For LOCAL
                    if (media.format != "LOCAL" || media.selected == null) {
                        media.selected = model.loadSelected(media)
                    }

                    subscribed =
                        SubscriptionHelper.isSubscribedOn(media.id, currentSourceName())

                    style = media.selected!!.recyclerStyle
                    reverse = media.selected!!.recyclerReversed

                    if (!loaded) {
                        model.mangaReadSources = if (media.isAdult) HMangaSources else MangaSources

                        headerAdapter = MangaReadAdapter(it, this, model.mangaReadSources!!)
                        headerAdapter.scanlatorSelectionListener = this
                        chapterAdapter =
                            MangaChapterAdapter(
                                style ?: PrefManager.getVal(PrefName.MangaDefaultView), media, this
                            )

                        binding.mediaSourceRecycler.adapter =
                            ConcatAdapter(headerAdapter, chapterAdapter)

                        val adapter = chapterAdapter
                        val appContext = requireContext().applicationContext
                        lifecycleScope.launch(Dispatchers.IO) {
                            // One SAF query per downloaded chapter: off the main thread,
                            // and still before the chapter list loads.
                            downloadManager.reconcileIncompleteDownloads()
                            val downloaded = downloadManager.mangaDownloadedTypes
                                .filter { download -> media.compareName(download.titleName) }
                            withContext(Dispatchers.Main) {
                                downloaded.forEach { adapter.stopDownload(it.uniqueName) }
                            }
                            val offline =
                                !isOnline(appContext) || PrefManager.getVal(PrefName.OfflineMode)
                            if (offline && media.format != "LOCAL") {
                                model.showDownloads()
                                media.selected!!.sourceIndex = model.mangaReadSources!!.list.lastIndex
                            }
                            model.loadMangaChapters(media, media.selected!!.sourceIndex)
                        }
                        loaded = true
                    } else {
                        reload()
                    }
                } else {
                    binding.mediaNotSupported.visibility = View.VISIBLE
                    binding.mediaNotSupported.text =
                        getString(R.string.not_supported, media.format ?: "")
                }
            }
        }

        model.getMangaChapters().observe(viewLifecycleOwner) { _ ->
            updateChapters()
        }
    }

    override fun onScanlatorsSelected() {
        updateChapters()
    }

    fun multiDownload(n: Int) {
        // MAX MERGE M3: trigger-layer Wi-Fi gate (bulk path; per-chapter
        // service gate re-checks).
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
            snackString(getString(R.string.download_wifi_only_warning))
            return
        }
        lifecycleScope.launch {
            // Get the last viewed chapter
            val selected = media.userProgress ?: 0
            val chapters = media.manga?.chapters?.values?.toList()
            // Ensure chapters are available in the extensions
            if (chapters.isNullOrEmpty() || n < 1) return@launch
            // Find the index of the last viewed chapter
            val progressChapterIndex = (chapters.indexOfFirst {
                MediaNameAdapter.findChapterNumber(it.number)?.toInt() == selected
            } + 1).coerceAtLeast(0)
            // Calculate the end value for the range of chapters to download
            val endIndex = (progressChapterIndex + n).coerceAtMost(chapters.size)
            // Get the list of chapters to download
            val chaptersToDownload = chapters.subList(progressChapterIndex, endIndex)
            // Trigger the download for each chapter sequentially
            for (chapter in chaptersToDownload) {
                try {
                    downloadChapterSequentially(chapter)
                } catch (e: Exception) {
                    context?.let { ctx ->
                        Toast.makeText(ctx, "Failed to download chapter: ${chapter.title ?: chapter.number}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            context?.let { ctx ->
                Toast.makeText(ctx, "All downloads completed!", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private suspend fun downloadChapterSequentially(chapter: MangaChapter) {
        withContext(Dispatchers.Main) {
            if (isAdded) onMangaChapterDownloadClick(chapter)
        }
        delay(2000) // Stagger multi-chapter enqueue
    }


    private fun updateChapters() {
        val loadedChapters = model.getMangaChapters().value
        if (loadedChapters != null) {
            model.followSource(media)
            val chapters = loadedChapters[media.selected!!.sourceIndex]
            if (chapters != null) {
                headerAdapter.options = getScanlators(chapters)
                val filteredChapters =
                    if (model.mangaReadSources?.get(media.selected!!.sourceIndex) is OfflineMangaParser) {
                        chapters
                    } else {
                        chapters.filterNot { (_, chapter) ->
                            chapter.scanlator in headerAdapter.hiddenScanlators
                        }
                    }

                media.manga?.chapters = filteredChapters.toMutableMap()

                //CHIP GROUP
                val total = filteredChapters.size
                start = 0
                end = null
                val buckets = ani.dantotsu.util.PaginationChipHelper.computeBuckets(total)
                headerAdapter.clearChips()
                if (buckets.isNotEmpty()) {
                    val arr = filteredChapters.keys.toTypedArray()
                    val position = clamp(media.selected!!.chip, 0, buckets.lastIndex)
                    val range = buckets[position]
                    start = range.first
                    end = range.last
                    headerAdapter.updateChips(buckets, arr, position)
                }

                headerAdapter.subscribeButton(true)
                reload()
            }
        }
    }

    private fun getScanlators(chap: MutableMap<String, MangaChapter>?): List<String> {
        val scanlators = mutableListOf<String>()
        if (chap != null) {
            val chapters = chap.values
            for (chapter in chapters) {
                scanlators.add(chapter.scanlator ?: "Unknown")
            }
        }
        return scanlators.distinct()
    }

    fun onSourceChange(i: Int): MangaParser {
        media.manga?.chapters = null
        reload()
        val selected = model.loadSelected(media)
        model.mangaReadSources?.get(selected.sourceIndex)?.showUserTextListener = null
        // the languages of another source are numbered differently
        if (selected.sourceIndex != i) selected.langIndex = ani.dantotsu.media.DefaultLanguage.of(model.mangaReadSources?.get(i))
        selected.sourceIndex = i
        selected.server = null
        model.saveSelected(media.id, selected, media, picked = true)
        // The subscription keeps its own source; the bell shows whether it uses this one.
        subscribed = SubscriptionHelper.isSubscribedOn(media.id, model.mangaReadSources?.names?.getOrNull(i))
        if (this::headerAdapter.isInitialized) headerAdapter.subscribe?.setState(subscribed)
        media.selected = selected
        return model.mangaReadSources?.get(i)!!
    }

    fun onLangChange(i: Int, saveName: String) {
        val selected = model.loadSelected(media)
        selected.langIndex = i
        model.saveSelected(media.id, selected, media)
        media.selected = selected
        PrefManager.removeCustomVal("${saveName}_${media.id}")
    }

    fun onScanlatorChange(list: List<String>) {
        val selected = model.loadSelected(media)
        selected.scanlators = list
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    fun loadChapters(i: Int, invalidate: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) { model.loadMangaChapters(media, i, invalidate) }
    }

    fun onIconPressed(viewType: Int, rev: Boolean) {
        style = viewType
        if (reverse != rev) EpisodeOrder.choose(media.id, rev)
        reverse = rev
        media.selected!!.recyclerStyle = style
        media.selected!!.recyclerReversed = reverse
        model.saveSelected(media.id, media.selected!!, media)
        reload()
    }

    fun onChipClicked(i: Int, s: Int, e: Int) {
        media.selected!!.chip = i
        start = s
        end = e
        model.saveSelected(media.id, media.selected!!, media)
        reload()
    }

    var subscribed = false

    private fun currentSourceName(): String? =
        media.selected?.sourceIndex?.let { model.mangaReadSources?.names?.getOrNull(it) }

    fun onNotificationPressed(subscribed: Boolean, source: String) {
        this.subscribed = subscribed
        val latest = media.manga?.chapters?.values?.maxOfOrNull { MediaNameAdapter.findChapterNumber(it.number) ?: 0f } ?: 0f
        setSubscribed(media, subscribed, source, latest)
    }

    fun openSettings(pkg: MangaExtension.Installed) {
        openExtensionSettings(pkg.name, pkg.settings()) { loadChapters(media.selected!!.sourceIndex, true) }
    }

    fun onMangaChapterClick(i: MangaChapter) {
        model.continueMedia = false
        media.manga?.chapters?.get(i.uniqueNumber())?.let {
            media.manga?.selectedChapter = i
            model.saveSelected(media.id, media.selected!!, media)
            ChapterLoaderDialog.newInstance(it, true)
                .show(requireActivity().supportFragmentManager, "dialog")
        }
    }

    fun onMangaChapterDownloadClick(i: MangaChapter) {
        activity?.let {
            if (!isNotificationPermissionGranted()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ActivityCompat.requestPermissions(
                        it,
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        1
                    )
                }
            }
            fun continueDownload() {
                // MAX MERGE M3 (upstream 3dbce385): trigger-layer Wi-Fi gate.
                if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
                    snackString(getString(R.string.download_wifi_only_warning))
                    return
                }
                val uniqueNum = i.uniqueNumber()
                if (chapterAdapter.isDownloading(uniqueNum) || chapterAdapter.isDownloaded(uniqueNum)) {
                    return
                }
                chapterAdapter.startDownload(uniqueNum)
                model.continueMedia = false
                media.manga?.chapters?.get(uniqueNum)?.let { chapter ->
                    val appContext = context?.applicationContext ?: return
                    val chapterName = chapter.title ?: chapter.number
                    val parser =
                        model.mangaReadSources?.get(media.selected!!.sourceIndex) as? DynamicMangaParser
                    parser?.let {
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val images = parser.imageList(chapter.sChapter)

                                // Create a download task
                                val downloadTask = MangaDownloaderService.DownloadTask(
                                    title = media.mainName(),
                                    chapter = chapterName,
                                    scanlator = chapter.scanlator ?: "Unknown",
                                    imageData = images,
                                    sourceMedia = media,
                                    retries = 25,
                                    simultaneousDownloads = 2
                                )

                                val isAlreadyQueued = MangaServiceDataSingleton.downloadQueue.any { it.title == media.mainName() && it.chapter == chapterName } ||
                                    synchronized(MangaServiceDataSingleton.currentTasks) {
                                        MangaServiceDataSingleton.currentTasks.any { it.title == media.mainName() && it.chapter == chapterName }
                                    }
                                if (!isAlreadyQueued) {
                                    // Assign a monotonic attempt id at enqueue time so that
                                    // a later cancellation can classify this attempt as old
                                    // (<= cutoff) vs a fresh retry (> cutoff) atomically.
                                    downloadTask.attemptId = MangaServiceDataSingleton.downloadOwnership.issueAttemptId()
                                    MangaServiceDataSingleton.downloadQueue.offer(downloadTask)
                                }

                                val intent = Intent(appContext, MangaDownloaderService::class.java)
                                withContext(Dispatchers.Main) {
                                    ContextCompat.startForegroundService(appContext, intent)
                                }
                                MangaServiceDataSingleton.isServiceRunning = true
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    if (isAdded) chapterAdapter.purgeDownload(uniqueNum)
                                }
                            }
                        }
                    }
                }
            }
            it.withDownloadFolder(::continueDownload)
        }
    }

    private fun isNotificationPermissionGranted(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }


    /**
     * Sends the authoritative serialized delete as an EXPLICIT command to the
     * non-exported [MangaDownloaderService]. `startForegroundService` starts the
     * service when needed (a completed chapter is usually deleted long after the
     * service stopped), and `onStartCommand` handles the command however the service
     * was started — so delete works even with no live service/receiver. Never a
     * dynamic broadcast: destructive delete must not be externally invokable, and a
     * broadcast would silently no-op when the service is stopped.
     */
    private fun sendDeleteChapterCommand(i: MangaChapter) {
        val intent = Intent(requireContext(), MangaDownloaderService::class.java).apply {
            action = MangaDownloaderService.ACTION_DELETE_CHAPTER
            putExtra(MangaDownloaderService.EXTRA_CHAPTER, i.number)
            putExtra(MangaDownloaderService.EXTRA_TITLE, media.mainName())
            putExtra(MangaDownloaderService.EXTRA_UNIQUE_NUMBER, i.uniqueNumber())
        }
        ContextCompat.startForegroundService(requireContext(), intent)
    }

    fun onMangaChapterRemoveDownloadClick(i: MangaChapter) {
        // Authoritative serialized delete: the service reserves the delete
        // synchronously at invocation, cancels/joins any live owner for this physical
        // key, retires old queue/job bookkeeping, then runs the synchronous metadata +
        // physical deletion inside the takeover barrier, reporting success vs failure
        // honestly. The UI (purge + offline reload, or failure notice) happens on the
        // ordered delete-result broadcast.
        sendDeleteChapterCommand(i)
    }

        fun onMangaChapterStopDownloadClick(i: MangaChapter) {
        // Authoritative serialized Stop/Delete: exactly one service transaction per
        // physical key (invocation-time reservation, old-owner cancel+join, queue/job
        // retirement, synchronous metadata + physical deletion inside the takeover
        // barrier, honest result). No independent immediate
        // downloadManager.removeDownload() here: that call used to delete files outside
        // the barrier while the old owner could still commit COMPLETE from a cached
        // valid snapshot afterwards. The UI purge happens on the ordered
        // delete-result broadcast below.
        sendDeleteChapterCommand(i)
    }

    private val downloadStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!this@MangaReadFragment::chapterAdapter.isInitialized) return
            when (intent.action) {
                DownloadBroadcast.STARTED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let { chapterAdapter.startDownload(it) }
                }

                DownloadBroadcast.FINISHED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let { chapterAdapter.stopDownload(it) }
                }

                DownloadBroadcast.FAILED -> {
                    // Ordered delete FAILURE: the physical deletion did not happen, so
                    // files + metadata are intact. Never purge — surface the failure so
                    // the user can retry.
                    if (intent.getBooleanExtra(
                            MangaDownloaderService.EXTRA_MANGA_DELETE_FAILED,
                            false
                        )
                    ) {
                        snackString("Failed to delete chapter")
                        return@onReceive
                    }
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let {
                        // purgeDownload covers both in-progress (Stop) and completed
                        // (Remove) entries: it clears active + downloaded state.
                        chapterAdapter.purgeDownload(it)
                    }
                    // Ordered delete completion (sent only after the authoritative
                    // service transaction finished its synchronous deletion): refresh
                    // an offline listing, preserving the old Remove-path behavior now
                    // for every authoritative delete.
                    if (intent.getBooleanExtra(
                            MangaDownloaderService.EXTRA_MANGA_DELETED,
                            false
                        )
                    ) {
                        runCatching {
                            val isOffline =
                                model.mangaReadSources?.get(media.selected?.sourceIndex ?: 0) is OfflineMangaParser
                            if (isOffline) {
                                model.invalidateMangaSource(media.selected?.sourceIndex ?: 0)
                                loadChapters(media.selected?.sourceIndex ?: 0, true)
                            }
                        }
                    }
                }

                DownloadBroadcast.PROGRESS -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    val progress = intent.getIntExtra("progress", 0)
                    val downloadedBytes = intent.getLongExtra(DownloadBroadcast.EXTRA_DOWNLOADED_BYTES, -1L)
                    val estimatedTotalBytes = intent.getLongExtra(DownloadBroadcast.EXTRA_ESTIMATED_TOTAL_BYTES, -1L)
                    chapterNumber?.let {
                        chapterAdapter.updateDownloadProgress(
                            it,
                            progress,
                            downloadedBytes,
                            estimatedTotalBytes
                        )
                    }
                }
            }
        }
    }


    @SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        val selected = model.loadSelected(media)

        // Find latest chapter for subscription
        selected.latest =
            media.manga?.chapters?.values?.maxOfOrNull {
                MediaNameAdapter.findChapterNumber(it.number) ?: 0f
            } ?: 0f
        selected.latest =
            media.userProgress?.toFloat()?.takeIf { selected.latest < it } ?: selected.latest

        model.saveSelected(media.id, selected, media, keepSource = true)
        headerAdapter.handleChapters()
        val oldCount = chapterAdapter.arr.size
        val oldType = chapterAdapter.layoutType
        var arr: ArrayList<MangaChapter> = arrayListOf()
        if (media.manga!!.chapters != null) {
            val end = if (end != null && end!! < media.manga!!.chapters!!.size) end else null
            arr.addAll(
                media.manga!!.chapters!!.values.toList()
                    .slice(start..(end ?: (media.manga!!.chapters!!.size - 1)))
            )
            if (reverse)
                arr = (arr.reversed() as? ArrayList<MangaChapter>) ?: arr
        }
        val newType: Int = style ?: PrefManager.getVal(PrefName.MangaDefaultView)
        if (oldCount > 0 && oldCount == arr.size && oldType == newType && chapterAdapter.arr.first().uniqueNumber() == arr.first().uniqueNumber()) {
            // same rows, same layout (late thumbnail or filler data): rebind in place, the scroll stays
            chapterAdapter.arr = arr
            chapterAdapter.notifyItemRangeChanged(0, arr.size, Unit) // a payload: no change crossfade
        } else {
            chapterAdapter.arr = arrayListOf()
            chapterAdapter.notifyItemRangeRemoved(0, oldCount)
            chapterAdapter.arr = arr
            chapterAdapter.updateType(newType)
            chapterAdapter.notifyItemRangeInserted(0, arr.size)
        }
    }

    override fun onDestroyView() {
        runCatching { requireContext().unregisterReceiver(downloadStatusReceiver) }
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        model.mangaReadSources?.flushText()
        super.onDestroy()
    }

    private var state: Parcelable? = null
    override fun onResume() {
        super.onResume()
        binding.mediaInfoProgressBar.visibility = progress
        binding.mediaSourceRecycler.layoutManager?.onRestoreInstanceState(state)

        requireActivity().setNavigationTheme()

        if (this::media.isInitialized && this::headerAdapter.isInitialized) {
            subscribed = headerAdapter.subscribe.refreshed(media.id, currentSourceName(), subscribed)
            // back from the reader: another chapter may be the one to continue
            if (!continueEp && !media.manga?.chapters.isNullOrEmpty()) headerAdapter.handleChapters()
        }
    }

    override fun onPause() {
        super.onPause()
        state = binding.mediaSourceRecycler.layoutManager?.onSaveInstanceState()
    }

    companion object {
        const val EXTRA_CHAPTER_NUMBER = "extra_chapter_number"
    }
}
