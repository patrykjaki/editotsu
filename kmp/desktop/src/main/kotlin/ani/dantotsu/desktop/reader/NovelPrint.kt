@file:OptIn(ExperimentalTextApi::class)

package ani.dantotsu.desktop.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ani.dantotsu.desktop.poppins
import ani.dantotsu.media.novel.BookPart
import ani.dantotsu.media.novel.BookText
import ani.dantotsu.media.novel.Letters
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.yield
import org.jetbrains.skia.FontMgr

/** The size that the settings call 100 %. */
private const val USUAL_SIZE = 18f
private const val FRAME_NANOS = 8_000_000L

/** The first of [names] that this computer has, upright, slanted and bold. */
private fun installed(vararg names: String): FontFamily? = names.firstOrNull { name -> FontMgr.default.matchFamily(name).use { it.count() > 0 } }?.let { name ->
    FontFamily(listOf(FontWeight.Normal, FontWeight.Bold).flatMap { weight -> listOf(FontStyle.Normal, FontStyle.Italic).map { SystemFont(name, weight, it) } })
}

private val families = ConcurrentHashMap<String, FontFamily>()

/** The font that the settings call [name]. Those that few computers have come with the app. */
internal fun novelFont(name: String): FontFamily = families.getOrPut(name) {
    when (name) {
        "Sans-Serif" -> FontFamily.SansSerif
        "Monospace" -> installed("SF Mono", "Menlo", "Cascadia Mono", "Consolas", "Adwaita Mono", "DejaVu Sans Mono") ?: FontFamily.Monospace
        "Cursive" -> installed("Snell Roundhand", "Segoe Script", "Z003", "URW Chancery L") ?: FontFamily.Cursive
        "Poppins" -> poppins
        "OpenDyslexic" -> FontFamily(Font("font/novel/OpenDyslexic-Regular.otf"))
        "AccessibleDfA" -> FontFamily(Font("font/novel/AccessibleDfA.otf"))
        "IA Writer Duospace" -> FontFamily(Font("font/novel/iAWriterDuospace-Regular.ttf"))
        "Serif" -> installed("Georgia", "Cambria", "Noto Serif", "DejaVu Serif") ?: FontFamily.Serif
        // Made for long texts on a screen.
        else -> installed("Iowan Old Style", "Sitka Text", "Charter", "Georgia", "Noto Serif", "DejaVu Serif") ?: FontFamily.Serif
    }
}

/** How the words of a novel are set. */
internal data class NovelPrint(val size: Float, val font: String, val bold: Boolean, val line: Float, val justify: Boolean, val ink: Color, val accent: Color) {
    private val family = novelFont(font)
    val gap: Dp get() = (size * 0.75f).dp

    fun style(part: BookPart.Words): TextStyle = when (part.kind) {
        BookPart.Kind.HEADING -> TextStyle(
            ink, (size * when (part.level) { 1 -> 1.7f; 2 -> 1.5f; 3 -> 1.25f; else -> 1.1f }).sp, FontWeight.Bold, fontFamily = poppins, lineHeight = 1.25.em, textAlign = if (part.centred) TextAlign.Center else TextAlign.Start,
        )
        else -> TextStyle(
            ink, size.sp, if (bold) FontWeight.Bold else FontWeight.Normal, fontFamily = if (part.kind == BookPart.Kind.CODE) novelFont("Monospace") else family, lineHeight = line.em,
            textAlign = if (part.centred) TextAlign.Center else if (justify && part.kind != BookPart.Kind.CODE) TextAlign.Justify else TextAlign.Start,
        )
    }

    /** How far it stands from the left edge. */
    fun inset(part: BookPart): Dp = if (part is BookPart.Words && (part.kind == BookPart.Kind.QUOTE || part.kind == BookPart.Kind.ITEM)) (size * 1.1f * part.level).dp else 0.dp

    /** The room over [part], which is the [at]th. */
    fun space(text: BookText, at: Int): Dp {
        val part = text.parts[at]
        val before = text.parts.getOrNull(at - 1)
        return when {
            part is BookPart.Words && part.kind == BookPart.Kind.HEADING -> gap * if (before == null) 2f else 2.4f
            before == null -> 0.dp
            before is BookPart.Words && before.kind == BookPart.Kind.HEADING -> gap * 1.6f
            part is BookPart.Words && part.kind == BookPart.Kind.ITEM && before is BookPart.Words && before.kind == BookPart.Kind.ITEM -> gap * 0.4f
            else -> gap
        }
    }

