package ani.dantotsu.desktop

import androidx.compose.ui.graphics.Color
import java.awt.EventQueue
import java.awt.Toolkit
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread

/** What the app asks of Windows itself. */
object Windows {
    val here = System.getProperty("os.name").startsWith("Windows")

    private const val DARK = 20
    private const val TITLE_BAR = 35
    private const val TITLE = 36

    private val setAttribute by lazy {
        runCatching {
            Linker.nativeLinker().downcallHandle(
                SymbolLookup.libraryLookup("dwmapi", Arena.global()).findOrThrow("DwmSetWindowAttribute"),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT),
            )
        }.getOrNull()
    }

    /** The title bar in the page's colours. Windows 10 only knows light and dark, and leaves the rest as it is. */
    fun paintTitleBar(window: Long, dark: Boolean, back: Int, words: Int) {
        val set = setAttribute ?: return
        Arena.ofConfined().use { arena ->
            listOf(DARK to if (dark) 1 else 0, TITLE_BAR to windowsColour(back), TITLE to windowsColour(words)).forEach { (what, value) ->
                set.invokeWithArguments(MemorySegment.ofAddress(window), what, arena.allocateFrom(JAVA_INT, value), Int.SIZE_BYTES)
            }
        }
    }

    internal fun user(name: String, result: MemoryLayout, vararg takes: MemoryLayout) = Linker.nativeLinker()
        .downcallHandle(SymbolLookup.libraryLookup("user32", Arena.global()).findOrThrow(name), FunctionDescriptor.of(result, *takes))

    private val styleOf by lazy { user("GetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT) }
    private val changeStyle by lazy { user("SetWindowLongPtrW", JAVA_LONG, ADDRESS, JAVA_INT, JAVA_LONG) }
    private val placeOf by lazy { user("GetWindowPlacement", JAVA_INT, ADDRESS, ADDRESS) }
    private val putBack by lazy { user("SetWindowPlacement", JAVA_INT, ADDRESS, ADDRESS) }
    private val move by lazy { user("SetWindowPos", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT) }
    private val screenOf by lazy { user("MonitorFromWindow", ADDRESS, ADDRESS, JAVA_INT) }
    private val aboutScreen by lazy { user("GetMonitorInfoW", JAVA_INT, ADDRESS, ADDRESS) }

    private const val STYLE = -16
    private const val FRAME = 0x00CF0000L
    private const val PLACEMENT_BYTES = 44L
    private const val SCREEN_BYTES = 40L

    /** Where the window was before it filled the screen. */
    private var before: ByteArray? = null

    /**
     * The window over the whole screen, and back to where it was. Java's own way takes the screen for itself, which doesn't go together
     * with how pages are drawn. As browsers do it, the window only loses its frame and becomes as large as the screen.
     */
    fun fillScreen(window: Long, full: Boolean) {
        Arena.ofConfined().use { arena ->
            val it = MemorySegment.ofAddress(window)
            val nothing = MemorySegment.NULL
            val style = styleOf.invokeWithArguments(it, STYLE) as Long
            val place = arena.allocate(PLACEMENT_BYTES, 4)
            if (full) {
                if (before != null) return
                place.set(JAVA_INT, 0, PLACEMENT_BYTES.toInt())
                val screen = arena.allocate(SCREEN_BYTES, 4)
                screen.set(JAVA_INT, 0, SCREEN_BYTES.toInt())
                val nearest = 2
                if (placeOf.invokeWithArguments(it, place) as Int == 0) return
                if (aboutScreen.invokeWithArguments(screenOf.invokeWithArguments(it, nearest), screen) as Int == 0) return
                before = place.toArray(JAVA_BYTE)
                val (left, top, right, bottom) = (1L..4L).map { side -> screen.get(JAVA_INT, side * 4) }
                changeStyle.invokeWithArguments(it, STYLE, style and FRAME.inv())
                // The frame has changed (0x20), windows that belong to this one stay where they are (0x200).
                move.invokeWithArguments(it, nothing, left, top, right - left, bottom - top, 0x220)
            } else {
                val old = before ?: return
                before = null
                MemorySegment.copy(old, 0, place, JAVA_BYTE, 0, old.size)
                changeStyle.invokeWithArguments(it, STYLE, style or FRAME)
                putBack.invokeWithArguments(it, place)
                // Neither moved nor resized nor raised, only drawn with its frame again.
                move.invokeWithArguments(it, nothing, 0, 0, 0, 0, 0x227)
            }
        }
    }

    private val stayOn by lazy {
        Linker.nativeLinker().downcallHandle(
            SymbolLookup.libraryLookup("kernel32", Arena.global()).findOrThrow("SetThreadExecutionState"), FunctionDescriptor.of(JAVA_INT, JAVA_INT),
        )
    }

    /** The screen stays on while a video plays. Windows counts it for the thread that asks, so always from the same one. */
    fun keepAwake(on: Boolean) {
        if (here) runCatching { stayOn.invokeWithArguments(if (on) 0x80000003.toInt() else 0x80000000.toInt()) }
    }

    /** The accent colour from Windows' settings, as 0xAARRGGBB. */
    fun accent(): Int? = if (!here) null else runCatching {
        val said = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\DWM", "/v", "AccentColor").redirectErrorStream(true).start()
            .inputStream.bufferedReader().use { it.readText() }
        accentIn(said)
    }.getOrNull()

    private val readRegistry by lazy {
        Linker.nativeLinker().downcallHandle(
            SymbolLookup.libraryLookup("advapi32", Arena.global()).findOrThrow("RegGetValueW"), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS),
        )
    }

    /** Where the program called [name] said it is when it was installed, for this user before all others. */
    fun programPath(name: String): File? = if (!here) null else runCatching {
        // The numbers of HKEY_CURRENT_USER and HKEY_LOCAL_MACHINE.
        listOf(0x80000001, 0x80000002).firstNotNullOfOrNull { root ->
            Arena.ofConfined().use { arena ->
                val answer = arena.allocate(LONGEST_PATH * 2L, 2)
                val size = arena.allocateFrom(JAVA_INT, LONGEST_PATH * 2)
                val words = 2
                val result = readRegistry.invokeWithArguments(
                    MemorySegment.ofAddress(root.toInt().toLong()), arena.allocateFrom("SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\$name", Charsets.UTF_16LE),
                    MemorySegment.NULL, words, MemorySegment.NULL, answer, size,
                ) as Int
                if (result == 0) File(answer.getString(0, Charsets.UTF_16LE).trim('"')) else null
            }
        }
    }.getOrNull()

    private const val LONGEST_PATH = 4_096

    private val ask by lazy { user("SystemParametersInfoW", JAVA_INT, JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT) }

    /** False where "Animation effects" are off in Windows' settings. */
    fun animates(): Boolean = !here || runCatching {
        Arena.ofConfined().use { arena ->
            val animates = 0x1042
            val answer = arena.allocate(JAVA_INT)
            ask.invokeWithArguments(animates, 0, answer, 0) as Int == 0 || answer.get(JAVA_INT, 0) != 0
        }
    }.getOrDefault(true)

    /** Java keeps up with these of Windows' settings by itself. */
    private val contrastSays = listOf("highContrast.on", "frame.backgroundColor", "frame.textColor", "item.highlightColor", "item.highlightTextColor").map { "win.$it" }

    private fun contrast(): Contrast? {
        val said = contrastSays.map(Toolkit.getDefaultToolkit()::getDesktopProperty)
        if (said.first() != true) return null
        val (page, words, chosen, onChosen) = said.drop(1).map { Color((it as? java.awt.Color ?: return null).rgb) }
        return Contrast(page, words, chosen, onChosen)
    }

    /** The colours of the contrast theme that Windows has, now and after every change. */
    fun watchContrast(heard: (Contrast?) -> Unit) {
        if (!here) return
        heard(contrast())
        // One setting after the other changes, so it is asked once they all have.
        contrastSays.forEach { name -> Toolkit.getDefaultToolkit().addPropertyChangeListener(name) { EventQueue.invokeLater { heard(contrast()) } } }
    }

    /** Windows opens the app for its links, for this user alone. [folder] is where the app was unpacked. */
    fun claimLinks(folder: File) {
        val key = "HKCU\\Software\\Classes\\editotsu"
        listOf(
            listOf(key, "/ve", "/d", "URL:Editotsu"),
            listOf(key, "/v", "URL Protocol", "/d", ""),
            listOf("$key\\shell\\open\\command", "/ve", "/d", System.getProperty("editotsu.exe")?.let { "\"$it\" \"%1\"" } ?: linkCommand(folder.path, System.getProperty("java.home"))),
        ).forEach { ProcessBuilder(listOf("reg", "add") + it.map(::quoted) + "/f").redirectErrorStream(true).start().apply { inputStream.readAllBytes() }.waitFor() }
    }

    /** Java leaves quotes inside an argument as they are, and Windows would end the argument there. */
    private fun quoted(argument: String) = if ('"' in argument) argument.replace("\"", "\\\"") else argument
}

