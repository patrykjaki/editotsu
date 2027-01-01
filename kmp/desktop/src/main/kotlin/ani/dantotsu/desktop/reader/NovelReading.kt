package ani.dantotsu.desktop.reader

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import ani.dantotsu.R
import ani.dantotsu.desktop.text
import ani.dantotsu.media.Media
import ani.dantotsu.media.novel.BookPart
import ani.dantotsu.media.novel.BookText
import ani.dantotsu.media.novel.NovelBook
import ani.dantotsu.media.novel.NovelRecord
import ani.dantotsu.media.novel.novelreader.ExtraNovelReaderPrefs
import ani.dantotsu.media.novel.novelreader.NovelLook
import ani.dantotsu.settings.CurrentNovelReaderSettings
import ani.dantotsu.settings.CurrentNovelReaderSettings.Layouts
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import java.text.BreakIterator
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

/** The letters of all novels; the phone keeps them for all titles too. */
data class NovelType(val size: Int, val font: String, val bold: Boolean, val speed: Float) {
    fun keep() {
        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, size)
        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, font)
        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, bold)
        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, speed)
    }

    companion object {
        fun kept() = NovelType(
            PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, 100), PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, "Default"),
            PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, false), PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, 3f),
        )
    }
}

/** A part of a page: [height] of part [part] of the text from [top] on, [space] under what stands over it. In pixels. */
class Slice(val part: Int, val top: Int, val height: Int, val space: Int)

/** One page. [from] is its first letter, counted through the whole file. */
class NovelPage(val slices: List<Slice>, val from: Int)

/** The pages from [first] on that are seen at once, one in each column. */
data class Spread(val file: Int, val first: Int)

/** Letters of one part of a file. */
data class Sentence(val file: Int, val part: Int, val from: Int, val to: Int)

/** The novel that is being read. Everything here is called from the window's own thread. */
class NovelReading(val media: Media, val book: NovelBook, private val scope: CoroutineScope, val voice: Voice? = Voice.system) {
    var settings by mutableStateOf(NovelRecord.settings(media.id))
        private set
    var type by mutableStateOf(NovelType.kept())
        private set
    val isPaged get() = settings.layout == Layouts.PAGED

    var file by mutableIntStateOf(0)
        private set

    /** The first letter on screen. It stays the same when the pages are made anew for another size. */
    var at by mutableIntStateOf(0)
        private set

    /** The end of the file is on screen. */
    var ended by mutableStateOf(false)
        private set

    private val texts = mutableStateMapOf<Int, BookText>()
    private val waiting = mutableStateMapOf<Int, Waiting>()
    private val pages = mutableStateMapOf<Int, List<NovelPage>>()
    private var columns by mutableIntStateOf(1)

    /** What is shown while pages are turned. */
    var spread by mutableStateOf<Spread?>(null)
        private set

    /** Somebody wants to see another place: who scrolls goes there when [turn] changes. */
    var turn by mutableIntStateOf(0)
        private set

    /** Parts of a screen to scroll by, and since when. */
    var push by mutableStateOf(0f to 0)
        private set
    var scrolls by mutableStateOf(false)

    /** Turns with its motion; the page sets this while it is there. */
    var flips: (Int) -> Unit = { by -> spread?.let { beside(it, by) }?.let(::to) }

    fun textOf(file: Int): BookText? = texts[file]
    fun state(file: Int): Waiting? = waiting[file]
    fun pages(file: Int): List<NovelPage>? = pages[file]

    /** The chapter one is in: the last that began. A file before all of them has none. */
    val chapter: Int by derivedStateOf {
        val places = texts[file]
        book.chapters.indexOfLast { one -> one.file < file || one.file == file && (one.place == null || places == null || (places.places[one.place]?.let { places.starts[it] } ?: 0) <= at) }
    }
    val chapterName get() = book.chapters.getOrNull(chapter)?.name ?: book.name

