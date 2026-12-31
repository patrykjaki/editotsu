package ani.dantotsu.media.anime

import ani.dantotsu.media.sendToApp
import ani.dantotsu.media.EpisodeOrder
import ani.dantotsu.media.refreshed
import ani.dantotsu.media.DownloadBroadcast
import ani.dantotsu.media.registerDownloadReceiver
import ani.dantotsu.media.setGrid
import ani.dantotsu.media.bindScrollTop
import ani.dantotsu.media.withDownloadFolder
import ani.dantotsu.media.setSubscribed
import ani.dantotsu.media.openExtensionSettings
import ani.dantotsu.settings.settings
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.ConcatAdapter
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.databinding.FragmentMediaSourceBinding
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.SavedCopy
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.download.anime.AnimeDownloader
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.findValidName
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.setNavigationTheme
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.anggrayudi.storage.file.extension
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeWatchFragment : Fragment(), AnimeWatchAdapter.ScanlatorSelectionListener, ani.dantotsu.others.TabScrollable {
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

    private lateinit var headerAdapter: AnimeWatchAdapter
    private lateinit var episodeAdapter: EpisodeAdapter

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


        binding.mediaSourceRecycler.updatePadding(bottom = binding.mediaSourceRecycler.paddingBottom + navBarHeight)
        val gridLayoutManager = binding.setGrid { position, columns ->
            if (position == 0) return@setGrid columns
            when (episodeAdapter.getItemViewType(position)) {
                1 -> 2
                2 -> 1
                else -> columns
            }
        }

        binding.mediaSourceSwipeRefresh.apply {
            holdWhileRefreshing = true
            setOnRefreshListener {
                if (!this@AnimeWatchFragment::media.isInitialized) {
                    isRefreshing = false
                    return@setOnRefreshListener
                }
                val appContext = requireContext().applicationContext
                lifecycleScope.launch(Dispatchers.IO) {
                    val offline = !isOnline(appContext) || PrefManager.getVal(PrefName.OfflineMode)
                    val isLocal = model.watchSources?.list?.getOrNull(media.selected!!.sourceIndex)?.name == "Local"
                    if (!offline && !isLocal) {
                        // Episode metadata (Kitsu, Anify, Jikan) fills in when it arrives;
                        // the extension's episode list never waits for it.
                        launch { model.loadKitsuEpisodes(media) }
                        launch { model.loadAnifyEpisodes(media) }
                        launch { model.loadFillerEpisodes(media) }
                    }
                    model.followSource(media)
                    model.loadEpisodes(media, media.selected!!.sourceIndex, invalidate = true)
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
                    if (it.anime != null) {
                        if (it.anime?.episodes == null) it.anime?.episodes = media.anime?.episodes
                        if (it.anime?.fillerEpisodes == null) it.anime?.fillerEpisodes = media.anime?.fillerEpisodes
                        if (it.anime?.kitsuEpisodes == null) it.anime?.kitsuEpisodes = media.anime?.kitsuEpisodes
                        if (it.anime?.anifyEpisodes == null) it.anime?.anifyEpisodes = media.anime?.anifyEpisodes
                    }
                }
                media = it
                media.selected = model.loadSelected(media)
                if (media.format == "LOCAL") {
                    val localSourceIndex = AnimeSources.list.indexOfFirst { parser -> parser.name == "Local" }
                        .takeIf { parserIndex -> parserIndex >= 0 } ?: 0
                    media.selected!!.sourceIndex = localSourceIndex
                }

                subscribed =
                    SubscriptionHelper.isSubscribedOn(media.id, currentSourceName())

                style = media.selected!!.recyclerStyle
                reverse = media.selected!!.recyclerReversed

                progress = View.GONE
                binding.mediaInfoProgressBar.visibility = progress

                if (!loaded) {
                    model.watchSources = if (media.isAdult) HAnimeSources else AnimeSources

                    val offlineMode =
                        model.watchSources!!.isDownloadedSource(media.selected!!.sourceIndex)

                    headerAdapter = AnimeWatchAdapter(it, this, model.watchSources!!)
                    headerAdapter.scanlatorSelectionListener = this
                    episodeAdapter =
                        EpisodeAdapter(
                            style ?: PrefManager.getVal(PrefName.AnimeDefaultView),
                            media,
                            this,
                            offlineMode = offlineMode
                        )

                    binding.mediaSourceRecycler.adapter =
                        ConcatAdapter(headerAdapter, episodeAdapter)

                    val appContext = requireContext().applicationContext
                    lifecycleScope.launch(Dispatchers.IO) {
                        val offline =
                            !isOnline(appContext) || PrefManager.getVal(PrefName.OfflineMode)
                        val isLocal = model.watchSources!!.list.getOrNull(media.selected!!.sourceIndex)?.name == "Local"
                        if (offline && !isLocal) {
                            model.showDownloads()
                            media.selected!!.sourceIndex = model.watchSources!!.list.lastIndex
                        } else if (!offline && !isLocal) {
                            launch { model.loadKitsuEpisodes(media) }
                            launch { model.loadAnifyEpisodes(media) }
                            launch { model.loadFillerEpisodes(media) }
                        }
                        model.loadEpisodes(media, media.selected!!.sourceIndex)
                    }
                    loaded = true
                } else {
                    reload()
                }
            }
        }
        model.getKitsuEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.kitsuEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }

        model.getFillerEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.fillerEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }
        model.getAnifyEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.anifyEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }

        model.getEpisodes().observe(viewLifecycleOwner) { loadedEpisodes ->
            if (loadedEpisodes != null) {
                model.followSource(media)
                val episodes = loadedEpisodes[media.selected!!.sourceIndex]
                if (episodes != null) {
                    val fillerMap = media.anime?.fillerEpisodes
                        ?: model.getFillerEpisodes().value?.also { media.anime?.fillerEpisodes = it }
                        ?: media.idMAL?.let { ani.dantotsu.others.Jikan.getCachedEpisodes(it) }
                            ?.also { media.anime?.fillerEpisodes = it }
                    val kitsuMap = media.anime?.kitsuEpisodes
                        ?: model.getKitsuEpisodes().value?.also { media.anime?.kitsuEpisodes = it }
                    val anifyMap = media.anime?.anifyEpisodes
                        ?: model.getAnifyEpisodes().value?.also { media.anime?.anifyEpisodes = it }
                    val metadataPriority = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource)
                    episodes.forEach { (i, episode) ->
                        val epNum = episode.number
                        // 1. Jikan (Lowest for metadata, primary source for filler flag)
                        if (fillerMap != null) {
                            val fillerEp = fillerMap[epNum]
                                ?: fillerMap.getEpisode(epNum)
                            if (fillerEp != null) {
                                episode.filler = episode.filler || fillerEp.filler
                                episode.date = fillerEp.date ?: episode.date
                            }
                        }

                        val applyKitsu = {
                            if (kitsuMap != null) {
                                val kitsuEp = kitsuMap[epNum]
                                    ?: kitsuMap.getEpisode(epNum)
                                if (kitsuEp != null) {
                                    episode.desc = kitsuEp.desc ?: episode.desc
                                    episode.thumb = kitsuEp.thumb ?: episode.thumb
                                }
                            }
                        }

                        val applyAniZip = {
                            if (anifyMap != null) {
                                val anifyEp = anifyMap[epNum]
                                    ?: anifyMap.getEpisode(epNum)
                                if (anifyEp != null) {
                                    episode.desc = anifyEp.desc ?: episode.desc
                                    episode.thumb = anifyEp.thumb ?: episode.thumb
                                    episode.rating = anifyEp.extra?.get("rating") ?: episode.rating
                                    val airDate = anifyEp.extra?.get("airDate")
                                    if (!airDate.isNullOrBlank()) {
                                        episode.date = airDate.substringBefore("T")
                                    }
                                }
                            }
                        }

                        if (metadataPriority == 0) {
                            applyAniZip()
                            applyKitsu()
                        } else {
                            applyKitsu()
                            applyAniZip()
                        }

                        // Title fallback order: AniZip English -> Kitsu -> Jikan/MAL -> "Episode X"
                        episode.title = EpisodeTitles.fromMetadata(media.anime, epNum)
                            ?: EpisodeTitles.fallback(i, episode)
                    }
                    // the picker may have loaded streams into the cached episodes
                    ani.dantotsu.media.anime.selector.EpisodeStreamCarryOver.carryAll(media.anime?.episodes, episodes)
                    media.anime?.episodes = episodes
                    headerAdapter.options = getScanlators(episodes)
                    if (headerAdapter.options.size > 1) {
                        if (media.selected!!.scanlators != null) {
                            headerAdapter.hiddenScanlators = media.selected!!.scanlators!!.toMutableList()
                        }
                    } else {
                        headerAdapter.hiddenScanlators.clear()
                    }
                    updateEpisodes()
                }
            }
        }
    }

    override fun onScanlatorsSelected() {
        updateEpisodes()
    }

    fun onScanlatorChange(list: List<String>) {
        val selected = model.loadSelected(media)
        selected.scanlators = list
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    private fun getScanlators(epMap: Map<String, Episode>?): List<String> {
        if (epMap == null) return emptyList()
        val nonSeasonRegex = Regex("^(sub|dub|raw|unknown|default|subbed|dubbed|s-sub|softsub)$", RegexOption.IGNORE_CASE)
        val scanlators = mutableListOf<String>()
        for (episode in epMap.values) {
            val scan = episode.sEpisode?.scanlator?.trim()
            if (!scan.isNullOrBlank() && !nonSeasonRegex.matches(scan)) {
                scanlators.add(scan)
            }
        }
        return scanlators.distinct()
    }

    private fun updateEpisodes() {
        val loadedEpisodes = model.getEpisodes().value
        if (loadedEpisodes != null) {
            val episodes = loadedEpisodes[media.selected!!.sourceIndex]
            if (episodes != null) {
                val filteredEpisodes = if (headerAdapter.options.size > 1 && headerAdapter.hiddenScanlators.isNotEmpty()) {
                    episodes.filterNot { (_, episode) ->
                        (episode.sEpisode?.scanlator ?: "Unknown") in headerAdapter.hiddenScanlators
                    }
                } else {
                    episodes
                }
                media.anime?.episodes = filteredEpisodes.toMutableMap()

                val total = filteredEpisodes.size
                start = 0
                end = null
                val buckets = ani.dantotsu.util.PaginationChipHelper.computeBuckets(total)
                headerAdapter.clearChips()
                if (buckets.isNotEmpty()) {
                    val arr = filteredEpisodes.keys.toTypedArray()
                    val position = MathUtils.clamp(media.selected!!.chip, 0, buckets.lastIndex)
                    val range = buckets[position]
                    start = range.first
                    end = range.last
                    headerAdapter.updateChips(buckets, arr, position)
                }
                headerAdapter.subscribeButton(true)
                reload()
                maybeOpenPendingPicker(filteredEpisodes)
            }
        }
    }

    private fun maybeOpenPendingPicker(episodes: Map<String, Episode>) {
        if (!model.pendingPickerOpen) return
        model.pendingPickerOpen = false
        val requested = model.pendingPickerEpisode
        val forcePicker = model.pendingForcePicker
        model.pendingPickerEpisode = null
        model.pendingForcePicker = false
        if (episodes.isEmpty() || !isAdded) return
        val fm = requireActivity().supportFragmentManager
        if (fm.isStateSaved || fm.isDestroyed) return

        val targetKey = requested?.let { episodes.getEpisodeKey(it) }
            ?: headerAdapter.continueEpisodeKey?.takeIf { it in episodes }
            ?: ani.dantotsu.home.OneTapPlayCoordinator.pickTarget(
                episodes = episodes,
                mediaId = media.id,
                userProgress = media.userProgress,
                currentEpKey = PrefManager.getNullableCustomVal(
                    "${media.id}_current_ep",
                    null,
                    String::class.java,
                ),
                watchPercentage = PrefManager.getVal(PrefName.WatchPercentage),
            )?.key
            ?: return

        model.continueMedia = false
        model.saveSelected(media.id, media.selected!!, media)
        model.onEpisodeClick(
            media = media,
            i = targetKey,
            manager = fm,
            // nothing remembered to stream is no reason to ask when the file is here
            forcePicker = forcePicker && episodes[targetKey]?.let { SavedCopy.of(media, it) } == null,
        )
    }

    /** The next [n] episodes after the last watched one. */
    fun multiDownload(n: Int) {
        val episodes = media.anime?.episodes?.values?.toList() ?: return
        val watched = episodes.indexOfFirst {
            MediaNameAdapter.findEpisodeNumber(it.number)?.toInt() == media.userProgress
        }
        val next = episodes.drop(watched + 1).take(n).map { it.number }
        if (next.isNotEmpty()) onAnimeEpisodesDownload(ArrayList(next))
    }

    fun onSourceChange(i: Int): AnimeParser {
        media.anime?.episodes = null
        reload()
        val selected = model.loadSelected(media)
        model.watchSources?.get(selected.sourceIndex)?.showUserTextListener = null
        val previousSourceIndex = selected.sourceIndex
        // the languages of another source are numbered differently
        if (selected.sourceIndex != i) selected.langIndex = ani.dantotsu.media.DefaultLanguage.of(model.watchSources?.get(i))
        selected.sourceIndex = i
        selected.server = null
        model.saveSelected(media.id, selected, media, picked = true)
        // The subscription keeps its own source; the bell shows whether it uses this one.
        subscribed = SubscriptionHelper.isSubscribedOn(media.id, model.watchSources?.names?.getOrNull(i))
        if (this::headerAdapter.isInitialized) headerAdapter.subscribe?.setState(subscribed)
        // A remembered release or group belongs to the old source; keeping it made the
        // new source auto-play its first row under the old name. Re-selecting the same
        // source or changing its language keeps it.
        if (ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
                .clearsMemoryOnSourceChange(previousSourceIndex, i)
        ) {
            ani.dantotsu.media.anime.selector.SelectedKeyStore.save(media.id, null)
            ani.dantotsu.media.anime.selector.SelectedFamilyStore.save(media.id, null)
        }
        media.selected = selected
        return model.watchSources?.get(i)!!
    }

    fun onLangChange(i: Int) {
        val selected = model.loadSelected(media)
        selected.langIndex = i
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    fun onDubClicked(checked: Boolean) {
        val selected = model.loadSelected(media)
        model.watchSources?.get(selected.sourceIndex)?.selectDub = checked
        selected.preferDub = checked
        model.saveSelected(media.id, selected, media)
        media.selected = selected
        lifecycleScope.launch(Dispatchers.IO) {
            model.forceLoadEpisode(
                media,
                selected.sourceIndex
            )
        }
    }

    fun loadEpisodes(i: Int, invalidate: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) { model.loadEpisodes(media, i, invalidate) }
    }

    fun loadKitsuEpisodesAsync() {
        lifecycleScope.launch(Dispatchers.IO) { model.loadKitsuEpisodes(media) }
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
        media.selected?.sourceIndex?.let { model.watchSources?.names?.getOrNull(it) }

    fun onNotificationPressed(subscribed: Boolean, source: String) {
        this.subscribed = subscribed
        val latest = media.anime?.episodes?.values?.maxOfOrNull { it.number.toFloatOrNull() ?: 0f } ?: 0f
        setSubscribed(media, subscribed, source, latest)
    }

    fun openSettings(pkg: AnimeExtension.Installed) {
        openExtensionSettings(pkg.name, pkg.settings()) { loadEpisodes(media.selected!!.sourceIndex, true) }
    }

    /**
     * Watch-tab torrent button. Anchors Editotsu's manual torrent sheet to
     * the Continue episode; with no such episode the sheet opens unanchored
     * (plays, never syncs) rather than guessing an episode.
     */
    fun openManualTorrent(continueKey: String?) {
        if (!this::media.isInitialized) return
        val clipboard =
            ContextCompat.getSystemService(requireContext(), android.content.ClipboardManager::class.java)
        val clipText = runCatching {
            clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(requireContext())?.toString()
        }.getOrNull()
        val prefill = ani.dantotsu.torrent.TorrentWatchEntry.clipboardPrefill(clipText)
        val episode = ani.dantotsu.torrent.TorrentWatchEntry.anchorEpisode(
            continueKey, media.anime?.episodes
        ) { it.number }
        val sheet = if (episode != null) {
            ani.dantotsu.torrent.ManualTorrentBottomSheet.newInstance(media, episode, prefill)
        } else {
            ani.dantotsu.torrent.ManualTorrentBottomSheet.newInstance(prefill)
        }
        sheet.show(parentFragmentManager, "manualTorrentEntry")
    }

    fun onEpisodeClick(i: String) {
        val saved = savedFileOf(i) ?: return openEpisode(i)
        requireContext().customAlertDialog().apply {
            setTitle(R.string.downloads_section_downloaded)
            setMessage(R.string.play_saved_episode)
            setPosButton(R.string.yes) { playDownloaded(saved) }
            setNegButton(R.string.no) { openEpisode(i) }
            show()
        }
    }

    /** The download of episode [i], while the episodes shown are those of another source. */
    private fun savedFileOf(i: String): String? {
        if (media.format == "LOCAL" || model.watchSources?.isDownloadedSource(media.selected!!.sourceIndex) != false) return null
        val number = (media.anime?.episodes?.getEpisode(i)?.number ?: i).findValidName()
        return downloadManager.animeDownloadedTypes
            .firstOrNull { it.chapterName == number && media.compareName(it.titleName) }?.chapterName
    }

    /** Shows the downloaded episodes, as without internet, and opens [episode]. The title keeps its own source. */
    private fun playDownloaded(episode: String) {
        val index = model.watchSources?.list?.lastIndex ?: return
        model.showDownloads()
        media.selected!!.sourceIndex = index
        headerAdapter.showSourceName(index)
        lifecycleScope.launch(Dispatchers.IO) {
            model.loadEpisodes(media, index)
            withContext(Dispatchers.Main) { if (isAdded) openEpisode(episode) }
        }
    }

    private fun openEpisode(i: String) {
        if (!isAdded) return
        model.continueMedia = false
        model.saveSelected(media.id, media.selected!!, media)
        model.onEpisodeClick(media, i, requireActivity().supportFragmentManager)
    }

    fun onAnimeEpisodesDownload(episodesToDownload: ArrayList<String>) {
        // MAX MERGE M3 (upstream 3dbce385): trigger-layer Wi-Fi gate.
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
            snackString(getString(R.string.download_wifi_only_warning))
            return
        }
        activity?.let {
            it.withDownloadFolder {
                model.onEpisodeClick(
                    media = media,
                    manager = requireActivity().supportFragmentManager,
                    isDownload = true,
                    episodes = episodesToDownload,
                )
            }
        }
    }

    fun onAnimeEpisodeStopDownloadClick(i: String) {
        // Idle UI immediately (not "Failed"); ignore late progress broadcasts
        AnimeDownloader.stopDownload(media.id, i)
        episodeAdapter.clearDownloadState(i)

        val cancelIntent = Intent().apply {
            action = AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD
            putExtra(
                AnimeDownloaderService.EXTRA_TASK_NAME,
                AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
            )
        }
        requireContext().sendToApp(cancelIntent)

        // Remove partial files from the manager
        downloadManager.removeDownload(
            DownloadedType(
                media.mainName(),
                i,
                MediaType.ANIME
            )
        ) {}
    }

    @OptIn(UnstableApi::class)
    fun onAnimeEpisodeRemoveDownloadClick(i: String) {
        downloadManager.removeDownload(
            DownloadedType(
                media.mainName(),
                i,
                MediaType.ANIME
            )
        ) {
            val taskName = AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
            PrefManager.getAnimeDownloadPreferences().edit().remove(taskName).apply()
            episodeAdapter.deleteDownload(i)
            val isDownloaded = model.watchSources?.isDownloadedSource(media.selected?.sourceIndex ?: 0) == true
            if (isDownloaded) {
                model.invalidateSource(media.selected?.sourceIndex ?: 0)
                loadEpisodes(media.selected?.sourceIndex ?: 0, true)
            }
        }
    }

    @kotlin.OptIn(DelicateCoroutinesApi::class)
    fun fixDownload(i: String) {
        toast(R.string.running_fixes)
        launchIO {
            try {
                val context = context ?: throw Exception("Context is null")
                val directory =
                    getSubDirectory(context, MediaType.ANIME, false, media.mainName(), i)
                        ?: throw Exception("Directory is null")
                val files = directory.listFiles()
                val videoFiles = files.filter { it.extension == "mp4" || it.extension == "mkv" }
                if (videoFiles.size != 1) {
                    val biggest =
                        videoFiles.filter { it.length() > 1000 }.maxByOrNull { it.length() }
                            ?: throw Exception("No video files found")
                    val newName =
                        AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
                            .findValidName() + "." + biggest.extension
                    videoFiles.forEach {
                        if (it != biggest) {
                            it.delete()
                        }
                    }
                    if (newName != biggest.name) {
                        biggest.renameTo(newName)
                    }
                    toast(context.getString(R.string.success) + " (1)")
                } else {
                    val ffExtension = Injekt.get<DownloadAddonManager>().extension?.extension!!
                    val extension = ffExtension.getFileExtension()
                    val tempFile =
                        directory.createFile(extension.second, "temp.${extension.first}")
                            ?: throw Exception("Temp file is null")
                    val tempPath = ffExtension.setDownloadPath(
                        context,
                        tempFile.uri
                    )
                    val videoPath = ffExtension.getReadPath(
                        context,
                        videoFiles[0].uri
                    )

                    val id = ffExtension.customFFMpeg(
                        "1", listOf(videoPath, tempPath)
                    ) { log ->
                        Logger.log(log)
                    }
                    val timeOut = System.currentTimeMillis() + 1000 * 60 * 10
                    while (ffExtension.getState(id) != "COMPLETED") {
                        if (ffExtension.getState(id) == "FAILED") {
                            Logger.log("Failed to fix download")
                            ffExtension.getStackTrace(id)?.let {
                                Logger.log(it)
                            }
                            toast(R.string.failed_to_fix)
                            return@launchIO
                        }
                        if (System.currentTimeMillis() > timeOut) {
                            Logger.log("Failed to fix download: Timeout")
                            toast(R.string.failed_to_fix)
                            return@launchIO
                        }
                        delay(300)
                    }
                    if (ffExtension.hadError(id)) {
                        Logger.log("Failed to fix download: ${ffExtension.getStackTrace(id)}")
                        toast(R.string.failed_to_fix)
                        return@launchIO
                    }
                    val name = videoFiles[0].name
                    if (videoFiles[0].delete().not()) {
                        toast(R.string.delete_fail)
                        return@launchIO
                    }
                    tempFile.renameTo(name!!)
                    toast(context.getString(R.string.success) + " (2)")
                }
            } catch (e: Exception) {
                toast(getString(R.string.error_msg, e.message))
                Logger.log(e)
            }
        }
    }

    private val downloadStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!this@AnimeWatchFragment::episodeAdapter.isInitialized) return
            when (intent.action) {
                DownloadBroadcast.STARTED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    if (mediaId != media.id) return
                    chapterNumber?.let { episodeAdapter.startDownload(it) }
                }

                DownloadBroadcast.FINISHED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    val size = intent.getLongExtra("size", 0L)
                    if (mediaId != media.id) return
                    chapterNumber?.let { episodeAdapter.addToDownloadedEpisodes(it, size) }
                }

                DownloadBroadcast.FAILED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    if (mediaId != media.id) return
                    chapterNumber?.let {
                        episodeAdapter.purgeDownload(it)
                    }
                }

                DownloadBroadcast.PROGRESS -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val progress = intent.getIntExtra("progress", 0)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    val downloadedBytes = intent.getLongExtra(DownloadBroadcast.EXTRA_DOWNLOADED_BYTES, -1L)
                    val estimatedTotalBytes = intent.getLongExtra(DownloadBroadcast.EXTRA_ESTIMATED_TOTAL_BYTES, -1L)
                    if (mediaId != media.id) return
                    chapterNumber?.let {
                        episodeAdapter.updateDownloadProgress(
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

        // Find latest episode for subscription
        selected.latest =
            media.anime?.episodes?.values?.maxOfOrNull { it.number.toFloatOrNull() ?: 0f } ?: 0f
        selected.latest =
            media.userProgress?.toFloat()?.takeIf { selected.latest < it } ?: selected.latest

        model.saveSelected(media.id, selected, media, keepSource = true)
        headerAdapter.handleEpisodes()
        val isDownloaded = model.watchSources!!.isDownloadedSource(media.selected!!.sourceIndex)
        episodeAdapter.offlineMode = isDownloaded
        val oldCount = episodeAdapter.arr.size
        val oldType = episodeAdapter.layoutType
        var arr: ArrayList<Episode> = arrayListOf()
        if (!media.anime!!.episodes.isNullOrEmpty()) {
            val end = if (end != null && end!! < media.anime!!.episodes!!.size) end else null
            arr.addAll(
                media.anime!!.episodes!!.values.toList()
                    .slice(start..(end ?: (media.anime!!.episodes!!.size - 1)))
            )
            if (reverse)
                arr = (arr.reversed() as? ArrayList<Episode>) ?: arr
        }
        val newType: Int = style ?: PrefManager.getVal(PrefName.AnimeDefaultView)
        if (oldCount > 0 && oldCount == arr.size && oldType == newType && episodeAdapter.arr.first().number == arr.first().number) {
            // same rows, same layout (late thumbnail or filler data): rebind in place, the scroll stays
            episodeAdapter.arr = arr
            episodeAdapter.notifyItemRangeChanged(0, arr.size, EpisodeAdapter.PAYLOAD_REBIND) // a payload: no change crossfade
        } else {
            episodeAdapter.arr = arrayListOf()
            episodeAdapter.notifyItemRangeRemoved(0, oldCount)
            episodeAdapter.arr = arr
            episodeAdapter.updateType(newType)
            episodeAdapter.notifyItemRangeInserted(0, arr.size)
        }
        episodeAdapter.clearAllDownloaded()
        for (download in downloadManager.animeDownloadedTypes) {
            if (media.compareName(download.titleName)) {
                episodeAdapter.addToDownloadedEpisodes(download.chapterName, downloadManager.getSize(download))
            }
        }
    }

    override fun onDestroy() {
        model.watchSources?.flushText()
        super.onDestroy()
        try {
            requireContext().unregisterReceiver(downloadStatusReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    var state: Parcelable? = null
    override fun onResume() {
        super.onResume()
        binding.mediaInfoProgressBar.visibility = progress
        binding.mediaSourceRecycler.layoutManager?.onRestoreInstanceState(state)

        requireActivity().setNavigationTheme()

        if (this::media.isInitialized && this::headerAdapter.isInitialized) {
            subscribed = headerAdapter.subscribe.refreshed(media.id, currentSourceName(), subscribed)
            // back from the player: another episode may be the one to continue, further along
            if (!continueEp && episodeAdapter.arr.isNotEmpty() && !media.anime?.episodes.isNullOrEmpty()) {
                headerAdapter.handleEpisodes()
                episodeAdapter.notifyItemRangeChanged(0, episodeAdapter.arr.size, EpisodeAdapter.PAYLOAD_REBIND)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        state = binding.mediaSourceRecycler.layoutManager?.onSaveInstanceState()
    }

    companion object {
        const val EXTRA_EPISODE_NUMBER = "extra_episode_number"
    }

}
