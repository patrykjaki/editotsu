package ani.dantotsu.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import ani.dantotsu.R
import ani.dantotsu.media.anime.WatchedEpisode
import ani.dantotsu.settings.saving.PrefManager
import java.awt.Component
import java.awt.Container
import java.awt.EventQueue
import java.awt.KeyboardFocusManager
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import javax.swing.Timer

/** What the sidebar says. The same order as in Program.cs. */
private enum class Word { READY, FAILED, CHOSEN, BACK, FOLD, TYPED, LEFT, TAKEN, SENT, LEAVE, KEY, MEDIA, MEDIA_PLACE, ARRANGED, ROW_MENU, ROW_ACT, UNWANTED }

/** What the sidebar is told. The same order as in Program.cs. */
private enum class Order { WIDTH, WIDE, NAMES, TABS, FOOTER, COUNT, SELECT, BACK, DARK, TINT, FOCUS, SEARCH, WORDS, SUGGEST, MEDIA, CALM, NOTICE, MODES, TRAY, ROW_MENU, PULL, CONTINUE, PROGRESS }

/**
 * WinUI's own sidebar and Windows' own title bar, where the app was started by Editotsu.exe (kmp/windows). That holds them and gives the
 * places of its functions as it starts Java. Exactly one of [ready] and [failed] is called, on the page's thread; the latter with true if
 * the window keeps a title bar of Windows that the app can't draw over.
 */
