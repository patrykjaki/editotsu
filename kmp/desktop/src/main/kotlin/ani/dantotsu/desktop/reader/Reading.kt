package ani.dantotsu.desktop.reader

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import ani.dantotsu.R
import ani.dantotsu.desktop.text
import ani.dantotsu.media.Media
import ani.dantotsu.media.manga.MangaChapter
import ani.dantotsu.media.manga.ReadTitle
import ani.dantotsu.media.manga.ReadingRecord
import ani.dantotsu.media.manga.mangareader.ChapterProgressSync
import ani.dantotsu.media.manga.mangareader.isForwardChapterTransition
import ani.dantotsu.media.manga.mangareader.isReversedReadingDirection
import ani.dantotsu.media.manga.mangareader.nextChapterIndex
import ani.dantotsu.media.manga.mangareader.previousChapterIndex
import ani.dantotsu.parsers.MangaImage
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import ani.dantotsu.settings.CurrentReaderSettings.Layouts
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What is shown at once. */
sealed interface Leaf {
    /** One page or two of [chapter], counted from 0. [second] is the later one, wherever it lies. */
    data class Pages(val chapter: MangaChapter, val first: Int, val second: Int? = null) : Leaf {
        val last get() = second ?: first
    }

    /** What stands between two chapters. Without one of them it is the beginning or the end of all. */
    data class Turn(val from: MangaChapter?, val to: MangaChapter?) : Leaf
}

enum class Waiting { LOADING, FAILED }

/** Chapters before the one that is read and after it, which stay open. */
private const val CHAPTERS_KEPT = 2

/** So few pages before the end of what is open, the next chapter is brought. */
private const val SCROLL_AHEAD = 5
private const val SHIFTED = "desktop_shifted_pages"

/** The manga that is being read. Everything here is called from the window's own thread. */
class Reading(val media: Media, val titles: ReadTitle, private val scope: CoroutineScope, private val saved: List<MangaChapter>? = null, private val progressSent: () -> Unit) {
    private val record = ReadingRecord(media)
    private val order = mutableStateListOf<MangaChapter>()
    val chapters: List<MangaChapter> get() = order

    var settings by mutableStateOf(record.settings())
        private set

    /** A page alone at the beginning puts the two halves of wide drawings beside each other again. */
    var shifted by mutableStateOf(PrefManager.getCustomVal("${SHIFTED}_${media.id}", false))
        private set

    /** Whether the window has room for two pages. The page tells. */
    var roomy by mutableStateOf(true)
        private set

    fun room(two: Boolean) {
        if (two == roomy) return
        roomy = two
        if (leaf != null && settings.dualPageMode == DualPageModes.Automatic) show(page)
    }

    lateinit var chapter: MangaChapter
        private set
    private var chapterNow by mutableStateOf<MangaChapter?>(null)

    /** The page that is read, counted from 0. */
    var page by mutableIntStateOf(0)
        private set

    /** What a reader that turns pages shows. */
    var leaf by mutableStateOf<Leaf?>(null)
        private set

    /** The chapters whose pages can be scrolled through without a break. */
    private val open = mutableStateListOf<MangaChapter>()
    private val waiting = mutableStateMapOf<MangaChapter, Waiting>()

    /** Whether the progress may be sent, for the chapter that was just read. */
    var asks by mutableStateOf<MangaChapter?>(null)
        private set

    /** Somebody wants to leave without having answered. */
    var insists by mutableStateOf(false)
        private set
    private val told = HashSet<String>()

    /** A place somebody wants to see: the one who scrolls goes there when [turn] changes. */
    data class Jump(val to: Leaf.Pages, val turn: Int)
    var jump by mutableStateOf<Jump?>(null)
        private set

    /** Parts of a screen to scroll by, and since when. */
    var push by mutableStateOf(0f to 0)
        private set

