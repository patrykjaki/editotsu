package ani.dantotsu.desktop.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Load
import ani.dantotsu.desktop.Opened
import ani.dantotsu.desktop.Picker
import ani.dantotsu.desktop.Pills
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.RowsHeading
import ani.dantotsu.desktop.SettingRows
import ani.dantotsu.desktop.Sheet
import ani.dantotsu.desktop.SheetTitle
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.player.Bar
import ani.dantotsu.desktop.player.Press
import ani.dantotsu.desktop.rememberSheet
import ani.dantotsu.desktop.text
import ani.dantotsu.desktop.windowSystem
import ani.dantotsu.media.novel.novelreader.ExtraNovelReaderPrefs
import ani.dantotsu.media.novel.novelreader.NovelLook
import ani.dantotsu.media.novel.novelreader.NovelTextTranslator
import ani.dantotsu.media.novel.novelreader.WordMeaning
import ani.dantotsu.settings.CurrentNovelReaderSettings
import ani.dantotsu.settings.CurrentNovelReaderSettings.Layouts
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row as Setting
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.screens.ReaderScreen
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** What the column beside a novel shows. */
enum class NovelSide(val label: Int) { CHAPTERS(R.string.chaps), LAYOUT(R.string.layout) }

/** What can be done with words of the text, asked for from its right-click menu. */
private class Asked(val words: String, val translate: Boolean)

@Composable
fun NovelReaderPage(state: AppState, reading: NovelReading, closes: Boolean = true, side: NovelSide? = null) {
    DisposableEffect(reading) { onDispose { if (closes && state.opened.none { it is Opened.Novel }) reading.close() } }
    val (paper, ink) = NovelLook.theme(reading.settings.currentThemeName).colours(reading.settings.useDarkTheme, reading.settings.useOledTheme)
    var asked by remember { mutableStateOf<Asked?>(null) }
    val actions = remember(reading) { WordActions({ asked = Asked(it, false) }, { asked = Asked(it, true) }, reading.voice?.let { { words -> reading.speakFrom(words) } }) }
    ReaderFrame(
        state, Color(paper), reading.settings.keepScreenOn, stays = reading.speaks || reading.textOf(reading.file) == null,
        // Pages have their number under them.
        hint = if (reading.isPaged) null else percent(reading), side, NovelSide.CHAPTERS,
        top = { open, toggle ->
            ReaderTop(state, reading.chapterName, listOfNotNull(reading.media.userPreferredName.takeIf { it != reading.chapterName }, reading.book.source).joinToString(" • ")) {
                Press(Icons.Scroll, R.string.auto_scroll, on = reading.scrolls) { reading.startScrolling(!reading.scrolls) }
                if (reading.voice != null) Press(Icons.Aloud, R.string.reader_tts, on = reading.spoken != null) { if (reading.spoken != null) reading.stopsSpeaking() else reading.speak() }
                Press(Icons.MangaList, R.string.chaps, on = open == NovelSide.CHAPTERS) { toggle(NovelSide.CHAPTERS) }
                Press(Icons.Font, R.string.reader_settings, on = open == NovelSide.LAYOUT) { toggle(NovelSide.LAYOUT) }
            }
        },
        bottom = { hold -> if (reading.spoken != null) AloudBar(reading) else NovelBar(reading, hold) },
        drawer = { shown, choose, close -> NovelDrawer(reading, shown, choose, close) },
    ) { touch -> NovelPages(reading, Color(ink), actions, touch) }
    asked?.let { one -> if (one.translate) Translation(one.words) { asked = null } else Meaning(one.words) { asked = null } }
}

private fun percent(reading: NovelReading) = text(R.string.percent_value, (reading.part * 100).roundToInt())

