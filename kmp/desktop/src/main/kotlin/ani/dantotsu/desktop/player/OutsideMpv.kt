package ani.dantotsu.desktop.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.desktop.Windows
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** mpv as the person installed it. */
object InstalledMpv {
    private const val PLACE = "desktop_mpv_path"
    private const val WANTED = "desktop_play_with"

    /** Null while there is none. */
    var program by mutableStateOf<File?>(null)
        private set

    /** Whether videos play there unless somebody says otherwise. */
    var isWanted: Boolean
        get() = PrefManager.getCustomVal(WANTED, 0) == 1
        set(value) = PrefManager.setCustomVal(WANTED, if (value) 1 else 0)

    init { thread(name = "looks for mpv", isDaemon = true) { look() } }

    fun look(): File? = find().also { program = it }

    fun choose(file: File) {
        PrefManager.setCustomVal(PLACE, file.path)
        look()
    }

    private fun find(): File? {
        // Other systems reach mpv in another way, which isn't built yet.
        if (!Windows.here) return null
        val chosen = PrefManager.getCustomVal(PLACE, "").takeIf { it.isNotEmpty() }?.let(::File)
        val onPath = System.getenv("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }.asSequence().map { File(it.trim('"'), "mpv.exe") }
        return (sequenceOf(chosen, Windows.programPath("mpv.exe")).filterNotNull() + onPath).firstOrNull(File::isFile)
    }
}

/**
 * The person's own mpv, in its own window and with its own settings. It is spoken to through a named pipe that only the same person can
 * open. What is played is told there too, as other programs can read a command line and addresses may hold a login.
 *
 * Everything that is heard comes from a thread of its own. [onLeft] is told when the window was closed, or another file was opened in it.
 */
class OutsideMpv(
    program: File,
    private val onChange: (name: String, value: Any?) -> Unit,
    private val onLoaded: () -> Unit,
    /** With what went wrong, or null at the usual end. */
    private val onEnd: (String?) -> Unit,
    private val onLeft: (OutsideMpv) -> Unit,
) : VideoPlayer {
    private class Order(val name: String) { val answer = CompletableFuture<JsonObject>() }

    private val outgoing = LinkedBlockingQueue<ByteArray>()
    private val orders = ConcurrentHashMap<Int, Order>()
    private val numbers = AtomicInteger()
    private val process: Process
    private val pipe: RandomAccessFile
    @Volatile private var closing = false
    /** mpv's number of the file that it was given. Any other one was opened by the person. */
    private var entry: Int? = null

    init {
        val name = "\\\\.\\pipe\\editotsu-${UUID.randomUUID()}"
        process = ProcessBuilder(
            program.path, "--idle=yes", "--force-window=yes", "--input-ipc-server=$name",
            // It waits at the end of each file, also where somebody's script lines up the rest of the folder: what comes next is decided here.
            "--keep-open=always",
            // The place is remembered here.
            "--resume-playback=no", "--save-position-on-quit=no", "--ytdl=no", "--terminal=no",
        ).directory(File(System.getProperty("user.home"))).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        running += process
        pipe = try {
            connect(name)
        } catch (e: IOException) {
            process.destroyForcibly()
            running -= process
            throw e
        }
        listOf("time-pos", "duration", "demuxer-cache-time", "pause", "paused-for-cache", "eof-reached", "seeking")
            .forEachIndexed { at, property -> send("observe_property", JsonPrimitive(at + 1), JsonPrimitive(property)) }
        thread(name = "mpv outside", isDaemon = true) { talk() }
    }

    private fun connect(name: String): RandomAccessFile {
        val until = System.nanoTime() + LONGEST_START_MS * 1_000_000
        while (true) try {
            return RandomAccessFile(name, "rw")
        } catch (e: FileNotFoundException) {
            if (!process.isAlive || System.nanoTime() > until) throw e
            Thread.sleep(50)
        }
    }

    override fun load(address: String, options: String): Boolean {
        // By names, as their order isn't the same in every version.
        val order = ask("loadfile", buildJsonObject { put("name", "loadfile"); put("url", address); put("flags", "replace"); put("options", options) })
        return answer(order) != null
    }

    /** Only says that it is on its way. */
    override fun command(vararg words: String): Boolean {
        send(words[0], *words.drop(1).map(::JsonPrimitive).toTypedArray())
        return !closing
    }

    override fun set(name: String, value: String) { send("set_property", JsonPrimitive(name), JsonPrimitive(value)) }

    /** Waits for the answer, so not from the thread that hears it. */
    override fun get(name: String): String? = when (val data = answer(send("get_property", JsonPrimitive(name)))?.get("data")) {
        null, JsonNull -> null
        is JsonPrimitive -> data.content
        else -> data.toString()
    }

    private fun send(name: String, vararg rest: JsonElement) = ask(name, buildJsonArray { add(JsonPrimitive(name)); rest.forEach(::add) })

    private fun ask(name: String, command: JsonElement): Order {
        val number = numbers.incrementAndGet()
        val order = Order(name)
        orders[number] = order
        outgoing += (buildJsonObject { put("command", command); put("request_id", number) }.toString() + "\n").toByteArray()
        return order
    }

    /** Null when it was refused, or when mpv is gone. */
    private fun answer(order: Order): JsonObject? = runCatching { order.answer.get(LONGEST_ANSWER_MS, TimeUnit.MILLISECONDS) }.getOrNull()?.takeIf { it.isGood }

    private val JsonObject.isGood get() = word("error") == "success"
    private fun JsonObject.word(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(name: String) = (get(name) as? JsonPrimitive)?.intOrNull

    /** Java can't write to a pipe while it waits for something to read there, so nothing here ever waits in a read. */
    private fun talk() {
        val line = ByteArrayOutputStream()
        try {
            val incoming = FileInputStream(pipe.fd)
            while (process.isAlive) {
                val ready = incoming.available()
                if (ready == 0) { outgoing.poll(15, TimeUnit.MILLISECONDS)?.let(pipe::write); continue }
                for (byte in incoming.readNBytes(minOf(ready, 65_536))) {
                    if (byte != '\n'.code.toByte()) { line.write(byte.toInt()); continue }
                    val ours = hear(line.toString(Charsets.UTF_8))
                    line.reset()
                    if (!ours) { closing = true; running -= process; return onLeft(this) }
                }
                while (true) pipe.write(outgoing.poll() ?: break)
            }
        } catch (e: IOException) {
            // The pipe ends a moment before mpv does.
            process.waitFor(LONGEST_END_MS, TimeUnit.MILLISECONDS)
        } finally {
            runCatching { pipe.close() }
            orders.values.forEach { it.answer.cancel(false) }
        }
        running -= process
        if (!closing) { closing = true; onLeft(this) }
    }

    /** False when mpv now plays something that isn't from here. */
    private fun hear(line: String): Boolean {
        val said = try { Json.parseToJsonElement(line) as? JsonObject } catch (_: SerializationException) { null } ?: return true
        when (said.word("event")) {
            null -> orders.remove(said.number("request_id"))?.let { order ->
                // Only what was asked and what mpv calls the problem: the rest can hold addresses with a login in them.
                if (!said.isGood) Logger.log("mpv outside ${order.name}: ${said.word("error")}")
                if (order.name == "loadfile") entry = (said["data"] as? JsonObject)?.number("playlist_entry_id")
                order.answer.complete(said)
            }
            "property-change" -> (said["data"] as? JsonPrimitive).let { onChange(said.word("name").orEmpty(), it?.booleanOrNull ?: it?.doubleOrNull) }
            "start-file" -> return said.number("playlist_entry_id") == entry
            "file-loaded" -> onLoaded()
            "end-file" -> when (said.word("reason")) {
                "error" -> onEnd(said.word("file_error").orEmpty())
                "eof" -> onEnd(null)
                // The file only named another one.
                "redirect" -> entry = said.number("playlist_insert_id")
            }
        }
        return true
    }

    /** Waits until mpv is gone. */
    override fun close() {
        if (closing) return
        closing = true
        send("quit")
        if (!process.waitFor(LONGEST_END_MS, TimeUnit.MILLISECONDS)) process.destroyForcibly()
        running -= process
    }

    private companion object {
        const val LONGEST_START_MS = 10_000L
        const val LONGEST_ANSWER_MS = 10_000L
        const val LONGEST_END_MS = 2_000L

        /** What plays there comes through Editotsu, so none stays when it ends, whatever it was doing. */
        val running: MutableSet<Process> = ConcurrentHashMap.newKeySet()

        init {
            Runtime.getRuntime().addShutdownHook(Thread { running.forEach { if (!it.waitFor(LONGEST_END_MS, TimeUnit.MILLISECONDS)) it.destroyForcibly() } })
        }
    }
}
