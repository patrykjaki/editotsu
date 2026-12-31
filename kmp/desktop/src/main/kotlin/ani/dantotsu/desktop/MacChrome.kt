package ani.dantotsu.desktop

import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import javax.swing.SwingUtilities

/** The sidebar and back button that macOS draws (MacChrome.swift). Null where there is no such thing. */
class MacChrome private constructor(library: File) {
    private val linker = Linker.nativeLinker()
    private val symbols = SymbolLookup.libraryLookup(library.toPath(), Arena.global())
    private lateinit var select: (Int) -> Unit
    private lateinit var back: () -> Unit
    private lateinit var search: (String) -> Unit

    private val updateHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_chrome_update"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_BOOLEAN),
    )

    /** Colours the icons and the text cursor like the app's theme, and the window behind the page. */
    fun tint(argb: Int, window: Int) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_tint"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT)).invokeWithArguments(argb, window)
    }

    fun focusSearch() {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_focus_search"), FunctionDescriptor.ofVoid()).invokeWithArguments()
    }

    /** [selected] is -1 while something is searched for. */
    fun update(selected: Int, canGoBack: Boolean) {
        updateHandle.invokeWithArguments(selected, canGoBack)
    }

    /** False when this macOS is too old for the system's glass. */
    private fun attach(title: String, items: List<Pair<String, String>>, sidebarWidth: Double, backX: Double): Boolean {
        val arena = Arena.global()
        val lookup = MethodHandles.lookup()
        val onSelect = lookup.bind(this, "selected", MethodType.methodType(Void.TYPE, Int::class.java))
        val onBack = lookup.bind(this, "wentBack", MethodType.methodType(Void.TYPE))
        val onSearch = lookup.bind(this, "searched", MethodType.methodType(Void.TYPE, MemorySegment::class.java))
        val attach = linker.downcallHandle(
            symbols.findOrThrow("editotsu_chrome_attach"),
            FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, JAVA_DOUBLE, JAVA_DOUBLE, ADDRESS, ADDRESS, ADDRESS),
        )
        fun text(value: String): MemorySegment = arena.allocateFrom(value)
        return attach.invokeWithArguments(
            text(title), text(items.joinToString("\n") { "${it.first}\t${it.second}" }), sidebarWidth, backX,
            linker.upcallStub(onSelect, FunctionDescriptor.ofVoid(JAVA_INT), arena),
            linker.upcallStub(onBack, FunctionDescriptor.ofVoid(), arena),
            linker.upcallStub(onSearch, FunctionDescriptor.ofVoid(ADDRESS), arena),
        ) as Boolean
    }

    // Called on the system's main thread; the app's state belongs to Swing's.
    private fun selected(index: Int) = SwingUtilities.invokeLater { select(index) }
    private fun wentBack() = SwingUtilities.invokeLater { back() }
    private fun searched(text: MemorySegment) {
        val query = text.reinterpret(Long.MAX_VALUE).getString(0)
        SwingUtilities.invokeLater { search(query) }
    }

    companion object {
        private fun library() = System.getProperty("compose.application.resources.dir")?.let { File(it, "libMacChrome.dylib") }?.takeIf { it.exists() }

        /** "Reduce motion" in the system's accessibility settings. */
        fun wantsLessMotion(): Boolean {
            val symbols = SymbolLookup.libraryLookup((library() ?: return false).toPath(), Arena.global())
            return Linker.nativeLinker()
                .downcallHandle(symbols.findOrThrow("editotsu_less_motion"), FunctionDescriptor.of(JAVA_BOOLEAN))
                .invokeWithArguments() as Boolean
        }

        fun attach(
            title: String, items: List<Pair<String, String>>, sidebarWidth: Double, backX: Double,
            onSelect: (Int) -> Unit, onBack: () -> Unit, onSearch: (String) -> Unit,
        ): MacChrome? {
            val chrome = MacChrome(library() ?: return null)
            chrome.select = onSelect
            chrome.back = onBack
            chrome.search = onSearch
            return chrome.takeIf { it.attach(title, items, sidebarWidth, backX) }
        }
    }
}
