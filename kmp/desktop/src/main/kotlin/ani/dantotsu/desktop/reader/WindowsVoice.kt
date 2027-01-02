package ani.dantotsu.desktop.reader

import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runInterruptible

/**
 * Windows' own voices. Java calls them itself, so they are the same whether Editotsu.exe started the app or Editotsu.bat. Windows takes long
 * to get a voice ready and to put it away, so one stays from sentence to sentence, and goes soon after the last.
 */
internal class WindowsVoice : Voice {
    private val reader = ThreadPoolExecutor(0, 1, 1, TimeUnit.SECONDS, LinkedBlockingQueue(), ::Reader).asCoroutineDispatcher()

    override suspend fun say(words: String, speed: Float) = runInterruptible(reader) { (Thread.currentThread() as Reader).say(words, speed) }

    override fun voices(): List<String> = Arena.ofConfined().use {
        check("CoInitializeEx", enter.invokeWithArguments(MemorySegment.NULL, OWN_THREAD))
        try { it.installed { name, _ -> name }.distinct() } finally { leave.invokeWithArguments() }
    }

    /** What Windows gives to a thread is only for that thread, and has to be given back by it. */
    private class Reader(private val sentences: Runnable) : Thread("voice") {
        init { isDaemon = true }
        private var entered = false
        private var voice: MemorySegment? = null
        private var name = ""
        private var unheard = 0

        override fun run() {
            try {
                sentences.run()
            } finally {
                voice?.ask(2)
                if (entered) leave.invokeWithArguments()
            }
        }

        fun say(words: String, speed: Float) = Arena.ofConfined().use {
            val voice = voice ?: it.first()
            // Without a name it is the one that is chosen in Windows, and also when somebody has removed the other.
            val wanted = selectedVoice()
            if (wanted != name) {
                if (wanted.isEmpty() || it.installed { name, one -> if (name == wanted) voice.call("SetVoice", 18, one) else null }.isEmpty()) voice.call("SetVoice", 18, MemorySegment.NULL)
                name = wanted
            }
            // Where sound goes now: headphones may have come since the last sentence.
            voice.call("SetOutput", 13, MemorySegment.NULL, 1)
            voice.call("SetRate", 28, (log2(speed) * 6).roundToInt().coerceIn(-10, 10))
            val began = System.nanoTime()
            voice.call("Speak", 20, it.words(words), MEANWHILE or NO_MARKUP, MemorySegment.NULL)
            while (voice.call("WaitUntilDone", 32, LOOKS_UP_MS) == NOT_YET) if (interrupted()) {
                voice.call("Speak", 20, MemorySegment.NULL, SILENCE, MemorySegment.NULL)
                throw InterruptedException()
            }
            val status = it.allocate(STATUS_BYTES, 4)
            voice.call("GetStatus", 22, status, MemorySegment.NULL)
            check("Speak", status.get(JAVA_INT, LAST_RESULT))
            // A voice says nothing in letters that it doesn't know, and is done at once. The pages would fly by to the end of the book.
            // Dots and dashes alone are silent in every voice.
            if (words.any(Char::isLetterOrDigit)) unheard = if (System.nanoTime() - began > UNHEARD_NS) 0 else unheard + 1
            if (unheard == MOST_UNHEARD) { unheard = 0; throw IOException("no voice for this language") }
        }

        private fun Arena.first(): MemorySegment {
            if (!entered) check("CoInitializeEx", enter.invokeWithArguments(MemorySegment.NULL, OWN_THREAD))
            entered = true
            return new(VOICE).also { voice = it }
        }
    }