@Composable
private fun NovelBar(reading: NovelReading, hold: (Boolean) -> Unit) = Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Alignment.Center) {
    val pages = reading.pages(reading.file)?.size ?: 0
    Floating(Modifier.widthIn(max = 760.dp)) {
        Press(Icons.Previous, R.string.previous, enabled = reading.chapter > 0) { reading.chapter(-1) }
        if (reading.isPaged) {
            Count(reading.seen.let { if (it.first == it.last) "${it.first + 1}" else "${it.first + 1}-${it.last + 1}" })
            if (pages > 1) Bar(if (reading.ended) 1f else reading.page / (pages - 1f), Modifier.weight(1f), hold, MaterialTheme.colorScheme.primary, handle = true) { part ->
                val to = (part * (pages - 1)).roundToInt()
                if (to !in reading.seen) reading.showPage(to)
            } else Spacer(Modifier.weight(1f))
            Count("$pages")
        } else {
            Count(percent(reading))
            Bar(reading.part, Modifier.weight(1f), hold, MaterialTheme.colorScheme.primary, handle = true) { part -> reading.show((part * (reading.textOf(reading.file)?.length ?: 0)).toInt()) }
            Count(text(R.string.percent_value, 100))
        }
        Press(Icons.Next, R.string.next, enabled = reading.chapter < reading.book.chapters.lastIndex) { reading.chapter(1) }
    }
}

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** While it is read aloud: a sentence back, pause, a sentence on, how fast, and the end of it. */
@Composable
private fun AloudBar(reading: NovelReading) = Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Alignment.Center) {
    Floating {
        Press(Icons.Previous, R.string.previous) { reading.skip(-1) }
        Press(if (reading.speaks) Icons.Pause else Icons.PlayArrow, R.string.reader_tts_play_pause) { if (reading.speaks) reading.pausesSpeaking() else reading.speak() }
        Press(Icons.Next, R.string.next) { reading.skip(1) }
        Picker(SPEEDS.map { it.toString().removeSuffix(".0") + "x" }, SPEEDS.indexOf(reading.speed), Modifier.padding(horizontal = 6.dp), text(R.string.reader_tts_speed)) { reading.speed(SPEEDS[it]) }
        Press(Icons.Close, R.string.reader_tts_stop) { reading.stopsSpeaking() }
    }
}