    val zoom = Zoom()
    var scrolls by mutableStateOf(false)
    val pictures = PagePictures(scope) { image ->
        if (saved != null) java.io.File(image.url.url).readBytes().takeIf(::isPicture)
        else titles.loadPage(image) { it.takeIf(::isPicture) }
     }

    val isPaged get() = settings.layout == Layouts.PAGED
    val isReversed get() = isReversedReadingDirection(settings.direction)
    val isVertical get() = settings.direction == Directions.TOP_TO_BOTTOM || settings.direction == Directions.BOTTOM_TO_TOP
    val isDouble get() = when (settings.dualPageMode) { DualPageModes.No -> false; DualPageModes.Automatic -> roomy; DualPageModes.Force -> true }

    /** Two pages lie as in the book: the earlier one is at the right, unless one reads to the right. */
    val firstIsRight get() = settings.direction != Directions.LEFT_TO_RIGHT

    /** The pages that are read at once. */
    val shown: IntRange get() = (leaf as? Leaf.Pages)?.takeIf { isPaged && it.chapter === chapterNow }?.let { it.first..it.last } ?: page..page
    val pages get() = chapterNow?.images()?.size ?: 0
    fun state(chapter: MangaChapter): Waiting? = waiting[chapter]
    fun isOpen(chapter: MangaChapter) = chapter.images().isNotEmpty() && waiting[chapter] == null

    /** The leaves of a chapter. A drawing over two pages that came as one picture has a leaf for itself. */
    fun leaves(chapter: MangaChapter): List<Leaf.Pages> {
        val images = chapter.images()
        if (!isDouble) return images.indices.map { Leaf.Pages(chapter, it) }
        fun wide(at: Int) = images.getOrNull(at)?.let { pictures.of(it).size }?.let { it.width > it.height } == true
        return buildList {
            var at = 0
            while (at < images.size) {
                val alone = wide(at) || at == images.lastIndex || wide(at + 1) || (at == 0 && shifted)
                add(Leaf.Pages(chapter, at, if (alone) null else at + 1))
                at += if (alone) 1 else 2
            }
        }
    }

    /** Everything that can be scrolled through, with what stands between the chapters. */
    val strip: List<Leaf> by derivedStateOf {
        buildList {
            val first = open.firstOrNull() ?: return@buildList
            neighbour(first, -1)?.let { add(Leaf.Turn(it, first)) }
            open.forEach { one ->
                addAll(leaves(one))
                add(Leaf.Turn(one, neighbour(one, 1)))
            }
        }
    }

    fun neighbour(of: MangaChapter, by: Int): MangaChapter? {
        val at = order.indexOfFirst { it === of }
        return (if (by > 0) nextChapterIndex(at, order.size) else previousChapterIndex(at, order.size))?.let(order::get)
    }

    /** Begins with [new], on the page where one was. Without pages, one stays where one is. */
    fun open(new: MangaChapter, atEnd: Boolean = false) {
        if (order.none { it === new }) { order.clear(); order.addAll(saved ?: titles.order(new)) }
        if (chapterNow == null) { chapter = new; chapterNow = new }
        leaf = null
        bring(new) {
            val pages = new.images().size
            val at = if (atEnd) pages - 1 else record.startAt(new, pages) - 1
            val near = open.indexOfFirst { it === new } >= 0
            if (!near) { open.clear(); open.add(new) }
            zoom.reset()
            arrive(new, at)
            show(at)
        }
    }

    /** From one of the lists: the chapter one was in counts as read if one was at its end. */
    fun choose(new: MangaChapter) {
        if (new === chapter) return
        if (isAtEnd) read(chapter)
        open(new)
    }

    /** The chapter before ([by] -1) or after this one. */
    fun turn(by: Int) {
        val to = neighbour(chapter, by) ?: return snackString(text(if (by > 0) R.string.next_chapter_not_found else R.string.first_chapter))
        choose(to)
    }

    private val isAtEnd get() = pages > 0 && pages - (page + 1) <= 1

