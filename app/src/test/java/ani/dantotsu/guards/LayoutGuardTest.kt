package ani.dantotsu.guards

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Fixed layout flaws that must not come back, checked over every layout file. */
class LayoutGuardTest {
    // Every flavour counts: the google one has screens of its own on layouts from main.
    private val sources = File("src").listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.contains("test", ignoreCase = true) }
    private val layouts = sources.flatMap { it.resolve("res").listFiles().orEmpty().toList() }
        .filter { it.name.startsWith("layout") }
        .flatMap { it.listFiles().orEmpty().toList() }

    @Test
    fun `every layout is used`() {
        fun textOf(vararg extensions: String) = sources.flatMap { it.walkTopDown().toList() }
            .filter { it.isFile && it.extension in extensions }.joinToString("\n") { it.readText() }
        val code = textOf("kt", "java")
        val xml = textOf("xml")
        val unused = layouts.map { it.nameWithoutExtension }.distinct().filterNot { name ->
            val binding = name.split('_').joinToString("") { it.replaceFirstChar(Char::uppercase) } + "Binding"
            binding in code || Regex("R\\.layout\\.$name\\b").containsMatchIn(code) || "@layout/$name\"" in xml
        }
        assertEquals(emptyList<String>(), unused)
    }

    @Test
    fun `profile pictures fill their circle`() {
        val squashed = layouts.flatMap { file ->
            Regex("<[^<>]+>").findAll(file.readText()).map { it.value }
                .filter { Regex("""id/\w*(Avatar|devProfile)"""").containsMatchIn(it) && "fitCenter" in it }
                .map { file.name }
        }
        assertEquals(emptyList<String>(), squashed)
    }

    @Test
    fun `every pill springs`() {
        val plain = layouts.filter { "<com.google.android.material.chip." in it.readText() }.map { it.name }
        assertEquals(emptyList<String>(), plain)
    }

    /** A show listener runs after the first frame, so the plain dialog flashed up before its fonts and button came. */
    @Test
    fun `dialogs are styled before they are drawn`() {
        val late = sources.flatMap { it.walkTopDown().toList() }.filter { it.extension == "kt" }.filter { file ->
            Regex("""setOnShowListener\s*\{[^}]*styleExpressiveDialog""").containsMatchIn(file.readText())
        }.map { it.name }
        assertEquals(emptyList<String>(), late)
    }

    /** Waiting is shown by the Material loading shape everywhere, never by the platform's old ring. */
    @Test
    fun `no layout uses the platform spinner`() {
        val old = File("src/main/res").walk().filter { it.parentFile.name.startsWith("layout") && it.extension == "xml" }
            .filter { Regex("<ProgressBar\\b").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), old)
    }

    /** The platform's own PopupMenu ignores the app style and draws a plain square box. */
    @Test
    fun `menus use the app style`() {
        val plain = sources.flatMap { it.walkTopDown().toList() }
            .filter { it.extension == "kt" && "PopupMenu(" in it.readText() }.map { it.name }
        assertEquals(listOf("RowMenu.kt"), plain)
    }

    /** What looks like a button has to do something when it is tapped. */
    @Test
    fun `no button is wired to nothing`() {
        val fake = sources.flatMap { it.walkTopDown().toList() }.filter { it.extension == "kt" }.filter { file ->
            val code = file.readText()
            Regex("""(onClick = |setOnClickListener |setSafeOnClickListener )\{\s*(_, _ ->)?\s*\}""").containsMatchIn(code) ||
                "chip.isClickable = false" in code
        }.map { it.name }
        assertEquals(emptyList<String>(), fake)
    }

    /** An ImageButton draws its icon at full size: a 32dp gear beside 24dp icons looks bigger than its neighbours. */
    @Test
    fun `icons fit their buttons`() {
        fun dp(value: String?) = value?.removeSuffix("dp")?.toFloatOrNull()
        fun String.attribute(name: String) = Regex("\\b$name=\"([^\"]+)").find(this)?.groupValues?.get(1)
        val iconWidth = sources.flatMap { it.resolve("res").listFiles().orEmpty().toList() }
            .filter { it.name.startsWith("drawable") }
            .flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.extension == "xml" }
            .mapNotNull { file ->
                val vector = file.readText().substringAfter("<vector", "").substringBefore(">")
                dp(vector.attribute("android:width"))?.let { file.nameWithoutExtension to it }
            }.toMap()
        val tooBig = layouts.flatMap { file ->
            Regex("<ImageButton\\b[^>]*>").findAll(file.readText()).map { it.value }.filter { button ->
                val icon = iconWidth[(button.attribute("android:src") ?: button.attribute("app:srcCompat"))?.substringAfter('/')]
                val width = dp(button.attribute("android:layout_width"))
                val padding = dp(button.attribute("android:padding")) ?: 0f
                val fullSize = button.attribute("android:scaleType").let { it == null || it == "center" }
                icon != null && width != null && fullSize && icon > width - 2 * padding
            }.map { "${file.name} ${it.attribute("android:id")}" }.toList()
        }
        assertEquals(emptyList<String>(), tooBig)
    }

    /** Views in a sheet have a wrapped context: the cast closed the app when someone looked at who liked a post. */
    @Test
    fun `a view's page is found, never assumed`() {
        val cast = Regex("""\bcontext as (\w+\.)*\w*Activity\b""")
        val found = File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.name != "ThemeManager.kt" }
            .filter { cast.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
