import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_21 } }
tasks.compileJava { options.release = 21 }

val appMain: File = file("../../app/src/main")

/** The app's texts as the `R.string`, `R.array` and `R.plurals` its code asks for, read from the same files. */
abstract class Texts : DefaultTask() {
    @get:InputFiles abstract val sources: ConfigurableFileCollection

    /** Icons, fonts and layouts: the settings name them. */
    @get:InputFiles abstract val files: ConfigurableFileCollection
    @get:OutputDirectory abstract val target: DirectoryProperty

    @TaskAction
    fun write() {
        val builder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val pages = sources.files.sorted().map { builder.parse(it) }
        fun all(tag: String) = pages.flatMap { page ->
            page.getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element } }
        }
        val strings = all("string").associate { it.getAttribute("name") to plain(it.textContent) }
        fun value(raw: String) = if (raw.startsWith("@string/")) strings.getValue(raw.removePrefix("@string/")) else plain(raw)
        fun items(list: org.w3c.dom.Element) = list.getElementsByTagName("item").let { nodes ->
            (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
        }
        fun name(element: org.w3c.dom.Element) = element.getAttribute("name").replace('.', '_')
        val lists = all("string-array").map { list -> name(list) to items(list).joinToString { quoted(value(it.textContent.trim())) } }
        val counts = all("plurals").map { list ->
            val forms = items(list).associate { it.getAttribute("quantity") to value(it.textContent.trim()) }
            name(list) to "${quoted(forms["one"] ?: forms.getValue("other"))}, ${quoted(forms.getValue("other"))}"
        }
        target.get().file("ani/dantotsu/R.java").asFile.apply { parentFile.mkdirs() }.writeText(buildString {
            appendLine("package ani.dantotsu;\n\nimport java.util.HashMap;\nimport java.util.Map;\nimport xyz.nulldev.androidcompat.res.RCompat;\n")
            appendLine("public final class R {\n    static final Map<Integer, String[]> LISTS = new HashMap<>();\n")
            appendLine("    private static int list(String... values) {\n        int id = RCompat.sres(values[0]);\n        LISTS.put(id, values);\n        return id;\n    }\n")
            appendLine("    public static final class string {")
            strings.forEach { (key, text) -> appendLine("        public static final int ${key.replace('.', '_')} = RCompat.sres(${quoted(text)});") }
            appendLine("    }\n\n    public static final class array {")
            lists.forEach { (key, values) -> appendLine("        public static final int $key = list($values);") }
            appendLine("    }\n\n    /** For one, for more. */\n    public static final class plurals {")
            counts.forEach { (key, values) -> appendLine("        public static final int $key = list($values);") }
            appendLine("    }\n")
            appendLine("    /** The icon behind a number. */\n    public static final Map<Integer, String> ICONS = new HashMap<>();\n")
            appendLine("    private static int icon(int id, String file) {\n        ICONS.put(id, file);\n        return id;\n    }\n")
            appendLine("    public static final class drawable {")
            names("drawable").forEachIndexed { at, name -> appendLine("        public static final int $name = icon(${at + 1}, \"$name\");") }
            appendLine("    }")
            for (kind in listOf("layout", "font")) {
                appendLine("\n    public static final class $kind {")
                names(kind).forEachIndexed { at, name -> appendLine("        public static final int $name = ${at + 1};") }
                appendLine("    }")
            }
            appendLine("\n    public static final class style {")
            all("style").map(::name).toSortedSet().forEachIndexed { at, name -> appendLine("        public static final int $name = ${at + 1};") }
            appendLine("    }")
            appendLine("\n    public static final class id {")
            files.files.filter { it.parentFile.name == "layout" }.flatMap { page -> Regex("@\\+id/(\\w+)").findAll(page.readText()).map { it.groupValues[1] } }.toSortedSet()
                .forEachIndexed { at, name -> appendLine("        public static final int $name = ${at + 1};") }
            appendLine("    }\n}")
        })
    }

    private fun names(folder: String) = files.files.filter { it.parentFile.name == folder }.map { it.nameWithoutExtension }.toSortedSet()

    /** What Android makes of a text in a resource file. */
    private fun plain(raw: String): String {
        val text = raw.trim()
        val kept = if (text.length > 1 && text.startsWith('"') && text.endsWith('"')) text.drop(1).dropLast(1) else text.replace(Regex("\\s+"), " ")
        return Regex("\\\\(u[0-9a-fA-F]{4}|.)").replace(kept) {
            val code = it.groupValues[1]
            when {
                code == "n" -> "\n"
                code == "t" -> "\t"
                code.length == 5 -> code.drop(1).toInt(16).toChar().toString()
                else -> code
            }
        }
    }

    private fun quoted(text: String) =
        "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t") + "\""
}

val texts by tasks.registering(Texts::class) {
    sources.from(fileTree(appMain.resolve("res/values")) { include("*.xml") })
    files.from(fileTree(appMain.resolve("res")) { include("drawable/*", "font/*", "layout/*") })
    target = layout.buildDirectory.dir("generated/texts")
}

/** The colours of the app's themes, light and dark, read from the same files: name of the theme to `item=argb` parts. */
abstract class Colours : DefaultTask() {
    @get:InputFiles abstract val day: ConfigurableFileCollection
    @get:InputFiles abstract val night: ConfigurableFileCollection
    @get:OutputDirectory abstract val target: DirectoryProperty

