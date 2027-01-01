package ani.dantotsu.media.novel

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** One piece of a chapter, as it stands between two others. */
sealed interface BookPart {
    enum class Kind { PARAGRAPH, HEADING, QUOTE, ITEM, CODE }

    /** [level] is that of a heading, or how deep a list or quote lies in others. */
    data class Words(val text: String, val kind: Kind = Kind.PARAGRAPH, val level: Int = 0, val centred: Boolean = false, val marks: List<Mark> = emptyList()) : BookPart
    data class Picture(val address: String, val words: String = "") : BookPart

    /** What stands between two scenes. */
    data object Rule : BookPart
}

enum class Letters { BOLD, ITALIC, UNDERLINE, STRIKE, RAISED, LOWERED, CODE, LINK }

/** [from] until [to] in the text of its part look like [letters]; [target] is where a link leads. */
data class Mark(val from: Int, val to: Int, val letters: Letters, val target: String? = null)

/** What a web page or a file of a book says, without how it wanted to look. [places] are the parts that links can lead to. */
class BookText(val parts: List<BookPart>, val places: Map<String, Int> = emptyMap()) {
    /** Where each part begins, counted in letters through the whole chapter. */
    val starts: IntArray = IntArray(parts.size + 1).also { starts -> parts.forEachIndexed { at, part -> starts[at + 1] = starts[at] + part.length } }
    val length get() = starts.last()

    /** The part that has the letter [at]. */
    fun partAt(at: Int): Int = starts.binarySearch(at).let { if (it >= 0) it else -it - 2 }.coerceIn(0, maxOf(0, parts.lastIndex))

    companion object {
        /** A picture counts as some letters, so that going past it counts as reading. */
        private const val PICTURE = 200
        val BookPart.length get() = when (this) { is BookPart.Words -> text.length + 1; is BookPart.Picture -> PICTURE; BookPart.Rule -> 1 }

        fun of(html: String): BookText = Reader().read(if (marked.containsMatchIn(html)) html else html.split('\n').filter(String::isNotBlank).joinToString("") { "<p>${it.trim()}</p>" })

        /** [text] under [title], unless it begins with that by itself. */
        fun titled(title: String, text: BookText): BookText {
            fun plain(words: String) = words.filter(Char::isLetterOrDigit).lowercase()
            val own = text.parts.take(3).any { part -> part is BookPart.Words && plain(part.text).let { it.isNotEmpty() && (it == plain(title) || part.kind == BookPart.Kind.HEADING && it in plain(title)) } }
            if (own || title.isBlank()) return text
            return BookText(listOf(BookPart.Words(title, BookPart.Kind.HEADING, 2)) + text.parts, text.places.mapValues { it.value + 1 })
        }

        private val marked = Regex("<(p|div|br|h[1-6]|li)\\b", RegexOption.IGNORE_CASE)
    }
}

private val blocks = setOf(
    "p", "div", "section", "article", "main", "header", "footer", "aside", "nav", "figure", "figcaption", "blockquote", "pre", "ul", "ol", "li", "dl", "dt", "dd", "table",
    "thead", "tbody", "tfoot", "tr", "h1", "h2", "h3", "h4", "h5", "h6", "address", "body", "center", "details", "summary", "form",
)
private val silent = setOf("script", "style", "head", "template", "noscript", "iframe", "button", "input", "select", "textarea", "rp", "object", "audio", "video")
private val usual = mapOf(
    "b" to Letters.BOLD, "strong" to Letters.BOLD, "th" to Letters.BOLD, "i" to Letters.ITALIC, "em" to Letters.ITALIC, "cite" to Letters.ITALIC, "dfn" to Letters.ITALIC, "var" to Letters.ITALIC,
    "u" to Letters.UNDERLINE, "ins" to Letters.UNDERLINE, "s" to Letters.STRIKE, "del" to Letters.STRIKE, "strike" to Letters.STRIKE,
    "sup" to Letters.RAISED, "sub" to Letters.LOWERED, "code" to Letters.CODE, "kbd" to Letters.CODE, "samp" to Letters.CODE, "tt" to Letters.CODE,
)

private class Reader {
    private val parts = ArrayList<BookPart>()
    private val places = HashMap<String, Int>()
    private val words = StringBuilder()
    private val marks = ArrayList<Mark>()
    private var kind = BookPart.Kind.PARAGRAPH
    private var level = 0
    private var centred = false
    private var asTyped = false
    private var bullet: String? = null

    fun read(html: String): BookText {
        val page = Jsoup.parse(html)
        children(page.body())
        end()
        return BookText(parts, places)
    }

    private fun children(of: Element) = of.childNodes().forEach(::node)

    private fun node(node: Node) {
        when (node) {
            is TextNode -> text(node.wholeText)
            is Element -> element(node)
        }
    }

    private fun text(new: String) {
        if (asTyped) { words.append(new); return }
        new.forEach { letter ->
            if (letter != '\u00a0' && letter.isWhitespace()) { if (words.isNotEmpty() && words.last() != ' ' && words.last() != '\n') words.append(' ') }
            else if (letter != '\u00ad' && letter != '\u200b') words.append(letter)
        }
    }

