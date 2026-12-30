package ani.dantotsu.offline

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.OfflineItem
import ani.dantotsu.download.OfflinePageFragment
import ani.dantotsu.download.loadOfflineItem
import ani.dantotsu.download.savedImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaTabs
import ani.dantotsu.media.Selected
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.rows.markSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import com.google.android.material.button.MaterialButton
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.source.local.entries.anime.LocalAnimeSource
import tachiyomi.source.local.entries.manga.LocalMangaSource
import tachiyomi.source.local.entries.novel.LocalNovelSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Files the user put on the device themselves, by type. */
class LocalFragment : OfflinePageFragment() {

    enum class LocalMediaType(
        @IdRes val button: Int,
        @StringRes val heading: Int,
        @StringRes val searchHint: Int,
        val unit: String,
        val folder: String,
    ) {
        ANIME(R.id.offlineTypeAnime, R.string.offline_local_anime, R.string.offline_search_local_anime, OfflineItem.EPISODES, "anime"),
        MANGA(R.id.offlineTypeManga, R.string.offline_local_manga, R.string.offline_search_local_manga, OfflineItem.CHAPTERS, "manga"),
        NOVEL(R.id.offlineTypeNovel, R.string.offline_local_novel, R.string.offline_search_local_novel, OfflineItem.VOLUMES, "novel"),
    }

    private val localAnimeSource by lazy { LocalAnimeSource(Injekt.get<Application>()) }
    private val localMangaSource by lazy { LocalMangaSource(Injekt.get<Application>()) }
    private val localNovelSource by lazy { LocalNovelSource(Injekt.get<Application>()) }
    private var scanJob: Job = Job()
    private var scanning: Boolean = false
    private var currentMode = LocalMediaType.ANIME

