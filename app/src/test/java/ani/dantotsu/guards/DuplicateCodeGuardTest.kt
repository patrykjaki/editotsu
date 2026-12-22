package ani.dantotsu.guards

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Copied code drifts: one copy gets the fix, the other keeps the bug. This counts the lines that
 * sit in a run of [RUN] or more equal lines found somewhere else in the app too. When it fails,
 * reuse the piece that is already there. When the count went down, lower [LIMIT] to it.
 */
class DuplicateCodeGuardTest {

    private class Line(val number: Int, val text: String)

    @Test
    fun `no new copied code`() {
        val root = listOf(File("src/main/java/ani/dantotsu"), File("app/src/main/java/ani/dantotsu")).first { it.isDirectory }
        val files = root.walkTopDown().filter { it.extension == "kt" }.sortedBy { it.path }
            .associate { it.relativeTo(root).path to codeLines(it) }

        val runs = HashMap<String, MutableList<Pair<String, Int>>>()
        files.forEach { (path, lines) ->
            for (start in 0..lines.size - RUN) {
                val run = lines.subList(start, start + RUN).joinToString("\n") { it.text }
                runs.getOrPut(run) { mutableListOf() } += path to start
            }
        }
        val copied = sortedMapOf<String, java.util.TreeSet<Int>>()
        runs.values.filter { it.size > 1 }.flatten().forEach { (path, start) ->
            val lines = files.getValue(path)
            copied.getOrPut(path) { java.util.TreeSet() } += (start until start + RUN).map { lines[it].number }
        }
        val count = copied.values.sumOf { it.size }
        val report = copied.entries.sortedByDescending { it.value.size }.take(25)
            .joinToString("\n") { (path, numbers) -> "$path: ${numbers.size} lines, from ${numbers.first()}" }
        assertTrue("$count copied lines, at most $LIMIT allowed:\n$report", count <= LIMIT)
    }

    /** Lines that do something: no imports, comments, annotations or lone brackets. */
    private fun codeLines(file: File): List<Line> = file.readLines()
        .mapIndexed { index, line -> Line(index + 1, line.trim().replace(SPACES, " ")) }
        .filter { line -> line.text.length > 3 && SKIPPED.none { line.text.startsWith(it) } }

    private companion object {
        const val RUN = 8
        const val LIMIT = 1167
        val SPACES = Regex("\\s+")
        val SKIPPED = listOf("import", "package", "//", "*", "/*", "@")
    }
}