    private fun element(one: Element) {
        val name = one.normalName()
        val style = one.attr("style").lowercase().replace(" ", "")
        if (name in silent || one.hasAttr("hidden") || "display:none" in style || "visibility:hidden" in style) return
        when (name) {
            "br" -> return lineBreak()
            "hr" -> { end(); parts += BookPart.Rule; return }
            "img", "image" -> {
                val address = listOf("data-src", "data-lazy-src", "data-original", "src", "xlink:href", "href").firstNotNullOfOrNull { one.attr(it).trim().ifEmpty { null } } ?: return
                end()
                place(one)
                parts += BookPart.Picture(address, one.attr("alt").trim())
                return
            }
        }
        if (name !in blocks) {
            place(one)
            val from = words.length
            if (name == "td" && from > 0) text(" ")
            children(one)
            // What is read over a sign stands behind it, as one line can't hold both.
            if (name == "rt" && words.length > from) { words.insert(from, '('); words.append(')') }
            look(one, name, style).forEach { (letters, target) -> mark(from, letters, target) }
            return
        }
        end()
        place(one)
        val before = listOf(kind, level, centred, asTyped)
        when {
            name.length == 2 && name[0] == 'h' && name[1] in '1'..'6' -> { kind = BookPart.Kind.HEADING; level = name[1] - '0' }
            name == "blockquote" -> { level = if (kind == BookPart.Kind.QUOTE) level + 1 else 1; kind = BookPart.Kind.QUOTE }
            name == "ul" || name == "ol" -> { level = if (kind == BookPart.Kind.ITEM) level + 1 else 1; kind = BookPart.Kind.ITEM }
            name == "li" -> {
                if (kind != BookPart.Kind.ITEM) { kind = BookPart.Kind.ITEM; level = 1 }
                bullet = if (one.parent()?.normalName() == "ol") "${one.elementSiblingIndex() + 1}." else "•"
            }
            name == "pre" -> { kind = BookPart.Kind.CODE; asTyped = true }
        }
        val align = if ("text-align:" in style) style.substringAfter("text-align:").substringBefore(';') else one.attr("align").lowercase()
        if (align.isNotEmpty()) centred = align == "center" else if (name == "center" || name == "figcaption") centred = true
        children(one)
        look(one, name, style).forEach { (letters, target) -> mark(0, letters, target) }
        end()
        kind = before[0] as BookPart.Kind; level = before[1] as Int; centred = before[2] as Boolean; asTyped = before[3] as Boolean
    }

    private fun look(one: Element, name: String, style: String): List<Pair<Letters, String?>> = buildList {
        usual[name]?.let { add(it to null) }
        if (name == "a") one.attr("href").trim().ifEmpty { null }?.let { add(Letters.LINK to it) }
        if ("font-style:italic" in style || "font-style:oblique" in style) add(Letters.ITALIC to null)
        if (Regex("font-weight:(bold|[6-9]00)").containsMatchIn(style)) add(Letters.BOLD to null)
        if ("line-through" in style) add(Letters.STRIKE to null) else if (Regex("text-decoration[a-z-]*:[^;]*underline").containsMatchIn(style)) add(Letters.UNDERLINE to null)
    }

    private fun mark(from: Int, letters: Letters, target: String?) {
        if (words.length > from) marks += Mark(from, words.length, letters, target)
    }

    /** Two of them are how many pages on the web end a paragraph. */
    private fun lineBreak() {
        while (words.isNotEmpty() && words.last() == ' ') words.setLength(words.length - 1)
        if (words.isEmpty()) return
        if (words.last() == '\n') end() else words.append('\n')
    }

    private fun place(one: Element) {
        one.id().ifEmpty { one.attr("name").ifEmpty { null } }?.let { places.putIfAbsent(it, parts.size) }
    }

    private fun end() {
        val typed = words.toString()
        val skipped = if (asTyped) typed.takeWhile { it == '\n' }.length else typed.takeWhile { it.isWhitespace() && it != '\u00a0' }.length
        val text = typed.drop(skipped).trimEnd()
        if (text.any { !it.isWhitespace() && it != '\u00a0' }) {
            val front = bullet?.let { "$it  " }.orEmpty().takeIf { kind == BookPart.Kind.ITEM }.orEmpty()
            val moved = marks.mapNotNull { mark ->
                val from = (mark.from - skipped).coerceIn(0, text.length)
                val to = (mark.to - skipped).coerceIn(0, text.length)
                if (from < to) mark.copy(from = from + front.length, to = to + front.length) else null
            }
            if (!asTyped && isRule(text)) parts += BookPart.Rule else parts += BookPart.Words(front + text, kind, level, centred, moved)
            bullet = null
        }
        words.setLength(0)
        marks.clear()
    }

    /** "* * *", "---" and their like. */
    private fun isRule(text: String) = text.length in 3..40 && text.all { it in "*-–—_=~•·◆◇■□★☆⁂ \u00a0" } && text.count { !it.isWhitespace() && it != '\u00a0' } >= 3
}
