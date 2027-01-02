package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal fun storageCheck(home: File, state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) = runBlocking {
    val root = home.resolve("Library").apply { mkdirs() }
    val beside = root.resolve("notes.txt").apply { writeText("keep") }
    val foreign = root.resolve("copy-${UUID.randomUUID()}").apply { mkdir() }
    val fake = foreign.resolve("0").apply { writeText("keep") }
    val other = root.resolve(".part-999999-${UUID.randomUUID()}").apply { mkdir() }
    val partial = other.resolve("draft").apply { writeText("keep") }
    val queue = root.resolve(".editotsu-queue.json").apply { writeText("keep") }
    val link = root.resolve("copy-${UUID.randomUUID()}")
    Files.createSymbolicLink(link.toPath(), foreign.toPath())
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val book = Downloads(scope, root)
    val anime = CopyInfo(Medium.Anime, 7, "Rain", "Blue", "1", "Episode 1", 1.0, false)
    val manga = anime.copy(kind = Medium.Manga)
    val novel = anime.copy(kind = Medium.Novel)
    for (info in listOf(anime, manga, novel)) book.enqueue(info) { dir, _ ->
        dir.resolve("0").writeBytes(ByteArray(1024 * (info.kind.ordinal + 1)))
        1
    }
    val copies = withTimeout(10000) { book.library.first { it.saved.size == 3 }.saved }
    val protected = copies.single { it.info == novel }
    val nested = protected.folder.resolve("link")
    Files.createSymbolicLink(nested.toPath(), foreign.toPath())
    fun preserve() {
        check(listOf(beside, fake, partial, queue).all { it.readText() == "keep" })
        check(Files.isSymbolicLink(link.toPath()) && Files.isSymbolicLink(nested.toPath()))
    }
    // After the computer starts again, a disk can have another number: with btrfs, in a sandbox, or after it was unplugged.
    File(ani.dantotsu.currContext()!!.filesDir, "download-records").walk().filter { it.name.startsWith("copy-") }.forEach {
        it.writeText(it.readText().replace(Regex("\"(\\(dev=\\w+,ino=)?(\\d+\\))"), "\"(dev=fff,ino=$2"))
    }
    check(book.purge(Medium.Anime))
    check(!copies.single { it.info == anime }.folder.exists())
    check(copies.single { it.info == manga }.folder.isDirectory)
    preserve()
    check(!book.purge())
    check(book.library.value.saved.single() == protected)
    preserve()
    val decoy = root.resolve("copy-${UUID.randomUUID()}").apply { mkdir() }
    protected.folder.resolve("copy.json").copyTo(decoy.resolve("copy.json"))
    protected.part(0).copyTo(decoy.resolve("0"))
    check(book.rebuildIndex() == 1)
    check(!book.purge() && decoy.resolve("0").exists())
    preserve()
    val recipe = QueueRecipe.DirectMedia(LinkSpec("fixture"))
    val started = CompletableDeferred<Unit>()
    book.enqueue(anime, recipe = recipe) { _, _ -> started.complete(Unit); awaitCancellation() }
    withTimeout(5000) { started.await() }
    scope.coroutineContext.job.cancelAndJoin()
    val resumed = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val restored = Downloads(resumed, root) { received ->
        check(received == recipe)
        val transfer: Transfer = { dir, _ -> dir.resolve("0").writeBytes(ByteArray(4096)); 1 }
        transfer
    }
    withTimeout(10000) { restored.library.first { it.saved.any { copy -> copy.info == anime } } }
    restored.rebuildIndex()
    preserve()
    // A copy from before there were receipts can be removed in the app's own folder, and only there.
    val own = File(ani.dantotsu.currContext()!!.filesDir, "downloads").apply { mkdirs() }
    val early = own.resolve("copy-${UUID.randomUUID()}").apply { mkdir() }
    protected.folder.resolve("copy.json").copyTo(early.resolve("copy.json"))
    protected.part(0).copyTo(early.resolve("0"))
    val first = Downloads(resumed, own)
    val earlier = withTimeout(10000) { first.library.first { it.saved.any { copy -> copy.folder.name == early.name } } }.saved.first { it.folder.name == early.name }
    first.delete(earlier)
    withTimeout(10000) { first.library.first { earlier !in it.saved } }
    check(!early.exists())
    val newRoot = home.resolve("Other").apply { mkdir() }
    val keep = newRoot.resolve("keep").apply { writeText("keep") }
    check(restored.switchRoot(newRoot) && restored.library.value.saved.isEmpty())
    check(restored.switchRoot(root) && keep.readText() == "keep")
    preserve()
    val tracks = home.resolve("tracks").apply { mkdir() }
    val sub = home.resolve("words.srt").apply { writeText("1\n00:00:00,000 --> 00:00:01,000\nHello") }
    val audio = home.resolve("sound.ogg").apply { writeBytes(ByteArray(512)) }
    saveExternalTracks(tracks, listOf(SubSpec("English", LinkSpec(sub.path), ani.dantotsu.parsers.SubtitleType.SRT)),
        listOf(AudioSpec("Japanese", LinkSpec(audio.path))))
    val savedTracks = SavedTracks.read(tracks)
    check(savedTracks.intact(tracks) && savedTracks.subtitles.single().language == "English" &&
        savedTracks.audio.single().language == "Japanese" && savedTracks.bytes(tracks) == sub.length() + audio.length())
    val lock = DesktopLock(home.resolve("test-lock"))
    lock.set("2468")
    check(!lock.matches("wrong") && !lock.remove("wrong") && lock.matches("2468"))
    check(lock.remove("2468") && !lock.enabled)
    check(SmartDownloadPlanner.nextKey(listOf("1","2"), "1", setOf("1"), emptySet(), true, false, true) == "2")
    check(SmartDownloadPlanner.nextKey(listOf("1","2"), "1", setOf("1"), setOf("2"), true, false, true) == null)
    for ((name, width) in listOf("dark" to 700, "narrow" to 375, "light" to 700)) {
        if (name == "light") state.change(Look("OCEAN", Look.LIGHT, black = false))
        draw("storage-$name", width, 1120) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(14.dp)) { StoragePart(restored) }
        }
        draw("order-$name", width, 640) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(14.dp)) { ResolutionOrder {} }
        }
        draw("lock-$name", width, 320) { Box(Modifier.padding(24.dp)) { LockForm(lock, false) {} } }
    }
    resumed.cancel()
    println("ok: scoped and full purge, sibling, queue namesake, UUID decoy, abandoned lookalike, direct and nested links, restart, lock, next item")
}
