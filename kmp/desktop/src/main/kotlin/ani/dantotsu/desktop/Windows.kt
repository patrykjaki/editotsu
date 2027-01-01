package ani.dantotsu.desktop

import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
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

    /** The accent colour from Windows' settings, as 0xAARRGGBB. */
    fun accent(): Int? = if (!here) null else runCatching {
        val said = ProcessBuilder("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\DWM", "/v", "AccentColor").redirectErrorStream(true).start()
            .inputStream.bufferedReader().use { it.readText() }
        accentIn(said)
    }.getOrNull()

    /** Windows opens the app for its links, for this user alone. [folder] is where the app was unpacked. */
    fun claimLinks(folder: File) {
        val key = "HKCU\\Software\\Classes\\editotsu"
        listOf(
            listOf(key, "/ve", "/d", "URL:Editotsu"),
            listOf(key, "/v", "URL Protocol", "/d", ""),
            listOf("$key\\shell\\open\\command", "/ve", "/d", linkCommand(folder.path, System.getProperty("java.home"))),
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