    @TaskAction
    fun write() {
        val builder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        fun all(files: ConfigurableFileCollection, tag: String) = files.files.map { builder.parse(it) }.flatMap { page ->
            page.getElementsByTagName(tag).let { nodes -> (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element } }
        }.associateBy { it.getAttribute("name") }
        val (colours, nightColours) = all(day, "color") to all(night, "color")
        val (styles, nightStyles) = all(day, "style") to all(night, "style")
        fun argb(raw: String, dark: Boolean): String? = when {
            raw.startsWith("#") -> raw.drop(1).let { if (it.length == 6) "ff$it" else it }.takeIf { it.length == 8 }?.lowercase()
            raw.startsWith("@color/") -> raw.removePrefix("@color/").let { (if (dark) nightColours[it] else null) ?: colours[it] }?.let { argb(it.textContent.trim(), dark) }
            else -> null
        }
        fun items(name: String, dark: Boolean): Map<String, String> {
            val style = (if (dark) nightStyles[name] else null) ?: styles[name] ?: return emptyMap()
            val own = style.getElementsByTagName("item").let { nodes -> (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element } }
                .mapNotNull { item -> argb(item.textContent.trim(), dark)?.let { item.getAttribute("name").removePrefix("android:") to it } }
            val parent = style.getAttribute("parent").ifEmpty { name.substringBeforeLast('.', "") }
            return items(parent, dark) + own
        }
        fun themes(dark: Boolean) = (styles.keys + nightStyles.keys).filter { it.startsWith("Theme.Dantotsu.") }.sorted()
            .associate { it.removePrefix("Theme.Dantotsu.") to items(it, dark) }.filterValues { "colorPrimary" in it }
        target.get().file("ani/dantotsu/ThemeColors.java").asFile.apply { parentFile.mkdirs() }.writeText(buildString {
            appendLine("package ani.dantotsu;\n\nimport java.util.Map;\n\npublic final class ThemeColors {")
            for ((name, dark) in listOf("LIGHT" to false, "DARK" to true)) {
                val entries = themes(dark).map { (theme, items) -> "        Map.entry(\"$theme\", \"${items.entries.joinToString(";") { "${it.key}=${it.value}" }}\")" }
                appendLine("    public static final Map<String, String> $name = Map.ofEntries(\n${entries.joinToString(",\n")});")
            }
            appendLine("}")
        })
    }
}

val colours by tasks.registering(Colours::class) {
    day.from(listOf("colors.xml", "themes.xml").map { appMain.resolve("res/values/$it") })
    night.from(listOf("colors.xml", "themes.xml").map { appMain.resolve("res/values-night/$it") })
    target = layout.buildDirectory.dir("generated/colours")
}

/** The MyAnimeList client ID, sourced the same way as app/build.gradle.kts without storing it in the repo. */
abstract class MalConfig : DefaultTask() {
    @get:Input abstract val clientId: Property<String>
    @get:OutputDirectory abstract val target: DirectoryProperty

    @TaskAction
    fun write() {
        val escaped = clientId.get().replace("\\", "\\\\").replace("\"", "\\\"")
        target.get().file("ani/dantotsu/MalClientId.java").asFile.apply { parentFile.mkdirs() }.writeText(
            "package ani.dantotsu;\n\npublic final class MalClientId {\n    public static final String VALUE = \"$escaped\";\n}\n",
        )
    }
}

val malClientIdValue: String = (project.findProperty("malClientId") as? String)?.takeIf { it.isNotBlank() }
    ?: System.getenv("MAL_CLIENT_ID")?.takeIf { it.isNotBlank() }
    ?: run {
        val credFile = File(System.getProperty("user.home"), ".editotsu/credentials/mal.properties")
        if (credFile.exists()) {
            Properties().apply { credFile.inputStream().use(::load) }.getProperty("mal.clientId")?.takeIf { it.isNotBlank() }
        } else null
    }
    ?: ""

val malConfig by tasks.registering(MalConfig::class) {
    clientId = malClientIdValue
    target = layout.buildDirectory.dir("generated/mal")
}

// One codebase: the Android app's own files, as they are. What can't be the same on a computer lies in src.
val appFiles = file("app-files.txt").readLines().toSet()

sourceSets.main {
    java.setSrcDirs(listOf("src/main/java", texts, colours, malConfig))
    kotlin.setSrcDirs(listOf("src/main/kotlin", "src/main/java", appMain.resolve("java"), file("../android-layer/suwayomi/server"), texts, colours, malConfig))
    kotlin.exclude { file ->
        !file.isDirectory && file.file.startsWith(appMain) && file.file.relativeTo(appMain.resolve("java")).invariantSeparatorsPath !in appFiles
    }
}

dependencies {
    api(project(":android-layer"))
    api(libs.okhttp)
    api(libs.okhttp.logging)
    api(libs.jsoup)
    api(libs.injekt)
    api(libs.gson)
    api(libs.fuzzy)
    api(libs.nicehttp)
    api(libs.okhttp.doh)
    api(libs.serialization.protobuf)
    api(kotlin("reflect"))
    api(libs.nanohttpd)
    api(libs.libtorrent4j)
    api(libs.serialization.json.okio)
    // Checks who signed an extension, as Android does before it installs one.
    implementation("com.android.tools.build:apksig:${libs.versions.agp.get()}")
    implementation("androidx.annotation:annotation:1.9.1")
    compileOnly("org.jetbrains.compose.runtime:runtime:1.13.0")
    compileOnly("org.jspecify:jspecify:1.0.0")
}

/** Loads an apk and asks it for something: -Papk=path -Pquery=title */
tasks.register<JavaExec>("tryExtension") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "ani.dantotsu.extensions.TryExtensionKt"
    args(findProperty("apk") ?: "", findProperty("query") ?: "")
}

/** Asks AniList through the app's own code. */
tasks.register<JavaExec>("tryCore") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "ani.dantotsu.extensions.TryCoreKt"
}