    fun words(part: BookPart.Words, follow: (String) -> Unit, said: IntRange? = null): AnnotatedString = AnnotatedString.Builder(part.text).apply {
        part.marks.forEach { mark ->
            val look = when (mark.letters) {
                Letters.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                Letters.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                Letters.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
                Letters.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                Letters.RAISED -> SpanStyle(fontSize = 0.7.em, baselineShift = BaselineShift.Superscript)
                Letters.LOWERED -> SpanStyle(fontSize = 0.7.em, baselineShift = BaselineShift.Subscript)
                Letters.CODE -> SpanStyle(fontFamily = novelFont("Monospace"))
                Letters.LINK -> {
                    val target = mark.target.orEmpty()
                    addLink(LinkAnnotation.Clickable(target, TextLinkStyles(SpanStyle(color = accent)), { follow(target) }), mark.from, mark.to)
                    return@forEach
                }
            }
            addStyle(look, mark.from, mark.to)
        }
        said?.let { addStyle(SpanStyle(background = accent.copy(alpha = 0.28f)), it.first, it.last + 1) }
    }.toAnnotatedString()

    fun measure(measurer: TextMeasurer, part: BookPart.Words, wide: Int, density: Density): TextLayoutResult {
        val room = with(density) { (wide - inset(part).roundToPx()).coerceAtLeast(1) }
        return measurer.measure(words(part, {}), style(part), constraints = Constraints(minWidth = room, maxWidth = room), density = density)
    }

    /** A picture as large as it is, or as the room allows. Until it is there, it is taken to lie on its side. */
    fun fits(size: IntSize?, wide: Int, high: Int, density: Density): IntSize {
        val (w, h) = size?.let { it.width * density.density / 2f to it.height * density.density / 2f } ?: (wide.toFloat() to wide * 0.6f)
        // Small ones are as large as on the page they come from, and none is larger than the room.
        val by = minOf(wide / w, high / h, 2f)
        return IntSize((w * by).roundToInt().coerceAtLeast(1), (h * by).roundToInt().coerceAtLeast(1))
    }

    /** Cuts [text] into pages between lines. A heading keeps something under it, and no line stands alone. */
    suspend fun pages(text: BookText, wide: Int, high: Int, measurer: TextMeasurer, density: Density, picture: (String) -> IntSize?): List<NovelPage> {
        val pages = ArrayList<NovelPage>()
        var slices = ArrayList<Slice>()
        var left = high
        var from = 0
        fun turn() {
            if (slices.isNotEmpty()) pages += NovelPage(slices, from)
            slices = ArrayList()
            left = high
        }
        fun add(part: Int, top: Int, height: Int, space: Int, letter: Int) {
            if (slices.isEmpty()) from = text.starts[part] + letter
            slices += Slice(part, top, height, space)
            left -= space + height
        }
        val body = with(density) { (size * line).sp.toPx() }
        var since = System.nanoTime()
        text.parts.forEachIndexed { at, part ->
            if (System.nanoTime() - since > FRAME_NANOS) { yield(); since = System.nanoTime() }
            val room = with(density) { space(text, at).roundToPx() }
            fun space() = if (slices.isEmpty() && at > 0) 0 else room
            when (part) {
                is BookPart.Picture -> {
                    val tall = fits(picture(part.address), wide, high, density).height
                    if (space() + tall > left) turn()
                    add(at, 0, minOf(tall, high), space(), 0)
                }
                BookPart.Rule -> {
                    val tall = body.roundToInt()
                    if (space() + tall > left) turn()
                    add(at, 0, tall, space(), 0)
                }
                is BookPart.Words -> {
                    val laid = measure(measurer, part, wide, density)
                    val count = laid.lineCount
                    var line = 0
                    while (line < count) {
                        val space = if (line == 0) space() else 0
                        val top = laid.getLineTop(line)
                        var end = line
                        while (end < count && laid.getLineBottom(end) - top <= left - space) end++
                        val rest = left - space - (laid.getLineBottom(maxOf(line, end - 1)) - top)
                        val lonely = part.kind == BookPart.Kind.HEADING && at < text.parts.lastIndex && (end < count || rest < body * 2.5f) || end - line == 1 && count - line > 2
                        if (slices.isNotEmpty() && (end == line || line == 0 && lonely)) { turn(); continue }
                        if (end == line) end++ else if (end == count - 1 && end - line > 2) end--
                        val first = top.roundToInt()
                        add(at, first, laid.getLineBottom(end - 1).roundToInt() - first, space, laid.getLineStart(line))
                        line = end
                        if (line < count) turn()
                    }
                }
            }
        }
        turn()
        return pages.ifEmpty { listOf(NovelPage(emptyList(), 0)) }
    }

    companion object {
        fun of(type: NovelType, settings: ani.dantotsu.settings.CurrentNovelReaderSettings, ink: Color, accent: Color) =
            NovelPrint(USUAL_SIZE * type.size / 100f, type.font, type.bold, settings.lineHeight.takeIf { it > 0 } ?: 1.4f, settings.justify, ink, accent)
    }
}