    // SAF folder picker
    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val ctx = context ?: return@registerForActivityResult
            val appCtx = ctx.applicationContext
            val granted = runCatching {
                appCtx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (!granted) {
                snackString(R.string.error)
                return@registerForActivityResult
            }
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                val docFile = androidx.documentfile.provider.DocumentFile.fromTreeUri(appCtx, uri)
                var localDir = docFile?.findFile("local")
                if (localDir == null) {
                    localDir = docFile?.createDirectory("local")
                }
                localDir?.findFile("anime") ?: localDir?.createDirectory("anime")
                localDir?.findFile("manga") ?: localDir?.createDirectory("manga")
                localDir?.findFile("novel") ?: localDir?.createDirectory("novel")
                localDir?.findFile(".nomedia") ?: localDir?.createFile("", ".nomedia")

                PrefManager.setVal(PrefName.LocalDir, uri.toString())
                scanned.clear()
                withContext(Dispatchers.Main) {
                    snackString(R.string.offline_local_folder_ready)
                    if (isAdded) load()
                }
            }
        }
    }

    override fun onPageCreated() {
        updateSearchHint()
        // Folder picker replaces the settings icon on Local tab
        binding.offlineActionButton.setIconResource(R.drawable.ic_round_folder_24)
        binding.offlineActionButton.contentDescription = getString(R.string.offline_choose_folder_cd)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            binding.offlineActionButton.tooltipText = getString(R.string.offline_choose_folder_cd)
        }
        binding.offlineActionButton.setSafeOnClickListener {
            folderPickerLauncher.launch(null)
        }

        binding.offlineEmptyAction.setSafeOnClickListener {
            folderPickerLauncher.launch(null)
        }

        // M3 Anime / Manga / Novel segmented toggle
        binding.offlineTypeToggle.isVisible = true
        binding.offlineTypeToggle.check(currentMode.button)
        listOf(binding.offlineTypeAnime, binding.offlineTypeManga, binding.offlineTypeNovel)
            .forEach { markSegment(it, null) }
        binding.offlineTypeToggle.addOnButtonCheckedListener { group, checkedId, isChecked ->
            group.findViewById<MaterialButton>(checkedId)?.let { markSegment(it, null) }
            if (!isChecked) return@addOnButtonCheckedListener
            val nextMode = LocalMediaType.entries.first { it.button == checkedId }
            if (nextMode != currentMode) {
                currentMode = nextMode
                updateSearchHint()
                showItems(listOf(), fadeIn = false)
                load()
            }
        }
    }

    private fun updateSearchHint() {
        binding.animeSearchBarText.hint = getString(currentMode.searchHint)
    }

    override fun onItemClick(item: OfflineItem) {
        val mode = currentMode
        val asFiles = { openMedia(mediaOf(item, mode)) }
        val download = item.takeIf { it.type == DOWNLOADED }?.let { downloaded ->
            downloads(DownloadsManager(requireContext().applicationContext), mode)
                .firstOrNull { it.titleName == downloaded.folderName }
        }
        if (download == null) asFiles() else openDownload(download, asFiles)
    }

    private fun downloads(manager: DownloadsManager, mode: LocalMediaType): List<DownloadedType> = when (mode) {
        LocalMediaType.ANIME -> manager.animeDownloadedTypes
        LocalMediaType.MANGA -> manager.mangaDownloadedTypes
        LocalMediaType.NOVEL -> listOf()
    }

    override fun onDestroyView() {
        bindingOrNull?.total?.removeCallbacks(scanningLabel)
        super.onDestroyView()
        scanJob.cancel()
    }

    /** "Scanning…" is only worth showing for a scan someone has to wait for. */
    private val scanningLabel = Runnable { if (scanning) updateState() }

    private fun showScanning() {
        scanning = true
        val b = bindingOrNull ?: return
        b.offlineEmptyState.isVisible = false
        if (shownCount == 0) showHeading(currentMode.heading, null)
        b.total.removeCallbacks(scanningLabel)
        b.total.postDelayed(scanningLabel, 400L)
    }

    override fun updateState() {
        val count = shownCount
        if (scanning) {
            showHeading(currentMode.heading, getString(R.string.offline_scanning))
            // An empty grid that gets laid out drops its restored scroll position.
            showGridOnly(count > 0)
            return
        }
        showHeading(currentMode.heading, count.takeIf { it > 0 }?.toString())
        when {
            count > 0 -> showGridOnly(true)
            query.isNotBlank() && items.isNotEmpty() -> showNothingFound()
            PrefManager.getVal<String>(PrefName.LocalDir).isBlank() -> showEmptyState(
                R.drawable.ic_round_folder_24,
                R.string.offline_local_no_folder_title,
                getString(R.string.offline_local_no_folder_body),
                action = true,
            )
            else -> showEmptyState(
                R.drawable.ic_round_folder_24,
                R.string.offline_local_empty_title,
                getString(R.string.offline_local_empty_body, currentMode.folder),
            )
        }
    }

    override fun reload() {
        scanned.clear()
        load()
    }

    override fun load() {
        // Also when the new type is cached: a scan of the previous type must not fill this one.
        scanJob.cancel()
        val mode = currentMode
        scanned[mode]?.let {
            scanning = false
            return showItems(it, fadeIn = false)
        }
        showScanning()
        val context = requireContext().applicationContext
        val manager = DownloadsManager(context)
        scanJob = Job()
        CoroutineScope(Dispatchers.IO + scanJob).launch {
            val found = try {
                val files = when (mode) {
                    LocalMediaType.ANIME -> localAnime()
                    LocalMediaType.MANGA -> localBooks(localMangaSource, mode)
                    LocalMediaType.NOVEL -> localBooks(localNovelSource, mode)
                }
                (downloadedItems(context, downloads(manager, mode), mode) + files).distinctBy { it.title.trim().lowercase() }
            } catch (e: Exception) {
                Logger.log("Error scanning local ${mode.folder}: ${e.message}")
                Logger.log(e)
                null
            }
            withContext(Dispatchers.Main) {
                if (!isAdded || bindingOrNull == null) return@withContext
                scanning = false
                if (found == null) return@withContext updateState()
                scanned[mode] = found
                showItems(found)
            }
        }
    }

    private suspend fun localAnime(): List<OfflineItem> {
        val titles = runCatching { localAnimeSource.getPopularAnime(1).animes }.getOrDefault(listOf())
        return titles.map { entry ->
            val d = localAnimeSource.getAnimeDetails(entry)
            val episodes = localAnimeSource.getEpisodeList(entry).size
            fileItem(LocalMediaType.ANIME, d.title, entry.url, episodes, d.thumbnail_url, d.description, d.genre, d.status, d.author ?: d.artist)
        }
    }

    private suspend fun localBooks(source: CatalogueSource, mode: LocalMediaType): List<OfflineItem> {
        val titles = runCatching { source.getPopularManga(1).mangas }.getOrDefault(listOf())
        return titles.map { entry ->
            val d = source.getMangaDetails(entry)
            val chapters = source.getChapterList(entry).size
            fileItem(mode, d.title, entry.url, chapters, d.thumbnail_url, d.description, d.genre, d.status, d.author ?: d.artist)
        }
    }

    private fun fileItem(
        mode: LocalMediaType, title: String, folder: String, count: Int, thumbnail: String?,
        description: String?, genres: String?, status: Int, author: String?,
    ) = OfflineItem(
        title = title,
        type = "local",
        unit = mode.unit,
        total = count.toString(),
        image = (savedImage("cover", title) ?: thumbnail)?.let(Uri::parse),
        banner = savedImage("banner", title)?.let(Uri::parse),
        folderName = folder,
        description = description,
        genres = genres,
        // SManga uses the same numbers
        status = when (status) {
            SAnime.ONGOING -> "RELEASING"
            SAnime.COMPLETED -> "FINISHED"
            SAnime.CANCELLED -> "CANCELLED"
            SAnime.ON_HIATUS -> "HIATUS"
            SAnime.UPCOMING -> "NOT_YET_RELEASED"
            else -> "UNKNOWN"
        },
        author = author,
    )

    private fun downloadedItems(context: Context, downloads: List<DownloadedType>, mode: LocalMediaType) =
        downloads.groupBy { it.titleName }.map { (title, parts) ->
            val saved = loadOfflineItem(context, parts.first())
            OfflineItem(
                title = title,
                type = DOWNLOADED,
                unit = mode.unit,
                total = parts.size.toString(),
                image = saved.image ?: savedImage("cover", title)?.let(Uri::parse),
                banner = saved.banner,
                folderName = title,
            )
        }

    private fun mediaOf(item: OfflineItem, mode: LocalMediaType): Media {
        val sources = when (mode) {
            LocalMediaType.ANIME -> AnimeSources.list
            LocalMediaType.MANGA -> MangaSources.list
            LocalMediaType.NOVEL -> NovelSources.list
        }
        val count = item.total.toIntOrNull()
        return Media(
            id = 0,
            name = item.title,
            nameRomaji = item.title,
            userPreferredName = item.title,
            isAdult = false,
            description = item.description,
            status = item.status ?: "UNKNOWN",
            genres = item.genres?.split(",")?.mapTo(arrayListOf()) { it.trim() } ?: arrayListOf(),
            anime = if (mode == LocalMediaType.ANIME) Anime(totalEpisodes = count) else null,
            manga = if (mode == LocalMediaType.ANIME) null else Manga(totalChapters = count),
        ).also {
            it.format = if (mode == LocalMediaType.NOVEL) "LOCAL_NOVEL" else "LOCAL"
            it.folderName = item.folderName
            it.cover = savedImage("cover", item.title) ?: item.image?.toString()
            it.banner = savedImage("banner", item.title) ?: item.banner?.toString()
            it.selected = Selected(
                window = MediaTabs.MAIN,
                sourceIndex = sources.indexOfFirst { source -> source.name == "Local" }.coerceAtLeast(0),
                server = "Local",
            )
        }
    }

    companion object {
        private const val DOWNLOADED = "downloaded"

        /** Finished scans, kept until the page is pulled to refresh or the folder changes. */
        private val scanned = java.util.concurrent.ConcurrentHashMap<LocalMediaType, List<OfflineItem>>()
    }
}
