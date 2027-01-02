package ani.dantotsu.desktop

import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal enum class Medium { Anime, Manga, Novel, Song }

internal data class CopyInfo(
    val kind: Medium, val mediaId: Int, val title: String, val source: String,
    val key: String, val label: String, val order: Double, val adult: Boolean,
) {
    fun sameTitle(other: CopyInfo) = kind == other.kind && mediaId == other.mediaId && source == other.source

    fun json() = JSONObject().put("kind", kind.name).put("id", mediaId).put("title", title)
        .put("source", source).put("key", key).put("label", label).put("order", order).put("adult", adult)

    companion object {
        fun read(data: JSONObject) = CopyInfo(
            Medium.valueOf(data.getString("kind")), data.getInt("id"), data.getString("title"),
            data.getString("source"), data.getString("key"), data.getString("label"), data.getDouble("order"), data.getBoolean("adult"),
        )
    }
}

internal data class SavedSubtitle(val file: String, val language: String, val type: SubtitleType)
internal data class SavedAudio(val file: String, val language: String)

internal data class SavedTracks(
    val subtitles: List<SavedSubtitle> = emptyList(),
    val audio: List<SavedAudio> = emptyList(),
) {
    val isEmpty get() = subtitles.isEmpty() && audio.isEmpty()

    fun intact(folder: File): Boolean =
        subtitles.all { safeFile(folder, it.file)?.let { f -> f.isFile && f.length() > 0 } == true } &&
            audio.all { safeFile(folder, it.file)?.let { f -> f.isFile && f.length() > 0 } == true }

    fun bytes(folder: File): Long =
        subtitles.sumOf { safeFile(folder, it.file)?.takeIf(File::isFile)?.length() ?: 0L } +
            audio.sumOf { safeFile(folder, it.file)?.takeIf(File::isFile)?.length() ?: 0L }

    fun write(folder: File) {
        if (isEmpty) return
        val data = JSONObject()
            .put("subtitles", JSONArray().apply {
                subtitles.forEach { put(JSONObject().put("file", it.file).put("language", it.language).put("type", it.type.name)) }
            })
            .put("audio", JSONArray().apply {
                audio.forEach { put(JSONObject().put("file", it.file).put("language", it.language)) }
            })
        folder.resolve(TRACKS_FILE).writeText(data.toString())
    }

    companion object {
        private const val TRACKS_FILE = "tracks.json"

        private fun safeFile(folder: File, name: String): File? {
            if (name.isBlank() || '/' in name || '\\' in name || name == "." || name == ".." || ".." in name) return null
            return folder.resolve(name)
        }

        fun read(folder: File): SavedTracks {
            val file = folder.resolve(TRACKS_FILE)
            if (!file.isFile) return SavedTracks()
            return runCatching {
                val data = JSONObject(file.readText())
                val subs = buildList {
                    val arr = data.optJSONArray("subtitles") ?: return@buildList
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.getString("file")
                        if (safeFile(folder, name) != null) {
                            val type = runCatching { SubtitleType.valueOf(obj.optString("type", SubtitleType.VTT.name)) }.getOrDefault(SubtitleType.VTT)
                            add(SavedSubtitle(name, obj.optString("language", ""), type))
                        }
                    }
                }
                val audios = buildList {
                    val arr = data.optJSONArray("audio") ?: return@buildList
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.getString("file")
                        if (safeFile(folder, name) != null) {
                            add(SavedAudio(name, obj.optString("language", "")))
                        }
                    }
                }
                SavedTracks(subs, audios)
            }.getOrDefault(SavedTracks())
        }
    }
}

internal data class Saved(val info: CopyInfo, val folder: File, val bytes: Long, val count: Int) {
    val cover = folder.resolve("cover").takeIf { it.isFile }
    val banner = folder.resolve("banner").takeIf { it.isFile }
    val art = DownloadArt.read(folder)
    val tracks = SavedTracks.read(folder)
    val totalBytes: Long get() = bytes + tracks.bytes(folder)
    fun part(index: Int) = folder.resolve(index.toString())
    fun intact() = (0 until count).all { part(it).length() > 0 } && (0 until count).sumOf { part(it).length() } == bytes && tracks.intact(folder)