@Composable
private fun NovelDrawer(reading: NovelReading, side: NovelSide, choose: (NovelSide) -> Unit, close: () -> Unit) = DrawerFrame(NovelSide.entries.map { it.label }, side.ordinal, { choose(NovelSide.entries[it]) }, close) {
    when (NovelSide.entries[it]) {
        NovelSide.CHAPTERS -> {
            val all = reading.book.chapters
            LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(maxOf(0, reading.chapter - 2)), PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                itemsIndexed(all) { index, chapter ->
                    PickRow(index == 0, index == all.lastIndex, index == reading.chapter, read = reading.book.read(chapter.file), { reading.open(chapter) }) { color ->
                        Column(Modifier.weight(1f).padding(start = 14.dp * chapter.depth)) {
                            Text(chapter.name, color = color, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            chapter.about?.let { Text(it, color = color.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
        NovelSide.LAYOUT -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            RowsHeading(text(R.string.theme))
            Papers(reading)
            RowsHeading(text(R.string.novel_font))
            Fonts(reading)
            MacVoices(reading)
            SettingRows(reading, { rows(reading) })
        }
    }
}

/** Every paper as it is, with its ink on it. */
@Composable
private fun Papers(reading: NovelReading) = Tiles(NovelLook.themes, 3, { it.name.equals(NovelLook.theme(reading.settings.currentThemeName).name, true) }, { one -> reading.change { it.currentThemeName = one.name } }, {
    Color(it.colours(reading.settings.useDarkTheme, reading.settings.useOledTheme).first)
}) { one ->
    val ink = Color(one.colours(reading.settings.useDarkTheme, reading.settings.useOledTheme).second)
    Text("Aa", color = ink, fontFamily = novelFont(reading.type.font), fontSize = 20.sp)
    Text(one.name, color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

/** Every font in itself. */
@Composable
private fun Fonts(reading: NovelReading) = Tiles(NovelLook.fonts, 3, { it == reading.type.font }, { reading.change(reading.type.copy(font = it)) }, { MaterialTheme.colorScheme.surfaceContainerHigh }) { name ->
    Text("Aa", color = MaterialTheme.colorScheme.onSurface, fontFamily = novelFont(name), fontSize = 20.sp)
    Text(name, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun <T> Tiles(all: List<T>, across: Int, on: (T) -> Boolean, choose: (T) -> Unit, back: @Composable (T) -> Color, content: @Composable (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    all.chunked(across).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { one ->
                val here = on(one)
                val shape = cardShape(if (here) 20.dp else 12.dp)
                Column(
                    Modifier.weight(1f).heightIn(min = 64.dp).clip(shape).background(back(one)).border(if (here) 2.5.dp else 1.dp, if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
                        .semantics { selected = here }.clickable(role = Role.RadioButton) { choose(one) }.padding(vertical = 8.dp),
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) { content(one) }
            }
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** For this title; the letters are the same for all. */
private fun rows(reading: NovelReading): List<Section> {
    fun on(name: Int, icon: Int, get: (CurrentNovelReaderSettings) -> Boolean, set: (CurrentNovelReaderSettings, Boolean) -> Unit) =
        Setting("novel $name", name, null, icon, Kind.Switch({ get(reading.settings) }, { _, to -> reading.change { set(it, to) } }))
    fun one(name: Int, icon: Int, options: List<Segment>, visible: Boolean = true, get: (CurrentNovelReaderSettings) -> Int, set: (CurrentNovelReaderSettings, Int) -> Unit) =
        Setting("novel $name", name, null, icon, Kind.Segmented(options, { get(reading.settings) }, { _, to -> reading.change { set(it, to) } }), visible = { visible })
    fun steps(name: Int, icon: Int, from: Float, to: Float, step: Float, words: (Float) -> String, visible: Boolean = true, get: () -> Float, set: (Float) -> Unit) =
        Setting("novel $name", name, null, icon, Kind.Stepper(from, to, step, get, { _, value -> set(value) }, { _, value -> words(value) }), visible = { visible })
    fun percent(value: Float) = text(R.string.percent_value, value.roundToInt())
    return listOf(
        Section(R.string.novel_font_size, listOf(
            steps(R.string.novel_font_size, R.drawable.ic_round_font_size_24, NovelLook.LEAST_SIZE.toFloat(), NovelLook.LARGEST_SIZE.toFloat(), NovelReading.STEP.toFloat(), ::percent, get = { reading.type.size.toFloat() }) { reading.change(reading.type.copy(size = it.roundToInt())) },
            steps(R.string.novel_line_height, R.drawable.ic_round_swipe_vertical_24, 0.8f, 3f, 0.1f, { String.format(Locale.ROOT, "%.1f", it) }, get = { reading.settings.lineHeight }) { value -> reading.change { it.lineHeight = value } },
            Setting("novel bold", R.string.novel_bold_text, null, R.drawable.format_bold_24, Kind.Switch({ reading.type.bold }, { _, to -> reading.change(reading.type.copy(bold = to)) })),
        )),
        Section(R.string.layout, listOf(
            one(R.string.layout, R.drawable.ic_round_view_column_24, ReaderScreen.novelLayouts, get = { it.layout.ordinal }) { to, value -> to.layout = Layouts.entries[value] },
            one(R.string.dual_page, R.drawable.ic_round_menu_book_24, ReaderScreen.dualPage, reading.isPaged, { it.dualPageMode.ordinal }) { to, value -> to.dualPageMode = DualPageModes.entries[value] },
            steps(R.string.auto_scroll_speed, R.drawable.ic_round_swipe_vertical_24, 0.5f, 10f, 0.5f, { String.format(Locale.ROOT, "%.1fx", it) }, !reading.isPaged, { reading.type.speed }) { reading.change(reading.type.copy(speed = it)) },
            steps(R.string.novel_side_margin, R.drawable.ic_round_space_bar_24, 0f, 0.3f, 0.01f, { percent(it * 100) }, get = { reading.settings.margin }) { value -> reading.change { it.margin = value } },
            steps(R.string.novel_max_inline_size, R.drawable.ic_round_space_bar_24, 200f, 4000f, 20f, { "${it.roundToInt()}" }, get = { reading.settings.maxInlineSize.toFloat() }) { value -> reading.change { it.maxInlineSize = value.roundToInt() } },
            steps(R.string.novel_max_block_size, R.drawable.ic_round_swipe_vertical_24, 200f, 4000f, 20f, { "${it.roundToInt()}" }, reading.isPaged, { reading.settings.maxBlockSize.toFloat() }) { value -> reading.change { it.maxBlockSize = value.roundToInt() } },
        )),
        Section(R.string.tab_display, listOf(
            on(R.string.use_dark_theme, R.drawable.ic_round_brightness_4_24, { it.useDarkTheme }) { to, value -> to.useDarkTheme = value },
            on(R.string.use_oled_theme, R.drawable.ic_round_brightness_4_24, { it.useOledTheme }) { to, value -> to.useOledTheme = value },
            on(R.string.keep_screen_on, R.drawable.ic_baseline_screen_lock_portrait_24, { it.keepScreenOn }) { to, value -> to.keepScreenOn = value },
        )),
    )
}

/** What an English dictionary says about the first of [words]. */
@Composable
private fun Meaning(words: String, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val colors = MaterialTheme.colorScheme
    val word = remember(words) { WordMeaning.word(words.trim().substringBefore(' ')) }
    var found by remember { mutableStateOf<Load<WordMeaning>>(Load.Loading) }
    LaunchedEffect(word) {
        found = try {
            Load.Done(withContext(Dispatchers.IO) { WordMeaning.read(Injekt.get<NetworkHelper>().client.newCall(GET(WordMeaning.address(word))).awaitSuccess().use { it.body.string() }) })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Load.Failed(text(R.string.novel_dictionary_nothing))
        }
    }
    Sheet(sheet, {}) {
        val done = (found as? Load.Done)?.value
        SheetTitle(word, done?.phonetic?.ifBlank { null })
        when (val now = found) {
            Load.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Working() }
            is Load.Failed -> Text(now.message, color = colors.onSurfaceVariant)
            is Load.Done -> SelectionContainer {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) {
                    now.value.parts.forEach { part ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(part.name.replaceFirstChar(Char::uppercase), color = colors.primary, style = MaterialTheme.typography.titleSmall)
                            part.definitions.forEachIndexed { index, one ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("${index + 1}", Modifier.width(16.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                    Column {
                                        Text(one.text, style = MaterialTheme.typography.bodyMedium)
                                        one.example?.let { Text("“$it”", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Translation(words: String, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val colors = MaterialTheme.colorScheme
    val languages = remember { NovelTextTranslator.languages.filterKeys { it != "none" }.toList() }
    var language by remember { mutableStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_TRANSLATE_LANG, "en").takeIf { kept -> languages.any { it.first == kept } } ?: "en") }
    var found by remember { mutableStateOf<Load<String>>(Load.Loading) }
    LaunchedEffect(language) {
        found = Load.Loading
        found = try {
            Load.Done(NovelTextTranslator.translate(words, language))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Load.Failed(text(R.string.novel_translate_failed))
        }
    }
    Sheet(sheet, {}) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(text(R.string.translate_sheet_title), style = MaterialTheme.typography.titleLarge)
            Picker(languages.map { it.second }, languages.indexOfFirst { it.first == language }, name = text(R.string.language)) {
                language = languages[it].first
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_TRANSLATE_LANG, language)
            }
        }
        SelectionContainer {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                Text(text(R.string.translate_original_text), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                Text(words, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text(text(R.string.translate_translation), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                when (val now = found) {
                    Load.Loading -> Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { Working(48.dp) }
                    is Load.Failed -> Text(now.message, color = colors.error)
                    is Load.Done -> Text(now.value, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.End) {
            Capsule(text(R.string.copy_translation), found is Load.Done) {
                (found as? Load.Done)?.value?.let { windowSystem.copy(it); snackString(text(R.string.copied_to_clipboard)) }
            }
        }
    }
}

/** The keys that novels listen to. True when one was meant for this one. */
fun NovelReading.key(event: KeyEvent, state: AppState): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || state.opened.lastOrNull() !is Opened.Novel) return false
    fun arrow(by: Int) = if (isPaged) step(by) else push(0.16f * by)
    when (event.key) {
        Key.Escape -> if (spoken != null) stopsSpeaking() else if (state.fullScreen) state.fullScreen = false else return false
        Key.F -> state.fullScreen = !state.fullScreen
        Key.DirectionLeft -> step(-1)
        Key.DirectionRight -> step(1)
        Key.DirectionUp -> arrow(-1)
        Key.DirectionDown -> arrow(1)
        Key.Spacebar -> if (spoken != null) { if (speaks) pausesSpeaking() else speak() } else step(if (event.isShiftPressed) -1 else 1)
        Key.PageDown -> step(1)
        Key.PageUp -> step(-1)
        Key.MoveHome -> show(0)
        Key.MoveEnd -> show(Int.MAX_VALUE)
        Key.N -> chapter(1)
        Key.P -> chapter(-1)
        Key.A -> startScrolling(!scrolls)
        Key.R -> if (spoken != null) stopsSpeaking() else speak()
        Key.Equals, Key.Plus, Key.NumPadAdd -> change(type.copy(size = type.size + NovelReading.STEP))
        Key.Minus, Key.NumPadSubtract -> change(type.copy(size = type.size - NovelReading.STEP))
        Key.Zero -> change(type.copy(size = 100))
        else -> return false
    }
    return true
}
