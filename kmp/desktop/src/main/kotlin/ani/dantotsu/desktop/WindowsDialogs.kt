package ani.dantotsu.desktop

import androidx.compose.ui.awt.ComposeWindow
import ani.dantotsu.util.Logger
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Windows' own dialogs for files and folders, in front of the [window], which can't be used meanwhile. Java calls them itself, so they are
 * the same whether Editotsu.exe started the app or Editotsu.bat.
 */
internal class WindowsDialogs(private val window: ComposeWindow) {
    /** A second press that comes before the dialog is there doesn't open another one. */
    private val isOpen = AtomicBoolean()

    /** Only files with these [endings] are offered, but any name can be typed. */
    suspend fun files(endings: Array<out String>): List<File> = open(OPEN, MANY) { offer(it, endings) }
        .filter { file -> endings.any { file.name.endsWith(it, ignoreCase = true) } }

    /** Windows puts the ending of [name] behind what is typed without it. */
    suspend fun save(name: String): File? = open(SAVE, ONLY_OFFERED_ENDINGS) {
        val ending = File(name).extension
        offer(it, arrayOf(".$ending"))
        it.call("SetDefaultExtension", 22, words(ending))
        it.call("SetFileName", 15, words(name))
    }.firstOrNull()

    suspend fun folder(initial: File?): File? = open(OPEN, FOLDERS) { dialog ->
        if (initial?.isDirectory == true) at(initial.absolutePath) { dialog.call("SetFolder", 12, it) }
    }.firstOrNull()

    /** Nothing is done with a folder that Windows can't find. */
    private fun Arena.at(folder: String, use: (MemorySegment) -> Unit) {
        val item = allocate(ADDRESS)
        if (itemOf.invokeWithArguments(words(folder), MemorySegment.NULL, id(ITEM), item) as Int >= 0) item.get(ADDRESS, 0).released(use)
    }

    private fun Arena.offer(dialog: MemorySegment, endings: Array<out String>) {
        val kind = allocate(ADDRESS, 2)
        listOf(", ", ";").forEachIndexed { at, between -> kind.setAtIndex(ADDRESS, at.toLong(), words(endings.joinToString(between) { "*$it" })) }
        dialog.call("SetFileTypes", 4, 1, kind)
    }

    /**
     * A dialog keeps the thread that opens it until it is closed, and that has to be one COM doesn't share with others. On a thread of its
     * own the page goes on drawing, and the app can end without waiting for it.
     */
    private suspend fun open(kind: Pair<String, String>, options: Int, prepare: Arena.(MemorySegment) -> Unit): List<File> {
        if (!isOpen.compareAndSet(false, true)) return emptyList()
        val owner = MemorySegment.ofAddress(window.windowHandle)
        return suspendCancellableCoroutine { waiting ->
            thread(name = "file dialog", isDaemon = true) {
                val chosen = runCatching { Arena.ofConfined().use { it.show(owner, kind, options, prepare) } }
                    .onFailure { Logger.log("File dialog: $it") }.getOrDefault(emptyList())
                isOpen.set(false)
                waiting.resume(chosen)
            }
        }
    }

    private fun Arena.show(owner: MemorySegment, kind: Pair<String, String>, options: Int, prepare: Arena.(MemorySegment) -> Unit): List<File> {
        check("CoInitializeEx", enter.invokeWithArguments(MemorySegment.NULL, OWN_THREAD))
        try {
            return made { check("CoCreateInstance", create.invokeWithArguments(id(kind.first), MemorySegment.NULL, 1, id(kind.second), it)) }.released { dialog ->
                val usual = allocate(JAVA_INT)
                dialog.call("GetOptions", 10, usual)
                dialog.call("SetOptions", 9, usual.get(JAVA_INT, 0) or ON_DISK or options)
                // For the first time. Later Windows starts where somebody was last; without this it would be the app's own folder.
                at("shell:Personal") { dialog.call("SetDefaultFolder", 11, it) }
                prepare(dialog)
                val answer = dialog.ask(3, owner)
                if (answer == CANCELLED) return@released emptyList()
                check("Show", answer)
                if (kind == SAVE) return@released listOf(made { dialog.call("GetResult", 20, it) }.released { file(it) })
                made { dialog.call("GetResults", 27, it) }.released { all ->
                    val count = allocate(JAVA_INT)
                    all.call("GetCount", 7, count)
                    List(count.get(JAVA_INT, 0)) { at -> made { all.call("GetItemAt", 8, at, it) }.released { item -> file(item) } }
                }
            }
        } finally {
            leave.invokeWithArguments()
        }
    }

    private companion object {
        // Windows' names for its dialogs, and for what can be asked of each.
        val OPEN = "{DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7}" to "{d57c7288-d4ad-4768-be02-9d969532d960}"
        val SAVE = "{C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}" to "{84bccd23-5fde-4cdb-aea4-af64b83d78ab}"
        const val ITEM = "{43826d1e-e718-42ee-bc55-a1e261c37bfe}"

        const val ONLY_OFFERED_ENDINGS = 0x4
        const val FOLDERS = 0x20
        const val ON_DISK = 0x40
        const val MANY = 0x200

        const val OWN_THREAD = 2
        const val WHOLE_PATH = 0x80058000.toInt()
        const val CANCELLED = 0x800704C7.toInt()

        fun from(library: String, name: String, kind: FunctionDescriptor) =
            Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup(library, Arena.global()).findOrThrow(name), kind)
        val enter by lazy { from("ole32", "CoInitializeEx", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT)) }
        val leave by lazy { from("ole32", "CoUninitialize", FunctionDescriptor.ofVoid()) }
        val create by lazy { from("ole32", "CoCreateInstance", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS)) }
        val idOf by lazy { from("ole32", "IIDFromString", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)) }
        val free by lazy { from("ole32", "CoTaskMemFree", FunctionDescriptor.ofVoid(ADDRESS)) }
        val itemOf by lazy { from("shell32", "SHCreateItemFromParsingName", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)) }

        fun Arena.words(words: String): MemorySegment = allocateFrom(words, Charsets.UTF_16LE)
        fun Arena.id(text: String): MemorySegment = allocate(16, 4).also { check("IIDFromString", idOf.invokeWithArguments(words(text), it)) }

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

        fun check(name: String, answer: Any?) = check(answer as Int >= 0) { "$name: %08X".format(answer) }

        fun Arena.file(item: MemorySegment): File {
            val path = made { item.call("GetDisplayName", 5, WHOLE_PATH, it) }
            return try { File(path.reinterpret(Long.MAX_VALUE).getString(0, Charsets.UTF_16LE)) } finally { free.invokeWithArguments(path) }
        }
    }
}