    private fun bring(one: MangaChapter, done: () -> Unit) {
        if (one.images().isNotEmpty()) { waiting -= one; return done() }
        if (waiting[one] == Waiting.LOADING) return
        waiting[one] = Waiting.LOADING
        scope.launch {
            val there = try { titles.loadPages(one) } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            if (there) { waiting -= one; done() } else waiting[one] = Waiting.FAILED
        }
    }

    fun retry(one: MangaChapter) {
        waiting -= one
        if (one === chapter && open.none { it === one }) open(one) else extend(one)
    }

    /** One more chapter can be scrolled to. */
    private fun extend(one: MangaChapter) = bring(one) {
        if (isPaged) {
            // Who waited between the chapters goes on.
            val at = leaf
            if (at is Leaf.Turn && !settings.alwaysShowChapterTransition) { if (at.to === one && at.from === chapter) to(leaves(one).first()) else if (at.from === one && at.to === chapter) to(leaves(one).last()) }
            return@bring
        }
        Snapshot.withMutableSnapshot {
            val here = open.indexOfFirst { it === chapter }
            if (here < 0 || open.any { it === one }) return@withMutableSnapshot
            if (neighbour(open.last(), 1) === one) open.add(one) else if (neighbour(open.first(), -1) === one) open.add(0, one)
            while (open.size > CHAPTERS_KEPT * 2 + 1) if (open.indexOfFirst { it === chapter } > CHAPTERS_KEPT) open.removeAt(0) else open.removeAt(open.lastIndex)
        }
        pictures.keepOnly(open.flatMap { it.images() })
    }

    /** One sees [at] of [new] now. Called while scrolling, and after turning a page. */
    fun arrive(new: MangaChapter, at: Int, last: Int = leaves(new).find { at in it.first..it.last }?.last ?: at) {
        val old = chapterNow
        val other = old !== new
        if (begun === new && at == page && last == lastSeen) return
        lastSeen = last
        if (other || begun !== new) {
            if (old != null && other && begun === old && isForwardChapterTransition(order.indexOf(old), order.indexOf(new))) {
                record.keep(old, old.images().size, old.images().size)
                read(old)
            }
            chapter = new
            chapterNow = new
            begun = new
            record.begin(new)
        }
        page = at
        val count = new.images().size
        record.keep(new, if (last == count - 1) count else at + 1, count)
        if (last == count - 1) read(new)
        soon(new, at)
    }

    private var begun: MangaChapter? = null
    private var lastSeen = -1

    /** What comes next is there before one gets to it. */
    private fun soon(now: MangaChapter, at: Int) {
        val images = now.images()
        val ahead = settings.preloadAmount.coerceIn(1, 10) * if (isDouble) 2 else 1
        val next = neighbour(now, 1)
        val onwards = images.drop(at) + next?.images().orEmpty()
        pictures.want(onwards.take(ahead + 2) + images.take(at).takeLast(2).reversed())
        val left = images.lastIndex - at
        if (isPaged) { if (left <= ahead) next?.let { one -> if (waiting[one] == null && one.images().isEmpty()) bring(one) { extend(one); soon(chapter, page) } } }
        else {
            if (left <= SCROLL_AHEAD) neighbour(open.lastOrNull() ?: now, 1)?.let { if (waiting[it] == null && open.lastOrNull() === now) extend(it) }
            if (at <= SCROLL_AHEAD) neighbour(open.firstOrNull() ?: now, -1)?.let { if (waiting[it] == null && open.firstOrNull() === now) extend(it) }
        }
    }

    /** What lies [by] (1 or -1) beside [one], or nothing at the ends. */
    fun beside(one: Leaf, by: Int): Leaf? = when (one) {
        is Leaf.Pages -> {
            val all = leaves(one.chapter)
            val at = all.indexOfFirst { one.first in it.first..it.last }
            all.getOrNull(at + by) ?: neighbour(one.chapter, by).let { other ->
                if (other == null) Leaf.Turn(one.chapter, null).takeIf { by > 0 }
                else if (isOpen(other) && !settings.alwaysShowChapterTransition) leaves(other).let { if (by > 0) it.first() else it.last() }
                else if (by > 0) Leaf.Turn(one.chapter, other) else Leaf.Turn(other, one.chapter)
            }
        }
        is Leaf.Turn -> (if (by > 0) one.to else one.from)?.takeIf(::isOpen)?.let { leaves(it) }?.let { if (by > 0) it.firstOrNull() else it.lastOrNull() }
    }