    companion object {
        fun read(folder: File): Saved {
            val data = JSONObject(folder.resolve("copy.json").readText())
            return Saved(CopyInfo.read(data), folder, data.getLong("bytes"), data.getInt("count").also { require(it in 1..100000) })
        }
    }
}

internal data class LinkSpec(val url: String, val headers: Map<String, String> = emptyMap()) {
    fun json(): JSONObject = JSONObject().put("url", url).put("headers", JSONObject().apply { headers.forEach { (k, v) -> put(k, v) } })

    companion object {
        fun fromJson(data: JSONObject): LinkSpec {
            val headersObj = data.optJSONObject("headers")
            val headers = buildMap {
                if (headersObj != null) {
                    val keys = headersObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, headersObj.getString(k))
                    }
                }
            }
            return LinkSpec(data.getString("url"), headers)
        }
    }
}

internal data class SubSpec(val language: String, val link: LinkSpec, val type: SubtitleType) {
    fun json(): JSONObject = JSONObject().put("language", language).put("link", link.json()).put("type", type.name)

    companion object {
        fun fromJson(data: JSONObject) = SubSpec(
            data.optString("language", ""),
            LinkSpec.fromJson(data.getJSONObject("link")),
            runCatching { SubtitleType.valueOf(data.optString("type", SubtitleType.VTT.name)) }.getOrDefault(SubtitleType.VTT),
        )
    }
}

internal data class AudioSpec(val language: String, val link: LinkSpec) {
    fun json(): JSONObject = JSONObject().put("language", language).put("link", link.json())

    companion object {
        fun fromJson(data: JSONObject) = AudioSpec(data.optString("language", ""), LinkSpec.fromJson(data.getJSONObject("link")))
    }
}

/** Serializable transfer recipe so queued downloads survive an app restart. */
internal sealed interface QueueRecipe {
    fun json(): JSONObject

    data class DirectMedia(
        val video: LinkSpec,
        val ogg: Boolean = false,
        val subtitles: List<SubSpec> = emptyList(),
        val audio: List<AudioSpec> = emptyList(),
    ) : QueueRecipe {
        override fun json(): JSONObject = JSONObject()
            .put("kind", "direct")
            .put("video", video.json())
            .put("ogg", ogg)
            .put("subtitles", JSONArray().apply { subtitles.forEach { put(it.json()) } })
            .put("audio", JSONArray().apply { audio.forEach { put(it.json()) } })
    }

    data class MangaChapter(
        val sourceName: String,
        val langIndex: Int,
        val chapterLink: String,
        val chapterUrl: String,
        val chapterName: String,
        val scanlator: String? = null,
    ) : QueueRecipe {
        override fun json(): JSONObject = JSONObject()
            .put("kind", "manga")
            .put("sourceName", sourceName)
            .put("langIndex", langIndex)
            .put("chapterLink", chapterLink)
            .put("chapterUrl", chapterUrl)
            .put("chapterName", chapterName)
            .put("scanlator", scanlator)
    }

    data class NovelChapter(
        val sourceName: String,
        val chapterLink: String,
    ) : QueueRecipe {
        override fun json(): JSONObject = JSONObject()
            .put("kind", "novel")
            .put("sourceName", sourceName)
            .put("chapterLink", chapterLink)
    }

    companion object {
        fun fromJson(data: JSONObject): QueueRecipe? = runCatching {
            when (data.getString("kind")) {
                "direct" -> {
                    val subs = buildList {
                        val arr = data.optJSONArray("subtitles") ?: return@buildList
                        for (i in 0 until arr.length()) add(SubSpec.fromJson(arr.getJSONObject(i)))
                    }
                    val audios = buildList {
                        val arr = data.optJSONArray("audio") ?: return@buildList
                        for (i in 0 until arr.length()) add(AudioSpec.fromJson(arr.getJSONObject(i)))
                    }
                    DirectMedia(LinkSpec.fromJson(data.getJSONObject("video")), data.optBoolean("ogg", false), subs, audios)
                }
                "manga" -> MangaChapter(
                    data.getString("sourceName"),
                    data.optInt("langIndex", 0),
                    data.getString("chapterLink"),
                    data.getString("chapterUrl"),
                    data.getString("chapterName"),
                    data.optString("scanlator", "").ifBlank { null },
                )
                "novel" -> NovelChapter(data.getString("sourceName"), data.getString("chapterLink"))
                else -> null
            }
        }.getOrNull()
    }
}