    /** How much of this file was read, from 0 to 1. */
    val part: Float get() = if (ended) 1f else texts[file]?.let { at.toFloat() / it.length.coerceAtLeast(1) } ?: 0f
    val page: Int get() = spread?.takeIf { it.file == file }?.first ?: 0
    val seen: IntRange get() = page..minOf(page + columns - 1, maxOf(page, (pages[file]?.size ?: 1) - 1))

    /** Begins where one was in [new], at its [place], at a letter, or at its end. */
    fun open(new: Int, place: String? = null, letter: Int? = null, atEnd: Boolean = false) {
        if (new !in 0..<book.files) return
        spread = null
        ended = false
        file = new
        at = letter ?: 0
        bring(new) { text ->
            if (file != new) return@bring
            val (key, name) = book.place(new)
            at = letter ?: if (atEnd) text.length - 1 else place?.let { text.places[it] }?.let { text.starts[minOf(it, text.parts.size)] } ?: if (place != null) 0
                else NovelRecord.place(key)?.takeIf { it.file == name && it.part < NovelRecord.READ }?.let { (it.part * text.length).roundToInt() } ?: 0
            turn++
            book.begun(new)
            place()
            around()
        }
    }

    fun open(chapter: NovelBook.Chapter) {
        stopsSpeaking()
        open(chapter.file, chapter.place.orEmpty())
    }

    fun retry() { waiting -= file; open(file) }

    private fun around() = listOf(file + 1, file - 1).filter { it in 0..<book.files && waiting[it] == null }.forEach { bring(it) {} }

