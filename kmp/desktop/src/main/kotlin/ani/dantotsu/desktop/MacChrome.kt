package ani.dantotsu.desktop

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BOOLEAN
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import javax.swing.SwingUtilities
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.swing.Swing

/** The sidebar and back button that macOS draws (MacChrome.swift). Null where there is no such thing. */
class MacChrome private constructor(library: File) : Frame {
    private val linker = Linker.nativeLinker()
    private val symbols = SymbolLookup.libraryLookup(library.toPath(), Arena.global())
    private lateinit var select: (Int) -> Unit
    private lateinit var back: () -> Unit
    private lateinit var arranged: (List<Tab>) -> Unit
    private lateinit var search: (String) -> Unit
    private lateinit var submit: (String) -> Unit
    private lateinit var suggested: (Int) -> Unit
    private lateinit var swipe: (Float, Boolean) -> Unit
    private lateinit var pinch: (Float) -> Unit
    private var menu: List<() -> Unit> = emptyList()
    private val toggles = mutableMapOf<Any, Pair<Int, (Boolean) -> Unit>>()
    private var toggleCount = 0
    /** The page that came last is at the end, and its choice is the one shown. Pages overlap while one slides over the other. */
    private val choices = mutableListOf<TopChoice>()

    private val updateHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_chrome_update"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_BOOLEAN),
    )
    private val requestAlertsHandle by lazy {
        linker.downcallHandle(symbols.findOrThrow("editotsu_request_alerts"), FunctionDescriptor.of(JAVA_BOOLEAN))
    }

    private val fileSheet by lazy {
        linker.downcallHandle(symbols.findOrThrow("editotsu_file_sheet"), FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS, ADDRESS))
    }
    private val fileReply by lazy {
        val handler = MethodHandles.lookup().findVirtual(MacChrome::class.java, "filesChosen",
            MethodType.methodType(Void.TYPE, MemorySegment::class.java)).bindTo(this)
        linker.upcallStub(handler, FunctionDescriptor.ofVoid(ADDRESS), Arena.global())
    }
    private val pendingSheet = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.CompletableDeferred<List<File>>?>()

    private fun filesChosen(paths: MemorySegment) {
        val files = if (paths == MemorySegment.NULL) emptyList() else runCatching {
            val encoded = paths.reinterpret(Long.MAX_VALUE).getString(0)
            kotlinx.serialization.json.Json.decodeFromString<List<String>>(encoded).map(::File)
        }.getOrDefault(emptyList())
        pendingSheet.getAndSet(null)?.complete(files)
    }

    suspend fun choose(kind: Int, argument: String): List<File> {
        val result = kotlinx.coroutines.CompletableDeferred<List<File>>()
        if (!pendingSheet.compareAndSet(null, result)) return emptyList()
        try {
            Arena.ofConfined().use { fileSheet.invokeWithArguments(kind, it.allocateFrom(argument), fileReply) }
        } catch (failure: Throwable) {
            pendingSheet.compareAndSet(result, null)
            throw failure
        }
        return result.await()
    }

    fun requestAlerts(): Boolean = requestAlertsHandle.invokeWithArguments() as Boolean

    private val notifyHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_notify"), FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS),
    )
    private val mediaControlsHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_media_controls"), FunctionDescriptor.ofVoid(ADDRESS),
    )
    private val mediaSessionHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_media_session"),
        FunctionDescriptor.ofVoid(JAVA_BOOLEAN, ADDRESS, ADDRESS, JAVA_BOOLEAN, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_BOOLEAN, JAVA_BOOLEAN),
    )
    @Volatile private var currentMediaControls: MediaControls? = null
    private var mediaStubRegistered = false

    fun notify(id: String, title: String, body: String) {
        Arena.ofConfined().use { arena ->
            notifyHandle.invokeWithArguments(arena.allocateFrom(id), arena.allocateFrom(title), arena.allocateFrom(body))
        }
    }

    private val artHandle by lazy {
        linker.downcallHandle(symbols.findOrThrow("editotsu_media_picture"), FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT))
    }
    private var artKey: Pair<String, String?>? = null
    private var artJob: kotlinx.coroutines.Job? = null
    private val artScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Swing)

    private fun updateArtwork(now: MediaNow?) {
        val key = now?.let { it.id to it.artwork }
        if (key == artKey) return
        artKey = key
        artJob?.cancel()
        artHandle.invokeWithArguments(MemorySegment.NULL, 0)
        val address = now?.artwork?.takeIf { it.isNotBlank() } ?: return
        artJob = artScope.launch {
            val data = withContext(Dispatchers.IO) {
                val context = PlatformContext.INSTANCE
                val request = ImageRequest.Builder(context).data(address).size(512, 512)
                    .networkCachePolicy(CachePolicy.DISABLED).build()
                val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image
                image?.let { coverPng(it.toBitmap()) }
            } ?: return@launch
            if (key == artKey) Arena.ofConfined().use { arena ->
                val buffer = arena.allocate(data.size.toLong())
                buffer.copyFrom(MemorySegment.ofArray(data))
                artHandle.invokeWithArguments(buffer, data.size)
            }
        }
    }

    fun mediaSession(now: MediaNow?, controls: MediaControls?) {
        updateArtwork(now)
        currentMediaControls = controls
        if (!mediaStubRegistered && controls != null) {
            mediaStubRegistered = true
            val method = MethodHandles.lookup().findVirtual(MacChrome::class.java, "onMediaCommand", MethodType.methodType(Void.TYPE, Int::class.javaPrimitiveType, Long::class.javaPrimitiveType)).bindTo(this)
            val stub = linker.upcallStub(method, FunctionDescriptor.ofVoid(JAVA_INT, JAVA_LONG), Arena.global())
            mediaControlsHandle.invokeWithArguments(stub)
        }
        Arena.ofConfined().use { arena ->
            mediaSessionHandle.invokeWithArguments(
                now != null,
                arena.allocateFrom(now?.title.orEmpty()),
                arena.allocateFrom(now?.subtitle.orEmpty()),
                now?.playing == true,
                (now?.positionMs ?: 0L) / 1000.0,
                (now?.durationMs ?: 0L) / 1000.0,
                now?.rate ?: 1.0,
                now?.canNext == true,
                now?.canPrevious == true,
            )
        }
    }

    @Suppress("unused")
    private fun onMediaCommand(action: Int, value: Long) {
        val ctrl = currentMediaControls ?: return
        SwingUtilities.invokeLater {
            when (action) {
                1 -> ctrl.play()
                2 -> ctrl.pause()
                3 -> ctrl.playPause()
                4 -> ctrl.stop()
                5 -> ctrl.next()
                6 -> ctrl.previous()
                7 -> ctrl.seekTo(value)
            }
        }
    }

    /** Colours the icons and the text cursor like the app's theme, and the window behind the page. */
    override fun tint(colours: ColorScheme) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_tint"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT)).invokeWithArguments(colours.primary.toArgb(), colours.surface.toArgb())
    }

    /** While something under the mouse [holds] the swipe to the right for itself, it doesn't go back. */
    fun holdSwipe(holds: Boolean) {
        // A row of covers can let go after the player over it has taken hold.
        holding += if (holds) 1 else -1
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_hold_swipe"), FunctionDescriptor.ofVoid(JAVA_BOOLEAN)).invokeWithArguments(holding > 0)
    }

    private var holding = 0

    /** Whether two fingers are on the trackpad, over something that stops at a picture. */
    var fingers = false
        private set
    private val stops = mutableListOf<(Float) -> Unit>()

    /** While the mouse is over a row: [letGo] hears how fast it was going when the fingers left it, in points a second. */
    fun snaps(letGo: (Float) -> Unit) {
        stops += letGo
        told(true)
    }

    fun endSnaps(letGo: (Float) -> Unit) {
        stops -= letGo
        told(stops.isNotEmpty())
    }

    private fun told(snaps: Boolean) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_snaps"), FunctionDescriptor.ofVoid(JAVA_BOOLEAN)).invokeWithArguments(snaps)
    }

    /** Light, dark or as the system is, also for the menus: [Look.mode]. */
    override fun appearance(mode: Int) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_appearance"), FunctionDescriptor.ofVoid(JAVA_INT)).invokeWithArguments(mode)
    }

    override fun tabs(tabs: List<Tab>): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_items"), FunctionDescriptor.ofVoid(ADDRESS)).invokeWithArguments(it.allocateFrom(lines(tabs)))
    }

    private fun lines(tabs: List<Tab>) = tabs.joinToString("\n") { "${it.ordinal}\t${text(it.label)}\t${it.drawing}" }

    /** A number at the end of a row of the sidebar; none for 0. */
    override fun count(tab: Tab, number: Int) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_count"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT)).invokeWithArguments(tab.ordinal, number)
    }

    /** Who is shown at the bottom of the sidebar; nobody has an empty name. */
    override fun account(account: Account?): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_account"), FunctionDescriptor.ofVoid(ADDRESS, ADDRESS))
            .invokeWithArguments(it.allocateFrom(account?.name.orEmpty()), it.allocateFrom(account?.picture.orEmpty()))
    }

    override fun modes(incognito: Boolean, rescue: Boolean, offline: Boolean) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_modes"), FunctionDescriptor.ofVoid(JAVA_BOOLEAN, JAVA_BOOLEAN, JAVA_BOOLEAN))
            .invokeWithArguments(incognito, rescue, offline)
    }

    override fun trayLabels(incognito: String, rescue: String, offline: String, profile: String, signOut: String): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_tray_labels"), FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS))
            .invokeWithArguments(it.allocateFrom(incognito), it.allocateFrom(rescue), it.allocateFrom(offline), it.allocateFrom(profile), it.allocateFrom(signOut))
    }

    override fun closeTray() {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_close_tray"), FunctionDescriptor.ofVoid()).invokeWithArguments()
    }

    /** What is offered under the search field: words, a symbol, what the field shows once it is taken, and what stands at the end. */
    override fun suggest(suggestions: List<Suggestion>): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_suggest"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(it.allocateFrom(suggestions.map { item -> listOf(item.label, item.symbol, item.words, item.detail) }.joinToString("\n") { item -> item.joinToString("\t") { part -> part.replace(Regex("\\s+"), " ") } }))
    }

    /** The menu of a right click: words, the name of Apple's symbol and what it does. */
    fun menu(items: List<Triple<String, String, () -> Unit>>) = Arena.ofConfined().use {
        menu = items.map { item -> item.third }
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_menu"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(it.allocateFrom(items.joinToString("\n") { item -> "${item.first}\t${item.second}" }))
    }

    /** Shows a choice in the window's top bar for [owner], the page that is open. */
    fun choice(owner: Any, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
        val known = choices.indexOfFirst { it.owner === owner }
        val choice = TopChoice(owner, labels, selected, onPick)
        if (known >= 0) choices[known] = choice else choices += choice
        if (choices.last() === choice) show(labels, selected)
    }

    /** A page that leaves takes only its own choice along, not that of the page that came. */
    fun endChoice(owner: Any) {
        val shown = choices.lastOrNull()
        choices.removeAll { it.owner === owner }
        if (shown?.owner !== owner) return
        val next = choices.lastOrNull()
        show(next?.labels.orEmpty(), next?.selected ?: 0)
    }

    private class TopChoice(val owner: Any, val labels: List<String>, val selected: Int, val onPick: (Int) -> Unit)

    private fun show(labels: List<String>, selected: Int) = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_choice"), FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT))
            .invokeWithArguments(it.allocateFrom(labels.joinToString("\n")), selected)
    }

    /** The button at the right end that opens and closes the side panel, with one of Apple's symbols and what it is for; no symbol for a page without a panel. */
    override fun panel(of: PanelOf?): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_panel"), FunctionDescriptor.ofVoid(ADDRESS, ADDRESS)).invokeWithArguments(it.allocateFrom(of?.symbol.orEmpty()), it.allocateFrom(of?.let { shown -> text(shown.label) }.orEmpty()))
    }

    private val glasses = LinkedHashMap<Any, List<Float>>()

    /** Glass of the system below the page, for [owner]: its left and top, how wide and high, and its corners. None takes it away. */
    fun glass(owner: Any, place: List<Float>?) {
        if (glasses[owner] == place) return
        if (place == null) glasses -= owner else glasses[owner] = place
        Arena.ofConfined().use {
            linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_glass"), FunctionDescriptor.ofVoid(ADDRESS))
                .invokeWithArguments(it.allocateFrom(glasses.entries.joinToString("\n") { (who, at) -> "${System.identityHashCode(who)}\t${at.joinToString("\t")}" }))
        }
    }

    private val pictureHandle = linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_picture"), FunctionDescriptor.ofVoid(JAVA_INT, ADDRESS, JAVA_INT))
    private val picturePlaceHandle = linker.downcallHandle(
        symbols.findOrThrow("editotsu_chrome_picture_place"),
        FunctionDescriptor.ofVoid(JAVA_INT, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE),
    )

    /** A banner of the page for the glass, as a PNG. */
    fun pictureBelow(owner: Any, picture: ByteArray): Unit = Arena.ofConfined().use {
        pictureHandle.invokeWithArguments(System.identityHashCode(owner), it.allocateFrom(JAVA_BYTE, *picture), picture.size)
    }

    /** Where it is: left, top, width and height of the banner in the window, then the same of the picture within it. */
    fun pictureBelow(owner: Any, place: List<Float>) {
        picturePlaceHandle.invokeWithArguments(listOf(System.identityHashCode(owner)) + place.map { it.toDouble() })
    }

    fun noPictureBelow(owner: Any) {
        pictureHandle.invokeWithArguments(System.identityHashCode(owner), MemorySegment.NULL, 0)
    }

    /** What that glass shows, as a PNG. */
    fun glassGround(picture: ByteArray): Unit = Arena.ofConfined().use {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_glass_ground"), FunctionDescriptor.ofVoid(ADDRESS, JAVA_INT))
            .invokeWithArguments(it.allocateFrom(JAVA_BYTE, *picture), picture.size)
    }

    /** The player has the window for itself: the sidebar and the buttons over the page are gone meanwhile. */
    fun watching(on: Boolean) = switch("editotsu_chrome_watching", on)

    /** The window takes the shape of the video, [wide] times as wide as high, so that nothing is black around it. 0 gives it its old size back. */
    fun videoShape(wide: Double) {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_video_shape"), FunctionDescriptor.ofVoid(JAVA_DOUBLE)).invokeWithArguments(wide)
    }

    /** A small window in the corner, over those of all other apps, and back to what it was. */
    fun float(on: Boolean) = switch("editotsu_chrome_float", on)

    /** Close, minimize and zoom, which leave with the controls of the player. */
    fun windowButtons(shown: Boolean) = switch("editotsu_chrome_window_buttons", shown)

    /** The screen doesn't go dark. */
    fun keepAwake(on: Boolean) = switch("editotsu_keep_awake", on)

    private fun switch(name: String, on: Boolean) {
        linker.downcallHandle(symbols.findOrThrow(name), FunctionDescriptor.ofVoid(JAVA_BOOLEAN)).invokeWithArguments(on)
    }

    override fun focusSearch() {
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_focus_search"), FunctionDescriptor.ofVoid()).invokeWithArguments()
    }

    /** Puts the system's switch over the page, with its middle [x] and [y] from the window's top left corner. */
    fun toggle(owner: Any, x: Float, y: Float, on: Boolean, set: (Boolean) -> Unit) {
        val id = toggles[owner]?.first ?: ++toggleCount
        toggles[owner] = id to set
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_toggle"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_BOOLEAN))
            .invokeWithArguments(id, x.toDouble(), y.toDouble(), on)
    }

    fun turnToggle(owner: Any, on: Boolean) {
        val id = toggles[owner]?.first ?: return
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_toggle_turn"), FunctionDescriptor.ofVoid(JAVA_INT, JAVA_BOOLEAN)).invokeWithArguments(id, on)
    }

    fun takeToggle(owner: Any) {
        val id = toggles.remove(owner)?.first ?: return
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_toggle_take"), FunctionDescriptor.ofVoid(JAVA_INT)).invokeWithArguments(id)
    }

    /** [selected] is -1 while something is searched for. */
    override fun update(selected: Int, canGoBack: Boolean) {
        updateHandle.invokeWithArguments(selected, canGoBack)
    }

    /** False when this macOS is too old for the system's glass. */
    private fun attach(title: String, tabs: List<Tab>, sidebarWidth: Double, backX: Double): Boolean {
        val arena = Arena.global()
        val lookup = MethodHandles.lookup()
        val onSelect = lookup.bind(this, "selected", MethodType.methodType(Void.TYPE, Int::class.java))
        val onBack = lookup.bind(this, "wentBack", MethodType.methodType(Void.TYPE))
        val onSearch = lookup.bind(this, "searched", MethodType.methodType(Void.TYPE, MemorySegment::class.java))
        val onPick = lookup.bind(this, "picked", MethodType.methodType(Void.TYPE, Int::class.java))
        val onSwipe = lookup.bind(this, "swiped", MethodType.methodType(Void.TYPE, Double::class.java, Boolean::class.java))
        val onPinch = lookup.bind(this, "pinched", MethodType.methodType(Void.TYPE, Double::class.java))
        val onMenu = lookup.bind(this, "chosen", MethodType.methodType(Void.TYPE, Int::class.java))
        val onSubmit = lookup.bind(this, "submitted", MethodType.methodType(Void.TYPE, MemorySegment::class.java))
        val onSuggested = lookup.bind(this, "took", MethodType.methodType(Void.TYPE, Int::class.java))
        val attach = linker.downcallHandle(
            symbols.findOrThrow("editotsu_chrome_attach"),
            FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS),
        )
        val onPressure = lookup.bind(this, "firmPress", MethodType.methodType(Void.TYPE))
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_pressure"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(linker.upcallStub(onPressure, FunctionDescriptor.ofVoid(), arena))
        val onPull = lookup.bind(this, "pulled", MethodType.methodType(Void.TYPE, Int::class.java, Double::class.java, Double::class.java, Double::class.java, Double::class.java))
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_pull"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(linker.upcallStub(onPull, FunctionDescriptor.ofVoid(JAVA_INT, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE), arena))
        val onFingers = lookup.bind(this, "touched", MethodType.methodType(Void.TYPE, Boolean::class.java, Double::class.java))
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_fingers"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(linker.upcallStub(onFingers, FunctionDescriptor.ofVoid(JAVA_BOOLEAN, JAVA_DOUBLE), arena))
        val onArranged = lookup.bind(this, "moved", MethodType.methodType(Void.TYPE, MemorySegment::class.java))
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_arranged"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(linker.upcallStub(onArranged, FunctionDescriptor.ofVoid(ADDRESS), arena))
        val onToggled = lookup.bind(this, "toggled", MethodType.methodType(Void.TYPE, Int::class.java, Boolean::class.java))
        linker.downcallHandle(symbols.findOrThrow("editotsu_chrome_toggles"), FunctionDescriptor.ofVoid(ADDRESS))
            .invokeWithArguments(linker.upcallStub(onToggled, FunctionDescriptor.ofVoid(JAVA_INT, JAVA_BOOLEAN), arena))
        fun text(value: String): MemorySegment = arena.allocateFrom(value)
        return attach.invokeWithArguments(
            text(title), text(lines(tabs)), sidebarWidth, backX, USUAL_WIDTH, USUAL_HEIGHT, LEAST_SIZE,
            linker.upcallStub(onSelect, FunctionDescriptor.ofVoid(JAVA_INT), arena),
            linker.upcallStub(onBack, FunctionDescriptor.ofVoid(), arena),
            linker.upcallStub(onSearch, FunctionDescriptor.ofVoid(ADDRESS), arena),
            linker.upcallStub(onPick, FunctionDescriptor.ofVoid(JAVA_INT), arena),
            linker.upcallStub(onSwipe, FunctionDescriptor.ofVoid(JAVA_DOUBLE, JAVA_BOOLEAN), arena),
            linker.upcallStub(onPinch, FunctionDescriptor.ofVoid(JAVA_DOUBLE), arena),
            linker.upcallStub(onMenu, FunctionDescriptor.ofVoid(JAVA_INT), arena),
            linker.upcallStub(onSubmit, FunctionDescriptor.ofVoid(ADDRESS), arena),
            linker.upcallStub(onSuggested, FunctionDescriptor.ofVoid(JAVA_INT), arena),
        ) as Boolean
    }

    // Called on the system's main thread; the app's state belongs to Swing's.
    private fun selected(index: Int) = SwingUtilities.invokeLater { select(index) }
    private fun picked(index: Int) = SwingUtilities.invokeLater { choices.lastOrNull()?.onPick?.invoke(index) }
    private fun swiped(amount: Double, gone: Boolean) = SwingUtilities.invokeLater { swipe(amount.toFloat(), gone) }
    internal var onFirmPress: () -> Unit = {}
    private fun firmPress() = SwingUtilities.invokeLater { onFirmPress() }

    internal val pulls = mutableSetOf<(Int, Float, Float, Float, Float) -> Unit>()
    private fun pulled(phase: Int, x: Double, y: Double, dx: Double, dy: Double) = SwingUtilities.invokeLater {
        pulls.forEach { it(phase, x.toFloat(), y.toFloat(), dx.toFloat(), dy.toFloat()) }
    }
    private fun touched(down: Boolean, speed: Double) = SwingUtilities.invokeLater {
        fingers = down
        if (!down) stops.lastOrNull()?.invoke(speed.toFloat())
    }
    private fun pinched(by: Double) = SwingUtilities.invokeLater { pinch(by.toFloat()) }
    private fun chosen(index: Int) = SwingUtilities.invokeLater { menu.getOrNull(index)?.invoke() }
    private fun toggled(id: Int, on: Boolean) = SwingUtilities.invokeLater { toggles.values.find { it.first == id }?.second?.invoke(on) }
    private fun wentBack() = SwingUtilities.invokeLater { back() }
    private fun took(index: Int) = SwingUtilities.invokeLater { suggested(index) }
    private fun submitted(text: MemorySegment) {
        val query = text.reinterpret(Long.MAX_VALUE).getString(0)
        SwingUtilities.invokeLater { submit(query) }
    }
    private fun moved(ids: MemorySegment) {
        val tabs = ids.reinterpret(Long.MAX_VALUE).getString(0).split(",").mapNotNull { it.toIntOrNull()?.let(Tab.entries::getOrNull) }
        SwingUtilities.invokeLater { arranged(tabs) }
    }

    private fun searched(text: MemorySegment) {
        val query = text.reinterpret(Long.MAX_VALUE).getString(0)
        SwingUtilities.invokeLater { search(query) }
    }

    companion object {
        private fun library() = System.getProperty("compose.application.resources.dir")?.let { File(it, "libMacChrome.dylib") }?.takeIf { it.exists() }

        /** The accent colour from the system's settings; null where there is no such library. */
        fun systemColour(): Int? {
            val symbols = SymbolLookup.libraryLookup((library() ?: return null).toPath(), Arena.global())
            return Linker.nativeLinker().downcallHandle(symbols.findOrThrow("editotsu_accent"), FunctionDescriptor.of(JAVA_INT)).invokeWithArguments() as Int
        }

        private val displayReader by lazy {
            library()?.let { lib ->
                val symbols = SymbolLookup.libraryLookup(lib.toPath(), Arena.global())
                Linker.nativeLinker().downcallHandle(symbols.findOrThrow("editotsu_display_preferences"), FunctionDescriptor.of(JAVA_INT))
            }
        }

        fun displayPreferences() = (displayReader?.invokeWithArguments() as? Int) ?: 0
        /** Whether the system's clock counts to 24; null where there is no such library. */
        fun hoursTo24(): Boolean? {
            val symbols = SymbolLookup.libraryLookup((library() ?: return null).toPath(), Arena.global())
            return Linker.nativeLinker().downcallHandle(symbols.findOrThrow("editotsu_hours_to_24"), FunctionDescriptor.of(JAVA_BOOLEAN)).invokeWithArguments() as Boolean
        }

        /** macOS Keychain backed by libMacChrome.dylib; null outside the bundled Mac app. */
        fun keychain(): SecretStore? {
            val lib = library() ?: return null
            val symbols = SymbolLookup.libraryLookup(lib.toPath(), Arena.global())
            val linker = Linker.nativeLinker()
            val setHandle = linker.downcallHandle(symbols.findOrThrow("editotsu_keychain_set"), FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS))
            val getHandle = linker.downcallHandle(symbols.findOrThrow("editotsu_keychain_get"), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT))
            val deleteHandle = linker.downcallHandle(symbols.findOrThrow("editotsu_keychain_delete"), FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS))
            return object : SecretStore {
                override fun get(key: String): String? = Arena.ofConfined().use { arena ->
                    val cap = 16 * 1024
                    val buf = arena.allocate(cap.toLong())
                    val len = getHandle.invokeWithArguments(arena.allocateFrom(key), buf, cap) as Int
                    if (len <= 0) return null
                    val bytes = ByteArray(len)
                    MemorySegment.copy(buf, 0L, MemorySegment.ofArray(bytes), 0L, len.toLong())
                    bytes.decodeToString()
                }

                override fun set(key: String, value: String): Boolean = Arena.ofConfined().use { arena ->
                    setHandle.invokeWithArguments(arena.allocateFrom(key), arena.allocateFrom(value)) as Boolean
                }

                override fun delete(key: String) {
                    Arena.ofConfined().use { arena ->
                        deleteHandle.invokeWithArguments(arena.allocateFrom(key))
                    }
                }
            }
        }

        fun attach(
            title: String, tabs: List<Tab>, sidebarWidth: Double, backX: Double,
            onSelect: (Int) -> Unit, onArranged: (List<Tab>) -> Unit, onBack: () -> Unit, onSearch: (String) -> Unit,
            onSubmit: (String) -> Unit, onSuggested: (Int) -> Unit,
            onSwipe: (Float, Boolean) -> Unit, onPinch: (Float) -> Unit,
        ): MacChrome? {
            val chrome = MacChrome(library() ?: return null)
            chrome.select = onSelect
            chrome.back = onBack
            chrome.arranged = onArranged
            chrome.search = onSearch
            chrome.submit = onSubmit
            chrome.suggested = onSuggested
            chrome.swipe = onSwipe
            chrome.pinch = onPinch
            return chrome.takeIf { it.attach(title, tabs, sidebarWidth, backX) }
        }
    }
}