/** Hears what is being done, and how much of it is done, from 0 to 1. Null where nobody can know. */
internal typealias Progress = (String, Float?) -> Unit
internal typealias Transfer = suspend (File, Progress) -> Int
/** [part] is 0 for one that waits or begins, and null for one that runs without saying how far it is. */
internal data class Pending(val info: CopyInfo, val status: String, val failed: Boolean = false, val part: Float? = 0f)
internal data class Library(val saved: List<Saved> = emptyList(), val queue: List<Pending> = emptyList(), val problem: String? = null)

/** How far all downloads are together that came since there were none. */
internal class Together {
    private var all = emptySet<CopyInfo>()

    /** From 0 to 1, or null while nothing is waiting or running. It stays 0 while one runs without saying how far it is. */
    fun part(library: Library): Float? {
        val open = library.queue.filterNot { it.failed }
        if (open.isEmpty()) { all = emptySet(); return null }
        // One that was cancelled is in neither, and doesn't count as done.
        val known = library.queue.mapTo(HashSet()) { it.info }.apply { library.saved.mapTo(this) { it.info } }
        all = all.filterTo(HashSet()) { it in known } + open.map { it.info }
        if (open.any { it.part == null }) return 0f
        return 1 - open.sumOf { 1.0 - checkNotNull(it.part) }.toFloat() / all.size
    }
}

internal fun configuredDownloadsRoot(): File {
    val saved = PrefManager.getVal<String>(PrefName.DownloadsDir).trim()
    // Ignore Android SAF content:// URIs if a phone backup was restored onto desktop.
    if (File(saved).isAbsolute && File(saved).isDirectory && !Files.isSymbolicLink(File(saved).toPath())) {
        return File(saved)
    }
    return File(currContext()!!.filesDir, "downloads")
}