/** Windows writes a colour as blue, green, red. */
internal fun windowsColour(argb: Int) = (argb and 0xFF shl 16) or (argb and 0xFF00) or (argb shr 16 and 0xFF)

/** The colour in what `reg query` answers. */
internal fun accentIn(answer: String): Int? =
    Regex("AccentColor\\s+REG_DWORD\\s+0x([0-9a-fA-F]+)").find(answer)?.let { windowsColour(it.groupValues[1].toLong(16).toInt()) or (0xFF shl 24) }

/** How Windows starts the app with a link, the same way as Editotsu.bat does. */
internal fun linkCommand(folder: String, java: String) = "\"$java\\bin\\javaw.exe\" --enable-native-access=ALL-UNNAMED " +
    "\"-Dcompose.application.resources.dir=$folder\\resources\" \"-Deditotsu.folder=$folder\" -cp \"$folder\\app\\*\" ani.dantotsu.desktop.MainKt \"%1\""

/** Where a system starts the app once more for each link, the one already running gets it. Only the same user reaches [file]. */
class OneApp(private val file: File) {
    private val address = UnixDomainSocketAddress.of(file.toPath())

    /** False if no other is running. */
    fun tell(link: String) = runCatching {
        SocketChannel.open(address).use { Channels.newOutputStream(it).write(link.toByteArray()) }
    }.isSuccess

    fun listen(heard: (String) -> Unit) {
        // Left behind by one that was ended hard.
        file.delete()
        val door = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(address)
        file.deleteOnExit()
        thread(name = "links", isDaemon = true) {
            while (true) runCatching { door.accept().use { heard(Channels.newInputStream(it).readNBytes(LONGEST).decodeToString()) } }
        }
    }

    private companion object { const val LONGEST = 16_384 }
}
