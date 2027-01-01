package ani.dantotsu.desktop

import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.channels.Channel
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

internal data class Saved(val info: CopyInfo, val folder: File, val bytes: Long, val count: Int) {
    val cover = folder.resolve("cover").takeIf { it.isFile }
    val banner = folder.resolve("banner").takeIf { it.isFile }
    val art = DownloadArt.read(folder)
    fun part(index: Int) = folder.resolve(index.toString())
    fun intact() = (0 until count).all { part(it).length() > 0 } && (0 until count).sumOf { part(it).length() } == bytes

    companion object {
        fun read(folder: File): Saved {
            val data = JSONObject(folder.resolve("copy.json").readText())
            return Saved(CopyInfo.read(data), folder, data.getLong("bytes"), data.getInt("count").also { require(it in 1..100000) })
        }
    }
}

internal typealias Transfer = suspend (File, (String) -> Unit) -> Int
internal data class Pending(val info: CopyInfo, val status: String, val failed: Boolean = false)
internal data class Library(val saved: List<Saved> = emptyList(), val queue: List<Pending> = emptyList(), val problem: String? = null)

/** Only completed directories are visible. A cancel and the final rename share the same lock. */
internal class Downloads(private val scope: CoroutineScope, private val root: File) {
    fun available() = root.usableSpace

    private val state = MutableStateFlow(Library())
    val library = state.asStateFlow()
    private val waiting = Channel<Job>(Channel.UNLIMITED)
    private class Task(val art: DownloadArt?, val transfer: Transfer) { lateinit var job: Job }
    private val tasks = mutableMapOf<CopyInfo, Task>()
    private val abandoned = Regex("[.]part-([0-9]+)-[0-9a-f-]{36}")
    private val scan = scope.launch(Dispatchers.IO) {
        try {
            Files.createDirectories(root.toPath())
            val saved = mutableListOf<Saved>()
            var problem: String? = null
            for (folder in checkNotNull(root.listFiles())) {
                if (Files.isSymbolicLink(folder.toPath()) || !folder.isDirectory) continue
                // A second instance may be writing to the same library.
                val owner = abandoned.matchEntire(folder.name)?.groupValues?.get(1)?.toLongOrNull()
                if (owner != null && ProcessHandle.of(owner).isEmpty) {
                    if (!folder.deleteRecursively()) problem = "Couldn't clear interrupted downloads."
                }
                if (folder.name.startsWith("copy-")) {
                    runCatching { Saved.read(folder) }.onSuccess { saved += it }.onFailure { problem = "Some downloads couldn't be indexed." }
                }
            }
            synchronized(this@Downloads) { state.value = state.value.copy(saved = saved.sortedByDescending { it.folder.lastModified() }, problem = problem) }
        } catch (_: Exception) {
            synchronized(this@Downloads) { state.value = state.value.copy(problem = "Can't access the downloads folder.") }
        }
    }

    init {
        scope.launch(Dispatchers.IO) {
            for (job in waiting) job.join() // Joining starts each lazy job in submission order.
        }
    }

    @Synchronized
    fun enqueue(info: CopyInfo, art: DownloadArt? = null, transfer: Transfer) {
        if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return snackString("Turn off offline mode to download.")
        scope.launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            scan.join()
            synchronized(this@Downloads) {
                if (PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return@synchronized
                if (tasks.keys.any { it.sameTitle(info) && it.key == info.key } || state.value.saved.any { it.info.sameTitle(info) && it.info.key == info.key }) {
                    snackString("Already in Downloads")
                } else {
                    start(info, art, transfer)
                    snackString("Queued in Settings → Downloads")
                }
            }
        }
    }

    private fun start(info: CopyInfo, art: DownloadArt?, transfer: Transfer) {
        val task = Task(art, transfer)
        tasks[info] = task
        state.value = state.value.copy(queue = state.value.queue + Pending(info, text(R.string.downloads_queued)))
        task.job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val id = UUID.randomUUID()
            val stage = root.resolve(".part-${ProcessHandle.current().pid()}-$id")
            val destination = root.resolve("copy-$id")
            try {
                check(!PrefManager.getVal<Boolean>(PrefName.OfflineMode))
                check(stage.mkdir())
                status(info, task, text(R.string.downloading))
                val count = transfer(stage) { status(info, task, it) }
                require(count in 1..100000)
                val bytes = (0 until count).sumOf { stage.resolve(it.toString()).length().also { size -> require(size > 0) } }
                ensureActive()
                art?.save(stage, state.value.saved.firstOrNull { it.info.mediaId == info.mediaId && it.info.kind == info.kind && it.cover != null })
                stage.resolve("copy.json").writeText(info.json().put("count", count).put("bytes", bytes).toString())
                synchronized(this@Downloads) {
                    ensureActive()
                    if (tasks[info] !== task) return@synchronized
                    Files.move(stage.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    val copy = Saved(info, destination, bytes, count)
                    state.value = state.value.copy(saved = listOf(copy) + state.value.saved, queue = state.value.queue.filterNot { it.info == info })
                    tasks.remove(info)
                }
            } catch (e: CancellationException) {
                if (isActive) status(info, task, "Interrupted", true) else throw e
            } catch (_: Exception) {
                status(info, task, text(R.string.themes_download_failed), true)
            } finally {
                stage.deleteRecursively()
            }
        }
        waiting.trySend(task.job)
    }

    @Synchronized
    private fun status(info: CopyInfo, task: Task, message: String, failed: Boolean = false) {
        if (tasks[info] === task) state.value = state.value.copy(queue = state.value.queue.map {
            if (it.info == info) Pending(info, message, failed) else it
        })
    }

    @Synchronized
    fun cancel(info: CopyInfo, retry: Boolean = false) {
        val task = tasks.remove(info) ?: return
        task.job.cancel()
        state.value = state.value.copy(queue = state.value.queue.filterNot { it.info == info })
        if (retry) enqueue(info, task.art, task.transfer)
    }

    @Synchronized
    fun cancelAll() = tasks.keys.toList().forEach { cancel(it) }

    fun delete(copy: Saved) {
        scope.launch(Dispatchers.IO) {
            if (copy !in state.value.saved) return@launch
            if (runCatching { copy.folder.deleteRecursively() }.getOrDefault(false)) {
                synchronized(this@Downloads) { state.value = state.value.copy(saved = state.value.saved - copy) }
            } else snackString("Couldn't remove this download.")
        }
    }
}