    /** Turned to [one]. */
    fun to(one: Leaf) {
        leaf = one
        when (one) {
            is Leaf.Pages -> arrive(one.chapter, one.first, one.last)
            is Leaf.Turn -> listOfNotNull(one.to, one.from).find { !isOpen(it) && waiting[it] == null }?.let(::extend)
        }
    }

    private var turns = 0

    /** Shows a page of this chapter. */
    fun show(at: Int) {
        val one = leaves(chapter).let { all -> all.find { at in it.first..it.last } ?: all.lastOrNull() } ?: return
        if (isPaged) to(one) else { leaf = one; jump = Jump(one, ++turns) }
    }

    fun push(part: Float) { push = part to push.second + 1 }

    /** The page before or after, in every layout. */
    fun step(by: Int) {
        if (isPaged) return flips(by)
        val at = strip.indexOfFirst { it is Leaf.Pages && it.chapter === chapter && page in it.first..it.last }
        val to = generateSequence(at + by) { it + by }.takeWhile { it in strip.indices }.map { strip[it] }.filterIsInstance<Leaf.Pages>().firstOrNull() ?: return
        jump = Jump(to, ++turns)
    }

    /** Turns a page with its motion; the page sets this while it is there. */
    var flips: (Int) -> Unit = { by -> leaf?.let { beside(it, by) }?.let(::to) }

    fun change(how: (CurrentReaderSettings) -> Unit) {
        val new = settings.copy().also(how)
        if (new == settings) return
        val other = new.layout != settings.layout || new.direction != settings.direction
        settings = new
        record.keep(new)
        pictures.crop(new.cropBorderThreshold.takeIf { new.cropBorders })
        if (other) { zoom.reset(); if (new.layout == Layouts.PAGED) scrolls = false }
        if (chapterNow != null && isOpen(chapter)) { if (open.none { it === chapter }) { open.clear(); open.add(chapter) }; show(page); soon(chapter, page) }
    }

    fun shift() {
        shifted = !shifted
        PrefManager.setCustomVal("${SHIFTED}_${media.id}", shifted)
        show(page)
    }

    private fun read(one: MangaChapter) {
        if (saved != null || one.number in told) return
        when (record.sync()) {
            ChapterProgressSync.NONE -> Unit
            ChapterProgressSync.ASK -> asks = one
            ChapterProgressSync.UPDATE -> tell(one)
        }
    }

    private fun tell(one: MangaChapter, begun: Boolean = false) {
        if (!begun) told += one.number
        scope.launch(Dispatchers.IO) { record.tell(one, begun) { words -> if (words.isNotBlank()) snackString(words) }; progressSent() }
    }

    fun answer(yes: Boolean) {
        val one = asks ?: return
        asks = null
        insists = false
        record.answerTracking(yes)
        if (yes) tell(one)
    }

    /** False the first time when a question is still open. */
    fun mayLeave(): Boolean {
        if (asks == null || insists) return true
        insists = true
        return false
    }

    fun close() {
        if (chapterNow != null && begun != null) {
            if (isAtEnd) { if (asks == null) read(chapter) } else if (saved == null && record.countsFromZero(chapter) && told.isEmpty() && record.sync() == ChapterProgressSync.UPDATE) tell(chapter, begun = true)
        }
        asks = null
        pictures.close()
    }

    init { pictures.crop(settings.cropBorderThreshold.takeIf { settings.cropBorders }) }

    /** What the picture of a page is. */
    fun image(chapter: MangaChapter, at: Int): MangaImage? = chapter.images().getOrNull(at)
}