private val COPY_FOLDER = Regex("copy-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
/** A name, even with a valid copy.json, is not proof that we created a directory.
 * Keep receipts outside the user-selected folder and bind them to filesystem identity.
 * Downloads are flat. Never walk into an unexpected directory or follow links.
 */
private class DownloadOwnership(root: File) {
    private val home = root.canonicalFile
    private val records = File(currContext()!!.filesDir, "download-records").resolve(
        UUID.nameUUIDFromBytes(home.path.toByteArray()).toString()
    )
    val queue get() = records.resolve("queue.json")

    fun identity(file: File): String {
        val attr = Files.readAttributes(file.toPath(), java.nio.file.attribute.BasicFileAttributes::class.java,
            java.nio.file.LinkOption.NOFOLLOW_LINKS)
        require(!attr.isSymbolicLink && (attr.isDirectory || attr.isRegularFile))
        // Windows gives no file key. Its creation time has 100 ns steps and stays through a rename. Some Linux file systems keep no creation
        // time, and Java then gives the last change, which moves with every file put into a folder. So each system is asked for what it has.
        return attr.fileKey()?.let { if (System.getProperty("os.name").startsWith("Linux")) "$it" else "$it ${attr.creationTime()}" } ?: "${attr.creationTime()}"
    }

    private fun receipt(folder: File) = records.resolve(folder.name + ".json")

    fun register(folder: File, created: String) {
        require(identity(folder) == created)
        require(folder.parentFile.canonicalFile == home && !Files.isSymbolicLink(folder.toPath()))
        Files.createDirectories(records.toPath())
        val content = JSONObject().put("directory", identity(folder))
        val names = JSONObject()
        for (child in checkNotNull(folder.listFiles())) {
            require(child.isFile)
            names.put(child.name, identity(child))
        }
        Files.writeString(receipt(folder).toPath(), content.put("files", names).toString(),
            java.nio.file.StandardOpenOption.CREATE_NEW)
    }

    /**
     * Copies from before there were receipts. Only in the app's own folder, which nobody else fills, and only folders that were read as a copy:
     * anywhere else a name proves nothing.
     */
    fun adopt(folder: File) {
        if (receipt(folder).exists() || home != File(currContext()!!.filesDir, "downloads").canonicalFile || !COPY_FOLDER.matches(folder.name)) return
        runCatching { register(folder, identity(folder)) }
    }

    fun owns(folder: File): Boolean = runCatching {
        require(folder.parentFile.canonicalFile == home && folder.isDirectory)
        val data = JSONObject(receipt(folder).readText())
        require(identity(folder) == data.getString("directory"))
        val files = data.getJSONObject("files")
        checkNotNull(folder.listFiles()).all { it.isFile && identity(it) == files.optString(it.name) }
    }.getOrDefault(false)

    fun remove(folder: File): Boolean = runCatching {
        if (!owns(folder)) return false
        val files = JSONObject(receipt(folder).readText()).getJSONObject("files")
        for (child in checkNotNull(folder.listFiles())) {
            require(child.isFile && identity(child) == files.getString(child.name))
            Files.delete(child.toPath())
        }
        Files.delete(folder.toPath())
        receipt(folder).delete()
        true
    }.getOrDefault(false)
}

/** Only completed directories are visible. A cancel and the final rename share the same lock. */
internal class Downloads(
    private val scope: CoroutineScope,
    initialRoot: File,
    private val resolveRecipe: (QueueRecipe) -> Transfer = ::transferForRecipe,
) {
    @Volatile
    var root: File = initialRoot
        private set

    private val ownership get() = DownloadOwnership(root)
    fun available() = root.usableSpace
    fun totalSpace() = root.totalSpace

    private val state = MutableStateFlow(Library())
    val library = state.asStateFlow()

    private class Task(val info: CopyInfo, val art: DownloadArt?, val recipe: QueueRecipe?, val transfer: Transfer) {
        var job: Job? = null
        var failed: Boolean = false
        var status: String = ""
    }

    private val tasks = linkedMapOf<CopyInfo, Task>()
    private val pendingQueue = ArrayDeque<Task>()
    private val activeTasks = mutableSetOf<Task>()

    private fun maxParallel(): Int = PrefManager.getVal<Int>(PrefName.MaxParallelDownloads).coerceIn(1, 10)

    private val scan = scope.launch(Dispatchers.IO) {
        try {
            Files.createDirectories(root.toPath())
            val (saved, problem) = scanFolder(root)
            val persisted = readPersistedQueue(root)
            synchronized(this@Downloads) {
                state.value = state.value.copy(saved = saved, problem = problem)
                var queueChanged = false
                for (entry in persisted) {
                    val alreadySaved = saved.any { it.info.sameTitle(entry.info) && it.info.key == entry.info.key }
                    if (alreadySaved || tasks.keys.any { it.sameTitle(entry.info) && it.key == entry.info.key }) {
                        queueChanged = true
                        continue
                    }
                    val task = Task(entry.info, entry.art, entry.recipe, resolveRecipe(entry.recipe)).apply {
                        failed = entry.failed
                        status = if (entry.failed) entry.status else text(R.string.downloads_queued)
                    }
                    tasks[entry.info] = task
                    state.value = state.value.copy(queue = state.value.queue + Pending(entry.info, task.status, entry.failed))
                    if (!entry.failed) pendingQueue.addLast(task)
                }
                if (queueChanged) persistQueueLocked()
                pumpLocked()
            }
        } catch (_: Exception) {
            synchronized(this@Downloads) { state.value = state.value.copy(problem = "Can't access the downloads folder.") }
        }
    }

    private fun scanFolder(dir: File): Pair<List<Saved>, String?> {
        val saved = mutableListOf<Saved>()
        var problem: String? = null
        val owner = DownloadOwnership(dir)
        for (folder in dir.listFiles().orEmpty()) {
            if (Files.isSymbolicLink(folder.toPath()) || !folder.isDirectory) continue
            if (COPY_FOLDER.matches(folder.name) && folder.listFiles()?.all { it.isFile && !Files.isSymbolicLink(it.toPath()) } == true) {
                runCatching { Saved.read(folder) }.onSuccess { saved += it; owner.adopt(folder) }.onFailure { problem = "Some downloads couldn't be indexed." }
            }
        }
        return saved.sortedByDescending { it.folder.lastModified() } to problem
    }

    @Synchronized
    fun isBusy(): Boolean = activeTasks.isNotEmpty() || pendingQueue.isNotEmpty()

    @Synchronized
    fun hasSaved(kind: Medium, mediaId: Int, source: String, key: String): Boolean =
        state.value.saved.any { it.info.kind == kind && it.info.mediaId == mediaId && it.info.source == source && it.info.key == key }

    @Synchronized
    fun hasQueued(kind: Medium, mediaId: Int, source: String, key: String): Boolean =
        tasks.keys.any { it.kind == kind && it.mediaId == mediaId && it.source == source && it.key == key }

    @Synchronized
    fun refreshConcurrency() = pumpLocked()

    @Synchronized
    fun resumeQueued() = pumpLocked()

    fun enqueue(info: CopyInfo, art: DownloadArt? = null, transfer: Transfer) =
        enqueueInternal(info, art, null, transfer)

    fun enqueue(info: CopyInfo, art: DownloadArt? = null, recipe: QueueRecipe, transfer: Transfer = resolveRecipe(recipe)) =
        enqueueInternal(info, art, recipe, transfer)

    private fun enqueueInternal(info: CopyInfo, art: DownloadArt?, recipe: QueueRecipe?, transfer: Transfer) {
        if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return snackString("Turn off offline mode to download.")
        scope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            scan.join()
            synchronized(this@Downloads) {
                if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return@synchronized
                if (tasks.keys.any { it.sameTitle(info) && it.key == info.key } || state.value.saved.any { it.info.sameTitle(info) && it.info.key == info.key }) {
                    snackString("Already in Downloads")
                } else {
                    val task = Task(info, art, recipe, transfer).apply { status = text(R.string.downloads_queued) }
                    tasks[info] = task
                    state.value = state.value.copy(queue = state.value.queue + Pending(info, task.status))
                    pendingQueue.addLast(task)
                    if (recipe != null) persistQueueLocked()
                    pumpLocked()
                    snackString("Queued in Settings → Downloads")
                }
            }
        }
    }

    private fun pumpLocked() {
        if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return
        val limit = maxParallel()
        while (activeTasks.size < limit && pendingQueue.isNotEmpty()) {
            val task = pendingQueue.removeFirst()
            if (tasks[task.info] !== task || task.failed) continue
            activeTasks += task
            task.job = launchTask(task)
        }
    }

    private fun launchTask(task: Task): Job = scope.launch(Dispatchers.IO) {
        val info = task.info
        val dir = root
        val id = UUID.randomUUID()
        val stage = dir.resolve(".part-${ProcessHandle.current().pid()}-$id")
        val destination = dir.resolve("copy-$id")
        val owner = DownloadOwnership(dir)
        var created: String? = null
        try {
            check(!PrefManager.getVal<Boolean>(PrefName.OfflineMode))
            Files.createDirectories(dir.toPath())
            check(stage.mkdir())
            created = owner.identity(stage)
            status(info, task, text(R.string.downloading))
            val count = task.transfer(stage) { words, part -> status(info, task, words, part = part) }
            require(count in 1..100000)
            val bytes = (0 until count).sumOf { stage.resolve(it.toString()).length().also { size -> require(size > 0) } }
            ensureActive()
            task.art?.save(stage, state.value.saved.firstOrNull { it.info.mediaId == info.mediaId && it.info.kind == info.kind && it.cover != null })
            stage.resolve("copy.json").writeText(info.json().put("count", count).put("bytes", bytes).toString())
            synchronized(this@Downloads) {
                ensureActive()
                if (tasks[info] !== task) return@synchronized
                try {
                    Files.move(stage.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(stage.toPath(), destination.toPath())
                }
                owner.register(destination, checkNotNull(created))
                val copy = Saved(info, destination, bytes, count)
                state.value = state.value.copy(saved = listOf(copy) + state.value.saved, queue = state.value.queue.filterNot { it.info == info })
                tasks.remove(info)
                if (task.recipe != null) persistQueueLocked()
            }
        } catch (e: CancellationException) {
            if (isActive) status(info, task, "Interrupted", failed = true) else throw e
        } catch (_: Exception) {
            status(info, task, text(R.string.themes_download_failed), failed = true)
        } finally {
            if (created != null && stage.exists()) runCatching {
                owner.register(stage, checkNotNull(created))
                owner.remove(stage)
            }
            synchronized(this@Downloads) {
                activeTasks.remove(task)
                pumpLocked()
            }
        }
    }

    @Synchronized
    private fun status(info: CopyInfo, task: Task, message: String, failed: Boolean = false, part: Float? = 0f) {
        if (tasks[info] === task) {
            val changedFail = task.failed != failed
            task.failed = failed
            task.status = message
            state.value = state.value.copy(queue = state.value.queue.map {
                if (it.info == info) Pending(info, message, failed, part) else it
            })
            if (changedFail && task.recipe != null) persistQueueLocked()
        }
    }

    @Synchronized
    fun cancel(info: CopyInfo, retry: Boolean = false) {
        val task = tasks.remove(info) ?: return
        pendingQueue.remove(task)
        activeTasks.remove(task)
        task.job?.cancel()
        state.value = state.value.copy(queue = state.value.queue.filterNot { it.info == info })
        if (task.recipe != null) persistQueueLocked()
        pumpLocked()
        if (retry) enqueueInternal(info, task.art, task.recipe, task.transfer)
    }

    @Synchronized
    fun cancelAll() = tasks.keys.toList().forEach { cancel(it) }

    /** Stops active jobs for offline mode without wiping persisted queue recipes. */
    @Synchronized
    fun pauseAll() {
        val active = activeTasks.toList()
        activeTasks.clear()
        for (task in active) {
            task.job?.cancel()
            task.job = null
            if (!task.failed && task !in pendingQueue) {
                pendingQueue.addFirst(task)
                task.status = text(R.string.downloads_queued)
                state.value = state.value.copy(queue = state.value.queue.map {
                    if (it.info == task.info) Pending(task.info, task.status, false) else it
                })
            }
        }
    }

    fun delete(copy: Saved) {
        scope.launch(Dispatchers.IO) {
            if (copy !in state.value.saved) return@launch
            if (!ownership.owns(copy.folder)) {
                Logger.log("Refused to delete non-owned download path: ${copy.folder}")
                snackString("Couldn't remove this download.")
                return@launch
            }
            if (runCatching { ownership.remove(copy.folder) }.getOrDefault(false)) {
                synchronized(this@Downloads) { state.value = state.value.copy(saved = state.value.saved - copy) }
            } else snackString("Couldn't remove this download.")
        }
    }

    /** Rescans [root] for app-owned `copy-*` folders and returns how many newly discovered entries were added. */
    suspend fun rebuildIndex(): Int = withContext(Dispatchers.IO) {
        scan.join()
        val dir = root
        Files.createDirectories(dir.toPath())
        val (fresh, problem) = scanFolder(dir)
        val intact = fresh.filter { it.intact() }
        synchronized(this@Downloads) {
            val before = state.value.saved.mapNotNullTo(HashSet()) { runCatching { it.folder.canonicalPath }.getOrNull() }
            val recovered = intact.count { runCatching { it.folder.canonicalPath }.getOrNull() !in before }
            state.value = state.value.copy(saved = intact, problem = problem)
            recovered
        }
    }

    /**
     * Cancels and joins live downloads of [kind] (or all kinds if null), then deletes ONLY app-owned
     * `copy-*` folders of that kind. Never touches unrelated files beside them.
     */
    suspend fun purge(kind: Medium? = null): Boolean = withContext(Dispatchers.IO) {
        scan.join()
        val jobsToJoin = synchronized(this@Downloads) {
            val matching = tasks.values.filter { kind == null || it.info.kind == kind }
            matching.mapNotNull { task ->
                tasks.remove(task.info)
                pendingQueue.remove(task)
                activeTasks.remove(task)
                task.job?.also { it.cancel() }
            }.also {
                if (matching.isNotEmpty()) {
                    val dropped = matching.mapTo(HashSet()) { it.info }
                    state.value = state.value.copy(queue = state.value.queue.filterNot { it.info in dropped })
                    persistQueueLocked()
                }
            }
        }
        jobsToJoin.forEach { runCatching { it.join() } }

        val targets = state.value.saved.filter { kind == null || it.info.kind == kind }
        val gone = targets.filter { ownership.remove(it.folder) }.toSet()
        synchronized(this@Downloads) {
            state.value = state.value.copy(saved = state.value.saved - gone)
            pumpLocked()
        }
        gone.size == targets.size
    }

    /** Switch libraries without moving or deleting anything in either folder. */
    suspend fun switchRoot(newRoot: File): Boolean = withContext(Dispatchers.IO) {
        scan.join()
        if (!newRoot.isDirectory || !newRoot.canWrite() || Files.isSymbolicLink(newRoot.toPath())) return@withContext false
        val next = newRoot.canonicalFile
        synchronized(this@Downloads) {
            if (tasks.isNotEmpty() || activeTasks.isNotEmpty() || DownloadOwnership(next).queue.exists()) return@synchronized false
            val (items, problem) = scanFolder(next)
            PrefManager.setVal(PrefName.DownloadsDir, next.absolutePath)
            root = next
            state.value = Library(items, problem = problem)
            true
        }
    }

    private data class PersistedItem(
        val info: CopyInfo,
        val art: DownloadArt?,
        val recipe: QueueRecipe,
        val failed: Boolean,
        val status: String,
    )

    private fun persistQueueLocked() {
        val dir = root
        val items = tasks.values.mapNotNull { task ->
            val recipe = task.recipe ?: return@mapNotNull null
            JSONObject()
                .put("info", task.info.json())
                .put("art", task.art?.json())
                .put("recipe", recipe.json())
                .put("failed", task.failed)
                .put("status", task.status)
        }
        val file = DownloadOwnership(dir).queue
        val tmp = file.resolveSibling("queue-${UUID.randomUUID()}.tmp")
        runCatching {
            if (items.isEmpty()) {
                file.delete()
                tmp.delete()
                return
            }
            Files.createDirectories(file.parentFile.toPath())
            val payload = JSONObject().put("version", 1).put("items", JSONArray().apply { items.forEach(::put) })
            Files.writeString(tmp.toPath(), payload.toString(), java.nio.file.StandardOpenOption.CREATE_NEW)
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure {
            runCatching { tmp.delete() }
            Logger.log("Couldn't save download queue: ${it.message}")
        }
    }

    private fun readPersistedQueue(dir: File): List<PersistedItem> {
        val file = DownloadOwnership(dir).queue
        if (!file.isFile) return emptyList()
        return runCatching {
            val data = JSONObject(file.readText())
            val arr = data.optJSONArray("items") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val info = CopyInfo.read(obj.getJSONObject("info"))
                    val art = obj.optJSONObject("art")?.let(DownloadArt::fromJson)
                    val recipe = QueueRecipe.fromJson(obj.getJSONObject("recipe")) ?: continue
                    add(PersistedItem(info, art, recipe, obj.optBoolean("failed", false), obj.optString("status", "")))
                }
            }
        }.onFailure { Logger.log("Couldn't read download queue: ${it.message}") }.getOrDefault(emptyList())
    }
}