    private companion object {
        // Windows' names for its voice and for a list of voices, and for what can be asked of each.
        val VOICE = "{96749377-3391-11D2-9EE3-00C04F797396}" to "{6C44DF74-72B9-4992-A1EC-EF996E0422D4}"
        val LIST = "{A910187F-0C7A-45AC-92CC-59EDAFB77B53}" to "{2D3D3845-39AF-4850-BBF9-40B49780011D}"

        /** Programs are shown the first alone, but it reads with the newer ones of the second as well. */
        val LISTS = listOf("Speech", "Speech_OneCore").map { "HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\$it\\Voices" }

        const val OWN_THREAD = 2
        const val MEANWHILE = 0x1
        const val SILENCE = 0x2
        const val NO_MARKUP = 0x10
        const val NOT_YET = 1
        const val LOOKS_UP_MS = 30

        // Places in Windows' SPVOICESTATUS.
        const val STATUS_BYTES = 52L
        const val LAST_RESULT = 8L

        /** Even the shortest word takes longer. */
        const val UNHEARD_NS = 200_000_000L

        /** One or two can be foreign words in a book that the voice reads well. */
        const val MOST_UNHEARD = 3

        fun from(library: String, name: String, kind: FunctionDescriptor) =
            Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup(library, Arena.global()).findOrThrow(name), kind)
        val enter by lazy { from("ole32", "CoInitializeEx", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT)) }
        val leave by lazy { from("ole32", "CoUninitialize", FunctionDescriptor.ofVoid()) }
        val create by lazy { from("ole32", "CoCreateInstance", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS)) }
        val idOf by lazy { from("ole32", "IIDFromString", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)) }
        val free by lazy { from("ole32", "CoTaskMemFree", FunctionDescriptor.ofVoid(ADDRESS)) }

        /** What [look] finds in the voices that are there. Each has its name, and is only there for as long as it is looked at. */
        fun <T : Any> Arena.installed(look: (String, MemorySegment) -> T?): List<T> = LISTS.flatMap { place ->
            new(LIST).released { list ->
                // Not every Windows has the newer ones.
                if (list.ask(15, words(place), 0) < 0) return@released emptyList()
                made { list.call("EnumTokens", 18, MemorySegment.NULL, MemorySegment.NULL, it) }.released { all ->
                    val count = allocate(JAVA_INT)
                    all.call("GetCount", 8, count)
                    (0..<count.get(JAVA_INT, 0)).mapNotNull { at -> made { all.call("Item", 7, at, it) }.released { look(name(it), it) } }
                }
            }
        }

        fun Arena.name(voice: MemorySegment): String {
            val name = made { voice.call("GetStringValue", 6, MemorySegment.NULL, it) }
            return try { name.reinterpret(Long.MAX_VALUE).getString(0, Charsets.UTF_16LE) } finally { free.invokeWithArguments(name) }
        }

        fun Arena.words(words: String): MemorySegment = allocateFrom(words, Charsets.UTF_16LE)
        fun Arena.id(text: String): MemorySegment = allocate(16, 4).also { check("IIDFromString", idOf.invokeWithArguments(words(text), it)) }
        fun Arena.new(kind: Pair<String, String>) = made { check("CoCreateInstance", create.invokeWithArguments(id(kind.first), MemorySegment.NULL, 1, id(kind.second), it)) }

        /** Windows writes into what [make] gets where the new object is. */
        fun Arena.made(make: (MemorySegment) -> Unit): MemorySegment = allocate(ADDRESS).also(make).get(ADDRESS, 0)

        /** Windows counts who uses an object, and keeps it until nobody does. */
        fun <T> MemorySegment.released(use: (MemorySegment) -> T): T = try { use(this) } finally { ask(2) }

        /** Calls a function of a Windows object by its [place] in the table that the object begins with. */
        fun MemorySegment.ask(place: Int, vararg given: Any): Int {
            val function = reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0).reinterpret(ADDRESS.byteSize() * (place + 1)).getAtIndex(ADDRESS, place.toLong())
            val takes = given.map { if (it is Int) JAVA_INT else ADDRESS }
            return Linker.nativeLinker().downcallHandle(function, FunctionDescriptor.of(JAVA_INT, ADDRESS, *takes.toTypedArray())).invokeWithArguments(this, *given) as Int
        }

        fun MemorySegment.call(name: String, place: Int, vararg given: Any) = check(name, ask(place, *given))

        fun check(name: String, answer: Any?): Int = (answer as Int).also { if (it < 0) throw IOException("$name: %08X".format(it)) }
    }
}
