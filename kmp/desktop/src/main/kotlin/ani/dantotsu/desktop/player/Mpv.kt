package ani.dantotsu.desktop.player

import ani.dantotsu.util.Logger
import java.io.File
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * mpv, reached through its own C interface (client.h and render.h). It draws each picture, with the subtitles in it, into
 * memory of ours, so the video is a part of the page like any other on every system.
 *
 * [onPicture], [onChange], [onLoaded] and [onEnd] come from threads of its own.
 */
class Mpv(
    options: Map<String, String>,
    private val onPicture: (Image) -> Unit,
    private val onChange: (name: String, value: Any?) -> Unit,
    private val onLoaded: () -> Unit,
    /** With what went wrong, or null at the usual end. */
    private val onEnd: (String?) -> Unit,
) : VideoPlayer {
    private val arena = Arena.ofShared()
    private val handle: MemorySegment
    private val render: MemorySegment
    private val wake = Semaphore(0)
    @Volatile private var closing = false
    @Volatile private var width = 0
    @Volatile private var height = 0
    @Volatile private var resized = false
    /** Held while mpv is spoken to: nothing may reach it once it is gone. */
    private val lock = java.util.concurrent.locks.ReentrantReadWriteLock()
    private val threads: List<Thread>

    init {
        // mpv reads numbers with a point and refuses to start in a language that writes them with a comma.
        Arena.ofConfined().use { Native.setLocale?.invoke(Native.NUMBERS, it.allocateFrom("C")) as MemorySegment? }
        handle = Native.create.invoke() as MemorySegment
        if (handle == MemorySegment.NULL) throw IOException("mpv didn't start")
        (mapOf("vo" to "libmpv", "config" to "no", "terminal" to "no", "osc" to "no", "osd-level" to "0", "input-default-bindings" to "no",
            "ytdl" to "no", "load-scripts" to "no", "keep-open" to "yes", "idle" to "yes", "hwdec" to "auto-copy") + options)
            .forEach { (name, value) -> option(name, value) }
        check(Native.initialize.invoke(handle) as Int)
        val context = arena.allocate(ADDRESS)
        val parameters = parameters(arena, API_TYPE to arena.allocateFrom("sw"))
        check(Native.renderCreate.invoke(context, handle, parameters) as Int)
        render = context.get(ADDRESS, 0)
        val wakes = MethodHandles.lookup().bind(this, "wakes", MethodType.methodType(Void.TYPE, MemorySegment::class.java))
        Native.renderCallback.invoke(render, Native.linker.upcallStub(wakes, FunctionDescriptor.ofVoid(ADDRESS), arena), MemorySegment.NULL)
        threads = listOf(thread(name = "mpv pictures", isDaemon = true) { draw() }, thread(name = "mpv events", isDaemon = true) { listen() })
    }

    /** The size to draw in, in points of the screen. */
    fun resize(width: Int, height: Int) {
        if (this.width == width && this.height == height) return
        this.width = width
        this.height = height
        resized = true
        wake.release()
    }

    override fun load(address: String, options: String) = command("loadfile", address, "replace", "-1", options)

    override fun command(vararg words: String): Boolean = speak(false) {
        Arena.ofConfined().use { arena ->
            val list = arena.allocate(ADDRESS, words.size + 1L)
            words.forEachIndexed { at, word -> list.setAtIndex(ADDRESS, at.toLong(), arena.allocateFrom(word)) }
            // Only what was asked and what mpv calls the problem: the rest can hold addresses with a login in them.
            (Native.command.invoke(handle, list) as Int).also { if (it < 0) Logger.log("mpv ${words[0]}: ${problem(it)}") } >= 0
        }
    }

    override operator fun set(name: String, value: String) = speak(Unit) {
        Arena.ofConfined().use { arena ->
            val answer = Native.setProperty.invoke(handle, arena.allocateFrom(name), arena.allocateFrom(value)) as Int
            if (answer < 0) Logger.log("mpv $name: ${problem(answer)}")
        }
    }

    /** Lists such as `track-list` come as JSON. */
    override operator fun get(name: String): String? = speak(null) {
        Arena.ofConfined().use { arena ->
            val found = Native.getProperty.invoke(handle, arena.allocateFrom(name)) as MemorySegment
            if (found == MemorySegment.NULL) null
            else found.reinterpret(Long.MAX_VALUE).getString(0).also { Native.free.invoke(found) }
        }
    }

    fun watchNumber(name: String) = watch(name, DOUBLE)
    fun watchSwitch(name: String) = watch(name, FLAG)
    fun watchText(name: String) = watch(name, STRING)

    /** Waits until mpv is gone. Not from one of its own threads. */
    override fun close() {
        if (closing) return
        closing = true
        wake.release()
        Native.wakeUp.invoke(handle)
        threads.forEach { it.join() }
        lock.writeLock().lock()
        try {
            Native.renderFree.invoke(render)
            Native.destroy.invoke(handle)
            arena.close()
        } finally {
            lock.writeLock().unlock()
        }
    }

    private inline fun <T> speak(otherwise: T, words: () -> T): T {
        lock.readLock().lock()
        try {
            return if (closing) otherwise else words()
        } finally {
            lock.readLock().unlock()
        }
    }

    private fun watch(name: String, format: Int) = speak(Unit) {
        Arena.ofConfined().use { Native.observe.invoke(handle, 0L, it.allocateFrom(name), format) as Int }
    }

    private fun option(name: String, value: String) = Arena.ofConfined().use { arena ->
        val answer = Native.setOption.invoke(handle, arena.allocateFrom(name), arena.allocateFrom(value)) as Int
        if (answer < 0) Logger.log("mpv option $name: ${problem(answer)}")
    }

    @Suppress("unused") // called by mpv
    private fun wakes(nothing: MemorySegment) = wake.release()

    private fun draw() {
        var memory = Arena.ofConfined()
        var place = MemorySegment.NULL
        var drawnWidth = 0
        var drawnHeight = 0
        while (true) {
            wake.acquire()
            wake.drainPermits()
            if (closing) break
            val fresh = (Native.renderUpdate.invoke(render) as Long) and FRAME != 0L
            val sizeChanged = resized
            resized = false
            val (wide, high) = width to height
            if (!fresh && !sizeChanged || wide <= 0 || high <= 0) continue
            // Rows that start at a multiple of 64 are drawn faster.
            val stride = (wide * 4L + 63) / 64 * 64
            if (wide != drawnWidth || high != drawnHeight) {
                memory.close()
                memory = Arena.ofConfined()
                place = memory.allocate(stride * high, 64)
                drawnWidth = wide
                drawnHeight = high
            }
            Arena.ofConfined().use { arena ->
                val size = arena.allocateFrom(JAVA_INT, wide, high)
                val parameters = parameters(
                    arena, SW_SIZE to size, SW_FORMAT to arena.allocateFrom("rgb0"),
                    SW_STRIDE to arena.allocateFrom(JAVA_LONG, stride), SW_POINTER to place,
                )
                if (Native.renderDraw.invoke(render, parameters) as Int >= 0) onPicture(picture(place, wide, high, stride))
            }
        }
        memory.close()
    }

    /** A copy: the page may still show it while the next one is drawn. */
    private fun picture(place: MemorySegment, wide: Int, high: Int, stride: Long): Image {
        // mpv leaves the fourth byte empty. In a colour type with transparency it would make the window see-through there.
        val info = ImageInfo(wide, high, ColorType.RGB_888X, ColorAlphaType.OPAQUE)
        return Image.makeRaster(info, Data.makeFromBytes(place.toArray(JAVA_BYTE)), stride.toInt())
    }

    private fun listen() {
        while (!closing) {
            val event = (Native.waitEvent.invoke(handle, 1.0) as MemorySegment).reinterpret(EVENT_SIZE)
            val data = event.get(ADDRESS, 16)
            when (event.get(JAVA_INT, 0)) {
                SHUTDOWN -> return
                FILE_LOADED -> onLoaded()
                END_FILE -> data.reinterpret(8).run {
                    if (get(JAVA_INT, 0) == ENDED_BADLY) onEnd(problem(get(JAVA_INT, 4))) else if (get(JAVA_INT, 0) == ENDED) onEnd(null)
                }
                PROPERTY_CHANGE -> data.reinterpret(24).run {
                    val value = get(ADDRESS, 16)
                    onChange(get(ADDRESS, 0).reinterpret(Long.MAX_VALUE).getString(0), when (get(JAVA_INT, 8)) {
                        DOUBLE -> value.reinterpret(8).get(JAVA_DOUBLE, 0)
                        FLAG -> value.reinterpret(4).get(JAVA_INT, 0) != 0
                        STRING -> value.reinterpret(8).get(ADDRESS, 0).reinterpret(Long.MAX_VALUE).getString(0)
                        else -> null
                    })
                }
            }
        }
    }

    private fun check(answer: Int) {
        if (answer < 0) throw IOException("mpv: ${problem(answer)}")
    }

    private fun problem(answer: Int) = (Native.errorText.invoke(answer) as MemorySegment).reinterpret(Long.MAX_VALUE).getString(0)

    private fun parameters(arena: Arena, vararg all: Pair<Int, MemorySegment>): MemorySegment {
        val list = arena.allocate(PARAMETER, all.size + 1L)
        all.forEachIndexed { at, (kind, data) ->
            list.set(JAVA_INT, at * 16L, kind)
            list.set(ADDRESS, at * 16L + 8, data)
        }
        return list
    }

    companion object {
        private const val EVENT_SIZE = 24L
        private const val FRAME = 1L

        private const val FLAG = 3
        private const val DOUBLE = 5
        private const val STRING = 1

        private const val SHUTDOWN = 1
        private const val END_FILE = 7
        private const val FILE_LOADED = 8
        private const val PROPERTY_CHANGE = 22
        private const val ENDED = 0
        private const val ENDED_BADLY = 4

        private const val API_TYPE = 1
        private const val SW_SIZE = 17
        private const val SW_FORMAT = 18
        private const val SW_STRIDE = 19
        private const val SW_POINTER = 20
        private val PARAMETER = MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), ADDRESS)

        /** Whether mpv is on this computer. */
        val isThere: Boolean get() = library != null

        private val library: SymbolLookup? by lazy {
            val own = System.getProperty("compose.application.resources.dir")?.let(::File)
            val names = listOf("libmpv.2.dylib", "libmpv.so.2", "libmpv-2.dll")
            val places = listOfNotNull(own) + listOf("/opt/homebrew/lib", "/usr/local/lib", "/usr/lib", "/usr/lib64", "/usr/lib/x86_64-linux-gnu", "/app/lib").map(::File)
            val fromPath = places.flatMap { folder -> names.map(folder::resolve) }.filter(File::exists).firstNotNullOfOrNull {
                try {
                    SymbolLookup.libraryLookup(it.toPath(), Arena.global())
                } catch (e: IllegalArgumentException) {
                    Logger.log("mpv not loaded: ${e.message}")
                    null
                }
            }
            fromPath ?: names.firstNotNullOfOrNull { name ->
                runCatching { SymbolLookup.libraryLookup(name, Arena.global()) }.getOrNull()
            }
        }
    }

    private object Native {
        val linker: Linker = Linker.nativeLinker()

        /** The number of LC_NUMERIC, which systems don't agree on. */
        val NUMBERS = if (System.getProperty("os.name") == "Linux") 1 else 4
        /** Not everywhere among what Java finds by itself. */
        val setLocale = linker.defaultLookup().find("setlocale").orElse(null)?.let { linker.downcallHandle(it, FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS)) }

        private fun function(name: String, shape: FunctionDescriptor) =
            linker.downcallHandle((library ?: throw IOException("mpv isn't installed")).findOrThrow(name), shape)

        val create = function("mpv_create", FunctionDescriptor.of(ADDRESS))
        val initialize = function("mpv_initialize", FunctionDescriptor.of(JAVA_INT, ADDRESS))
        val destroy = function("mpv_terminate_destroy", FunctionDescriptor.ofVoid(ADDRESS))
        val setOption = function("mpv_set_option_string", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))
        val setProperty = function("mpv_set_property_string", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))
        val getProperty = function("mpv_get_property_string", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
        val observe = function("mpv_observe_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, JAVA_INT))
        val command = function("mpv_command", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
        val waitEvent = function("mpv_wait_event", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_DOUBLE))
        val wakeUp = function("mpv_wakeup", FunctionDescriptor.ofVoid(ADDRESS))
        val free = function("mpv_free", FunctionDescriptor.ofVoid(ADDRESS))
        val errorText = function("mpv_error_string", FunctionDescriptor.of(ADDRESS, JAVA_INT))
        val renderCreate = function("mpv_render_context_create", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))
        val renderCallback = function("mpv_render_context_set_update_callback", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS))
        val renderUpdate = function("mpv_render_context_update", FunctionDescriptor.of(JAVA_LONG, ADDRESS))
        val renderDraw = function("mpv_render_context_render", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
        val renderFree = function("mpv_render_context_free", FunctionDescriptor.ofVoid(ADDRESS))
    }
}