class WinFrame(private val state: AppState, private val window: ComposeWindow, private val ready: (WinFrame) -> Unit, private val failed: (Boolean) -> Unit) : Frame {
    private val tell = checkNotNull(call("tell", FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS)))
    private var wide = false
    private var marked = -1

    /** A press on a suggestion takes the keyboard from the field first. */
    private val leavesField = Timer(200) { state.stopSuggesting() }.apply { isRepeats = false }

    /** Takes the keyboard back to the page, to its end if true. */
    internal var leaves: (Boolean) -> Unit = {}

    init {
        val told = MethodHandles.lookup().bind(this, "told", MethodType.methodType(Void.TYPE, Int::class.java, Int::class.java, MemorySegment::class.java))
        val listener = Linker.nativeLinker().upcallStub(told, FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, ADDRESS), Arena.global())
        checkNotNull(call("open", FunctionDescriptor.ofVoid(JAVA_LONG, ADDRESS))).invokeWithArguments(window.windowHandle, listener)
    }

    private fun send(order: Order, number: Int = 0, text: String = "") {
        Arena.ofConfined().use { tell.invokeWithArguments(order.ordinal, number, it.allocateFrom(text, Charsets.UTF_16LE)) }
    }

    /** Called on the window's thread. */
    @Suppress("unused")
    private fun told(word: Int, number: Int, text: MemorySegment) {
        val words = text.reinterpret(Long.MAX_VALUE).getString(0, Charsets.UTF_16LE)
        EventQueue.invokeLater { hear(Word.entries[word], number, words) }
    }

    private fun hear(word: Word, number: Int, text: String) {
        when (word) {
            Word.READY -> {
                send(Order.NAMES, text = listOf(text(R.string.back), text(R.string.menu).replaceFirstChar(Char::uppercase), text(R.string.search), text(R.string.settings)).joinToString("\n"))
                val base = windowSystem
                windowSystem = object : WindowSystem by base {
                    override fun mediaSession(now: MediaNow?, controls: MediaControls?) = media(now, controls)
                    /** Not while the window is in front: its sidebar counts them already. */
                    override fun notify(id: String, title: String, body: String) {
                        if (!window.isActive) send(Order.NOTICE, text = listOf(id, title, body).joinToString("\n") { it.replace('\n', ' ') })
                    }
                }
                ready(this)
            }
            Word.FAILED -> failed(number != 0)
            Word.CHOSEN -> state.choose(number)
            Word.BACK -> state.back()
            Word.FOLD -> state.foldSidebar()
            // Asked with an empty field on the results, it would leave them.
            Word.TYPED -> { leavesField.stop(); if (number == 0 || text.isNotBlank() || state.tab != Tab.SEARCH) state.suggest(text) }
            Word.LEFT -> leavesField.restart()
            // Its place says something only about the list it was in.
            Word.TAKEN -> if (text == "$lists" && state.suggestions === offered) state.take(number)
            Word.SENT -> state.searchAnywhere(text)
            Word.LEAVE -> leaves(number != 0)
            Word.KEY -> press(number)
            Word.MEDIA -> controls?.press(number)
            Word.MEDIA_PLACE -> controls?.seekTo(number.toLong())
            Word.ARRANGED -> state.arrange(text.split(',').map { Tab.entries[it.toInt()] })
            Word.ROW_MENU -> {
                actions = state.tabActions(Tab.entries[number])
                send(Order.ROW_MENU, text = actions.joinToString("\n") { (name, symbol) -> "${symbols[symbol] ?: 0xE7C3}\t$name" })
            }
            Word.ROW_ACT -> actions.getOrNull(number)?.third?.invoke()
            Word.UNWANTED -> PrefManager.setCustomVal(UNWANTED, unwanted + text.split(','))
        }
    }

    /** One of the app's own keys, pressed while the sidebar had the keyboard: the page gets it as if it had been pressed there. */
    private fun press(key: Int) {
        val page = window.mostRecentFocusOwner ?: return
        val held = when (key) { KeyEvent.VK_ESCAPE, KeyEvent.VK_F5 -> 0; KeyEvent.VK_LEFT -> InputEvent.ALT_DOWN_MASK; else -> InputEvent.CTRL_DOWN_MASK }
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(page, KeyEvent(page, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), held, punctuation[key] ?: key, KeyEvent.CHAR_UNDEFINED))
    }

    /** What the menu of a row offers. */
    private var actions = emptyList<Triple<String, String, () -> Unit>>()

    private var controls: MediaControls? = null

    /**
     * Windows' media panel, the media keys and the buttons in the taskbar, with names for those. A jump needs no word of its own: the place
     * is told again right after it.
     */
    private fun media(now: MediaNow?, controls: MediaControls?) {
        this.controls = controls
        send(Order.MEDIA, text = now?.run {
            val names = listOf(R.string.player_cd_prev, R.string.theme_play, R.string.theme_pause, R.string.player_cd_next).map(::text)
            (listOf(playing, positionMs, durationMs, rate, canNext, canPrevious, title, subtitle, artwork.orEmpty()) + names).joinToString("\n") { "$it".replace('\n', ' ') }
        }.orEmpty())
    }

    /** The numbers are Windows' own, of SystemMediaTransportControlsButton. */
    private fun MediaControls.press(button: Int) = when (button) {
        0 -> play()
        1 -> pause()
        2 -> stop()
        4 -> seekBy(WatchedEpisode.seekSeconds * 1000L)
        5 -> seekBy(WatchedEpisode.seekSeconds * -1000L)
        6 -> next()
        7 -> previous()
        else -> {}
    }

    /** In pixels; 0 where there is none, as beside a video. */
    fun width(pixels: Int) = send(Order.WIDTH, pixels)

    /** Folded, there are only icons. [hasRoom] says whether the window is large enough for more. */
    fun fold(folded: Boolean, hasRoom: Boolean) {
        wide = hasRoom && !folded
        send(Order.WIDE, if (wide) 1 else if (hasRoom) 0 else -1)
    }

    /** Whether the sidebar and the window's buttons are for a dark page. */
    fun dark(dark: Boolean) = send(Order.DARK, if (dark) 1 else 0)

    /** Whether the app's settings want nothing to move. What Windows' own say, the sidebar knows by itself. */
    fun calm(calm: Boolean) = send(Order.CALM, if (calm) 1 else 0)

    /** Whether the rows can be pulled. */
    fun pulls(on: Boolean) = send(Order.PULL, if (on) 1 else 0)

    /** The keyboard goes to the sidebar, to its end if [backwards]. */
    fun focus(backwards: Boolean) = send(Order.FOCUS, if (backwards) 1 else 0)

    /** False while there is no search field. */
    fun search(): Boolean = (wide && !state.alone).also { if (it) focusSearch() }

    override fun focusSearch() = send(Order.SEARCH)

    override fun tabs(tabs: List<Tab>) {
        val rows = tabs.map { row(it.ordinal, it.icon, text(it.label)) }
        send(Order.TABS, Tab.SEARCH.ordinal, (listOf(row(Tab.SEARCH.ordinal, Icons.Search, text(R.string.search))) + rows).joinToString("\n"))
    }

    override fun account(account: Account?) {
        val rows = listOf(row(Frame.ACCOUNT, Icons.Person, account?.name ?: text(R.string.account_login), account?.picture), row(Frame.SETTINGS, Icons.Settings, text(R.string.settings)))
        send(Order.FOOTER, if (account != null) 1 else 0, "\n" + rows.joinToString("\n"))
    }

    override fun modes(incognito: Boolean, rescue: Boolean, offline: Boolean) = send(Order.MODES, (if (incognito) 1 else 0) + (if (offline) 2 else 0) + (if (rescue) 4 else 0))

    override fun trayLabels(incognito: String, rescue: String, offline: String, profile: String, signOut: String) =
        send(Order.TRAY, text = listOf(incognito, rescue, offline, profile, signOut).joinToString("\n"))

    private fun row(number: Int, icon: ImageVector, name: String, picture: String? = null) = "$number\t${glyph(icon)}\t$name\t${picture.orEmpty()}"

    override fun count(tab: Tab, number: Int) = send(Order.COUNT, tab.ordinal, "$number")

    /** What somebody took out of the menu of the taskbar's icon: Windows wants it to stay away. */
    private val unwanted get() = PrefManager.getCustomVal<Set<String>>(UNWANTED, emptySet())

    override fun continuing(row: HomeRow) {
        val ids = row.media.map { "${it.id}" }.toSet()
        // No longer watched, a title may come back some day.
        if (ids.isNotEmpty() && !ids.containsAll(unwanted)) PrefManager.setCustomVal(UNWANTED, unwanted intersect ids)
        val titles = row.media.filterNot { "${it.id}" in unwanted }.take(CONTINUED)
        send(Order.CONTINUE, text = if (titles.isEmpty()) "" else (listOf(row.heading) + titles.map { "$TITLE_LINK${it.id}\t${it.userPreferredName.replace(Regex("\\s+"), " ")}" }).joinToString("\n"))
    }

    /** In thousandths, and -1 for none. */
    override fun downloading(part: Float?) = send(Order.PROGRESS, part?.let { (it * 1000).toInt() } ?: -1)

    override fun update(selected: Int, canGoBack: Boolean) {
        marked = if (selected != -1) selected else if (state.inSettings) Frame.SETTINGS else Tab.SEARCH.ordinal
        send(Order.SELECT, marked)
        send(Order.BACK, if (canGoBack) 1 else 0)
    }

    /** The list the sidebar shows, and how many there were up to it. */
    private var offered = emptyList<Suggestion>()
    private var lists = 0

    override fun suggest(suggestions: List<Suggestion>) {
        offered = suggestions
        send(Order.SUGGEST, ++lists, suggestions.joinToString("\n") {
            val icon = if (it.searchedBefore) Icons.Time else Icons.Search
            listOf("${glyph(icon)}", it.label, it.about().orEmpty(), it.title?.cover.orEmpty()).joinToString("\t") { part -> part.replace(Regex("\\s+"), " ") }
        })
    }

    /** What stands in the search field. */
    fun words(words: String) = send(Order.WORDS, text = words)

    /** The page draws the button of its panel itself. */
    override fun panel(of: PanelOf?) {}

    /** [dark] follows what is on screen. */
    override fun appearance(mode: Int) {}

    override fun tint(colours: ColorScheme) {
        send(Order.TINT, colours.primary.toArgb(), if (colours.surface == Color.Black) "black" else "")
        // What shows for a moment where the sidebar was, until the page has drawn itself there. It would be white.
        paint(window.contentPane, java.awt.Color(colours.base.toArgb()))
    }

    private fun paint(part: Component, behind: java.awt.Color) {
        part.background = behind
        if (part is Container) part.components.forEach { paint(it, behind) }
    }

    companion object {
        /** Whether the program around Java has a sidebar to give. */
        val offered get() = System.getProperty("editotsu.frame.open") != null

        private const val UNWANTED = "taskbar_unwanted"

        /** As many as Windows shows, unless somebody told it otherwise. */
        private const val CONTINUED = 10

        /** Windows' numbers of these keys are not Java's. */
        private val punctuation = mapOf(188 to KeyEvent.VK_COMMA, 187 to KeyEvent.VK_EQUALS, 189 to KeyEvent.VK_MINUS, 219 to KeyEvent.VK_OPEN_BRACKET)

        /** What Windows has for Apple's names of icons. */
        private val symbols = mapOf("arrow.up" to 0xE74A, "arrow.down" to 0xE74B, "minus.circle" to 0xE738, "slider.horizontal.3" to 0xE70F)

        private fun call(name: String, takes: FunctionDescriptor) = System.getProperty("editotsu.frame.$name")?.toLong()
            ?.let { Linker.nativeLinker().downcallHandle(MemorySegment.ofAddress(it), takes) }
    }
}

