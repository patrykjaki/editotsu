package ani.dantotsu.desktop

import ani.dantotsu.media.novel.BookPart
import ani.dantotsu.media.novel.BookText
import ani.dantotsu.media.novel.EpubBook
import ani.dantotsu.media.novel.Letters
import app.cash.quickjs.QuickJs
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

interface Calls {
    fun add(one: Int, two: Int): Int
    fun say(words: String): String?
    fun fail(): String
}

/** A book of two files with a table of contents that leads into the middle of one, as shops sell them. */
fun madeUpEpub(to: File) {
    val files = mapOf(
        "META-INF/container.xml" to """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>""",
        "OPS/book.opf" to """<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>A Made Up Book</dc:title><dc:creator>Nobody</dc:creator><dc:identifier id="id">made-up-1</dc:identifier></metadata>
            <manifest><item id="a" href="text/one%20first.xhtml" media-type="application/xhtml+xml"/><item id="b" href="text/two.xhtml" media-type="application/xhtml+xml"/><item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/></manifest>
            <spine><itemref idref="a"/><itemref idref="b"/></spine></package>""",
        "OPS/nav.xhtml" to """<html xmlns:epub="x"><body><nav epub:type="toc"><ol><li><a href="text/one%20first.xhtml">First</a><ol><li><a href="text/one%20first.xhtml#half">Half way</a></li></ol></li><li><a href="text/two.xhtml">Second</a></li></ol></nav></body></html>""",
        "OPS/text/one first.xhtml" to "<html><head><title>x</title></head><body><h1>First</h1>" + (1..12).joinToString("") { "<p>Paragraph $it. " + "The kettle sings and nobody practises. ".repeat(6) + "</p>" } + "<h2 id='half'>Half way</h2><p>See <a href='two.xhtml#end'>the end</a>.</p></body></html>",
        "OPS/text/two.xhtml" to "<html><body><h1>Second</h1><p>Short.</p><p id='end'>The end.</p></body></html>",
    )
    ZipOutputStream(to.outputStream()).use { zip -> files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() } }
}

/** Whether scripts run, and what books and pages are read as. */
fun main(args: Array<String>) {
    var bad = 0
    fun same(name: String, is_: Any?, wanted: Any?) { if (is_ == wanted) println("ok $name") else { bad++; println("NOT $name: $is_ instead of $wanted") } }
    QuickJs.create().use { js ->
        js.set("calls", Calls::class.java, object : Calls {
            override fun add(one: Int, two: Int) = one + two
            override fun say(words: String) = words.uppercase().takeIf { it != "NOTHING" }
            override fun fail(): String = throw IllegalStateException("as planned")
        })
        same("number", js.evaluate("1 + 2"), 3)
        same("half", js.evaluate("0.5"), 0.5)
        same("words", js.evaluate("'a' + 'ü漢'"), "aü漢")
        same("call", js.evaluate("calls.add(2, 3) + calls.say('hi')"), "5HI")
        same("null", js.evaluate("calls.say('nothing') === null"), true)
        same("caught", js.evaluate("try { calls.fail(); 'no' } catch (e) { 'yes' }"), "yes")
        same("thrown", runCatching { js.evaluate("throw new Error('bad')") }.exceptionOrNull() is app.cash.quickjs.QuickJsException, true)
        same("list", (js.evaluate("[1, 'b']") as? Array<*>)?.toList(), listOf(1, "b"))
        js.evaluate("globalThis.done = 0; Promise.resolve(4).then(x => { globalThis.done = x })")
        same("promise", js.evaluate("globalThis.done"), 4)
        same("bytes", js.execute(js.compile("40 + 2", "x")), 42)
    }
    fun words(html: String) = BookText.of(html).parts
    same("plain", words("one\ntwo"), listOf(BookPart.Words("one"), BookPart.Words("two")))
    same("breaks", words("a<br>b<br><br>c<br/>"), listOf(BookPart.Words("a\nb"), BookPart.Words("c")))
    same("marks", words("<p> A <b>bold <i>word</i></b> here</p>"), listOf(BookPart.Words("A bold word here", marks = listOf(ani.dantotsu.media.novel.Mark(7, 11, Letters.ITALIC), ani.dantotsu.media.novel.Mark(2, 11, Letters.BOLD)))))
    same("rule", words("<p>* * *</p><hr><p>x</p>"), listOf(BookPart.Rule, BookPart.Rule, BookPart.Words("x")))
    same("list", words("<ol><li>x</li><li>y</li></ol>").map { (it as BookPart.Words).text }, listOf("1.  x", "2.  y"))
    same("picture", words("<div>a<img src='p.png' alt='cat'>b</div>"), listOf(BookPart.Words("a"), BookPart.Picture("p.png", "cat"), BookPart.Words("b")))
    same("hidden", words("<p>a</p><script>x</script><p style='display: none'>b</p>"), listOf(BookPart.Words("a")))
    same("titled", BookText.titled("Chapter 1: Tea", BookText.of("<h3>Chapter 1 - Tea</h3><p>x</p>")).parts.size, 2)
    same("untitled", BookText.titled("Chapter 1", BookText.of("<p>x</p>")).parts.size, 2)
    val file = File.createTempFile("book", ".epub")
    madeUpEpub(file)
    EpubBook.open(file).use { book ->
        same("title", book.title + book.authors + book.identifier, "A Made Up Book[Nobody]made-up-1")
        same("files", book.files, listOf("OPS/text/one first.xhtml", "OPS/text/two.xhtml"))
        same("contents", book.entries.map { Triple(it.name, it.place, it.depth) }, listOf(Triple("First", null, 0), Triple("Half way", "half", 1), Triple("Second", null, 0)))
        same("place", book.text(book.files[0]).let { (it.parts[it.places.getValue("half")] as BookPart.Words).text }, "Half way")
        same("link", book.target(book.files[0], "two.xhtml#end"), "OPS/text/two.xhtml" to "end")
        same("outside", book.target(book.files[0], "https://example.org/x"), null)
    }
    file.delete()
    println(if (bad == 0) "books are read" else "$bad wrong")
    exitProcess(if (bad == 0) 0 else 1)
}