    private fun bring(one: Int, done: (BookText) -> Unit) {
        texts[one]?.let { return done(it) }
        if (waiting[one] == Waiting.LOADING) { after[one] = done; return }
        waiting[one] = Waiting.LOADING
        after[one] = done
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { book.text(one) }
                texts[one] = text
                waiting -= one
                after.remove(one)?.invoke(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("novel: ${e::class.simpleName}")
                waiting[one] = Waiting.FAILED
            }
            // What lies far away is brought again when somebody goes there.
            texts.keys.filter { it !in file - 1..file + 1 }.forEach { texts -= it; pages -= it }
        }
    }
    private val after = HashMap<Int, (BookText) -> Unit>()

    /** [new] are the pages of a file in the room there is now. */
    fun lay(of: Int, new: List<NovelPage>, columns: Int) {
        this.columns = columns
        pages[of] = new
        if (of == file) place()
    }

    /** Pages for another room are on their way. */
    fun lift(columns: Int) { this.columns = columns; pages.clear() }

    /** The page with the letter one was at. */
    private fun place() {
        val all = pages[file]?.takeIf { it.isNotEmpty() } ?: return
        val one = all.indexOfLast { it.from <= at }.coerceAtLeast(0)
        spread = Spread(file, one - one % columns)
        ended = one - one % columns + columns >= all.size
        keep()
    }

    /** What lies [by] (1 or -1) beside [one], as far as it is there. */
    fun beside(one: Spread, by: Int): Spread? {
        val all = pages[one.file]?.size ?: return null
        val to = one.first + by * columns
        if (to in 0..<all) return Spread(one.file, to)
        val other = pages[one.file + by]?.size ?: return null
        return Spread(one.file + by, if (by > 0) 0 else (other - 1) / columns * columns)
    }

    fun to(one: Spread) {
        val all = pages[one.file] ?: return
        spread = one
        arrive(one.file, all.getOrNull(one.first)?.from ?: 0, one.first + columns >= all.size)
    }

    /** One sees the letter [letter] of [of] first now. */
    fun arrive(of: Int, letter: Int, end: Boolean) {
        val other = of != file
        file = of
        at = letter
        ended = end
        if (other) { book.begun(of); around() }
        keep()
    }

    private fun keep() {
        val (key, name) = book.place(file)
        NovelRecord.keep(key, NovelRecord.Place(name, part.toDouble()), (file + part) / book.files.toDouble())
    }

    /** Shows a letter of this file. */
    fun show(letter: Int) {
        at = letter.coerceIn(0, maxOf(0, (texts[file]?.length ?: 1) - 1))
        ended = false
        turn++
        place()
        keep()
    }

    fun showPage(page: Int) { to(Spread(file, page - page % columns)) }

    /** The file before or after this one. */
    fun turn(by: Int, atEnd: Boolean = false) {
        if (file + by !in 0..<book.files) return snackString(text(if (by > 0) R.string.next_chapter_not_found else R.string.first_chapter))
        open(file + by, if (atEnd) null else "", atEnd = atEnd)
    }

    /** To the next chapter, or the one before. */
    fun chapter(by: Int) {
        val to = book.chapters.getOrNull(chapter + by) ?: return snackString(text(if (by > 0) R.string.next_chapter_not_found else R.string.first_chapter))
        open(to)
    }

    /** One page or one screen further. */
    fun step(by: Int) {
        if (!isPaged) { if (by > 0 && ended) turn(1) else push = 0.9f * by to push.second + 1; return }
        val now = spread ?: return
        if (beside(now, by) != null) flips(by) else turn(by, atEnd = by < 0)
    }

    fun push(part: Float) { push = part to push.second + 1 }

    /** Two fingers make the letters larger, in the steps that the settings have. */
    fun pinch(factor: Float) {
        pinched *= factor
        if (pinched > 1.06f) { pinched = 1f; change(type.copy(size = type.size + STEP)) } else if (pinched < 0.94f) { pinched = 1f; change(type.copy(size = type.size - STEP)) }
    }
    private var pinched = 1f

    fun change(how: (CurrentNovelReaderSettings) -> Unit) {
        val new = settings.copy().also(how)
        if (new == settings) return
        settings = new
        NovelRecord.keep(media.id, new)
        if (new.layout == Layouts.PAGED) scrolls = false
        turn++
    }

    fun change(new: NovelType) {
        val fit = new.copy(size = new.size.coerceIn(NovelLook.LEAST_SIZE, NovelLook.LARGEST_SIZE))
        if (fit == type) return
        type = fit
        fit.keep()
        turn++
    }

    /** Only a strip can move by itself. */
    fun startScrolling(on: Boolean) {
        if (on) { stopsSpeaking(); change { it.layout = Layouts.SCROLLED } }
        scrolls = on
    }

    // Read aloud.

    /** What is said, or was said last before it was paused. */
    var spoken by mutableStateOf<Sentence?>(null)
        private set
    var speaks by mutableStateOf(false)
        private set
    var speed by mutableStateOf(1f)
        private set
    private var speech: Job? = null

    /** From [letter] of this file on, or where it was paused, or from the first letter on screen. */
    fun speak(letter: Int? = null) {
        val voice = voice ?: return
        scrolls = false
        speech?.cancel()
        speaks = true
        var next = spoken?.takeIf { letter == null } ?: sentence(file, letter ?: at)
        speech = scope.launch {
            while (true) {
                val one = next ?: run {
                    // On to the next file, once its text is there.
                    if (file + 1 !in 0..<book.files) return@launch stopsSpeaking()
                    turn(1)
                    val waits = file
                    while (texts[waits] == null) { if (waiting[waits] == Waiting.FAILED || file != waits) return@launch stopsSpeaking(); delay(100) }
                    sentence(waits, 0) ?: return@launch stopsSpeaking()
                }
                spoken = one
                follow(one)
                val words = (texts[one.file]?.parts?.getOrNull(one.part) as? BookPart.Words)?.text?.substring(one.from, one.to) ?: return@launch stopsSpeaking()
                try {
                    voice.say(words, speed)
                } catch (e: java.io.IOException) {
                    Logger.log("voice: ${e::class.simpleName}")
                    return@launch stopsSpeaking()
                }
                next = after(one)
            }
        }
    }

    /** From where [words] stand on screen, or after that. */
    fun speakFrom(words: String) {
        val text = texts[file] ?: return
        val line = words.lineSequence().first().trim()
        val at = text.parts.withIndex().firstNotNullOfOrNull { (index, part) ->
            (part as? BookPart.Words)?.text?.indexOf(line)?.takeIf { it >= 0 && text.starts[index] + part.text.length > at }?.let { text.starts[index] + it }
        }
        speak(at ?: this.at)
    }

    fun pausesSpeaking() { speech?.cancel(); speaks = false }
    fun stopsSpeaking() { speech?.cancel(); speaks = false; spoken = null }

    fun speed(new: Float) { speed = new; if (speaks) speak() }

    /** One sentence on or back. */
    fun skip(by: Int) {
        val now = spoken ?: return
        spoken = (if (by > 0) after(now) else before(now)) ?: return
        if (speaks) speak() else follow(checkNotNull(spoken))
    }

    private fun follow(one: Sentence) {
        val text = texts[one.file] ?: return
        val from = text.starts[one.part] + one.from
        if (one.file != file) return
        if (isPaged) {
            val end = pages[file]?.getOrNull(page + columns)?.from ?: text.length
            if (from < at || from >= end) show(from)
        } else if (from !in onScreen) show(from)
    }

    /** The letters that a strip shows. */
    var onScreen: IntRange = IntRange.EMPTY

    private fun sentences(file: Int, part: Int): List<Sentence> {
        val words = (texts[file]?.parts?.getOrNull(part) as? BookPart.Words)?.text ?: return emptyList()
        val breaks = BreakIterator.getSentenceInstance().apply { setText(words) }
        return generateSequence(breaks.first()) { breaks.next().takeIf { it != BreakIterator.DONE } }.zipWithNext { from, to -> Sentence(file, part, from, from + words.substring(from, to).trimEnd().length) }
            .filter { one -> (one.from..<one.to).any { words[it].isLetterOrDigit() } }.toList()
    }

    private fun sentence(file: Int, letter: Int): Sentence? {
        val text = texts[file] ?: return null
        val first = text.partAt(letter)
        return sentences(file, first).find { text.starts[first] + it.to > letter } ?: (first + 1..<text.parts.size).firstNotNullOfOrNull { sentences(file, it).firstOrNull() }
    }

    private fun after(one: Sentence): Sentence? = sentences(one.file, one.part).find { it.from > one.from }
        ?: (one.part + 1..<(texts[one.file]?.parts?.size ?: 0)).firstNotNullOfOrNull { sentences(one.file, it).firstOrNull() }

    private fun before(one: Sentence): Sentence? = sentences(one.file, one.part).findLast { it.from < one.from }
        ?: (one.part - 1 downTo 0).firstNotNullOfOrNull { sentences(one.file, it).lastOrNull() }

    // Pictures in the text.
    private val drawn = mutableStateMapOf<Pair<Int, String>, ImageBitmap>()
    private val asked = HashSet<Pair<Int, String>>()

    /** The picture once it is there; asking brings it. */
    fun picture(file: Int, address: String): ImageBitmap? {
        val key = file to address
        if (asked.add(key)) scope.launch {
            val picture = withContext(Dispatchers.IO) { runCatching { book.picture(file, address)?.let { Image.makeFromEncoded(it).toComposeImageBitmap() } } }.getOrNull()
            if (picture != null) drawn[key] = picture
        }
        return drawn[key]
    }

    /** A link in the text. Returns an address when it leads out of the book. */
    fun follow(link: String): String? {
        val (to, place) = book.target(file, link) ?: return book.web(link)
        stopsSpeaking()
        open(to, place.orEmpty())
        return null
    }

    fun close() {
        stopsSpeaking()
        runCatching { book.close() }
    }

    companion object {
        const val STEP = 5
    }
}