/** The room the sidebar lies over, [width] wide. Going through the page with Tab, the keyboard comes from here to the sidebar and back. */
@Composable
fun RoomForSidebar(state: AppState, frame: WinFrame?, width: Dp) {
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    val hasRoom = window.containerSize.width >= with(density) { FLUENT_WIDE_FROM.toPx() }
    val pixels = with(density) { width.roundToPx() }
    LaunchedEffect(frame, hasRoom, state.foldedSidebar) { frame?.fold(state.foldedSidebar, hasRoom) }
    LaunchedEffect(frame, pixels) { frame?.width(pixels) }
    LaunchedEffect(frame, state.pullsSidebar) { frame?.pulls(state.pullsSidebar) }
    LaunchedEffect(frame, state.tab, state.query) { frame?.words(if (state.tab == Tab.SEARCH) state.query else "") }
    DisposableEffect(frame) { onDispose { frame?.width(0) } }
    val focus = LocalFocusManager.current
    val here = remember { FocusRequester() }
    // While it only passes through on its way back.
    val leaving = remember { booleanArrayOf(false) }
    SideEffect {
        frame?.leaves = { backwards ->
            leaving[0] = true
            here.requestFocus()
            focus.moveFocus(if (backwards) FocusDirection.Previous else FocusDirection.Next)
            leaving[0] = false
        }
    }
    Box(Modifier.width(width).fillMaxHeight().focusRequester(here).onFocusChanged { if (it.isFocused && !leaving[0]) frame?.focus(window.keyboardModifiers.isShiftPressed) }.focusable())
}
