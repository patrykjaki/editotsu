import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

// 25: the system's glass on macOS is reached through java.lang.foreign.
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
java { targetCompatibility = JavaVersion.VERSION_25 }

// The font and the icons of the Android app, from its own folder.
sourceSets.main { resources.srcDir("../../app/src/main/res") }

/** Fonts that the Android app's reader of novels brings along. */
val readium by configurations.creating { isTransitive = false }
val novelFonts by tasks.registering(Sync::class) {
    from({ readium.map(::zipTree) }) { include("assets/readium/fonts/*.otf", "assets/readium/readium-css/fonts/AccessibleDfA.otf", "assets/readium/readium-css/fonts/iAWriterDuospace-Regular.ttf", "assets/readium/readium-css/fonts/LICENSE*") }
    eachFile { path = "font/novel/$name" }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("novelFonts"))
}
sourceSets.main { resources.srcDir(novelFonts) }
tasks.processResources {
    from("../../app/src/main/ic_launcher-playstore.png")
    include("font/*.ttf", "font/*.TTF", "font/novel/*", "drawable/ic_*.xml", "ic_launcher-playstore.png")
    // Further ones that the lists of settings name.
    include("drawable/*_24.xml", "drawable/cast_warning.xml", "drawable/blur_on.xml", "drawable/adjust.xml", "drawable/stacks.xml", "drawable/trail_length_short.xml", "drawable/backup_restore.xml")
}

/** What only the system that builds needs to start the app. Packages for other systems take their own. */
val thisSystem by configurations.creating
listOf(configurations.runtimeClasspath, configurations.testRuntimeClasspath).forEach { it.configure { extendsFrom(thisSystem) } }

/** The torrent engine's native part. The published one for Macs crashes while it checks what it loaded: native/libtorrent4j-macos */
fun torrents(system: String): Any =
    if (system == "macos") files("libs/libtorrent4j-macos-arm64-2.1.0-39-built-in-crypto.jar") else "org.libtorrent4j:libtorrent4j-$system:${libs.versions.libtorrent4j.get()}"

dependencies {
    readium("org.readium.kotlin-toolkit:readium-navigator:${libs.versions.readium.get()}@aar")
    implementation(project(":shared"))
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    // Dispatchers.Main is the window's thread.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    thisSystem(torrents(System.getProperty("os.name").lowercase().let { if ("mac" in it) "macos" else if ("win" in it) "windows" else "linux" }))
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("dev.chrisbanes.haze:haze-glass:2.3.0")
    // Google's own colour maths, for a theme out of one colour.
    implementation("com.materialkolor:material-color-utilities:6.1.0")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-ktor3:3.7.0")
}

/** Draws pages into pictures at several widths, with no account and a folder of its own: -Pto=folder */
tasks.register<JavaExec>("drawPages") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "ani.dantotsu.desktop.DrawPagesKt"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    args(findProperty("to") ?: layout.buildDirectory.dir("pages").get().asFile.path, temporaryDir.path, findProperty("only") ?: "", findProperty("apk") ?: "")
}

/** Plays a made-up video with styled subtitles for a few seconds and says how fast it was drawn: -Pto=folder */
tasks.register<JavaExec>("tryMpv") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "ani.dantotsu.desktop.player.TryMpvKt"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    args(findProperty("to") ?: temporaryDir.path)
}

val macFiles = layout.buildDirectory.dir("macFiles")

val macChrome by tasks.registering(Exec::class) {
    val sources = fileTree("src/main/swift") { include("*.swift") }
    val library = macFiles.map { it.file("macos-arm64/libMacChrome.dylib") }
    inputs.files(sources)
    outputs.file(library)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    commandLine(
        "xcrun", "swiftc", "-O", "-emit-library", "-parse-as-library", "-module-name", "MacChrome",
        "-target", "arm64-apple-macos26.0", "-o", library.get().asFile.path,
    )
    args(sources.files.sorted())
}

/** The app icon's picture in the sizes macOS asks for. */
val macIcon by tasks.registering(Exec::class) {
    val picture = layout.projectDirectory.file("../../app/src/main/ic_launcher-playstore.png")
    val icon = macFiles.map { it.file("Editotsu.icns") }
    inputs.file(picture)
    outputs.file(icon)
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    commandLine(
        "sh", "-c",
        """set -e; d="${'$'}2.iconset"; mkdir -p "${'$'}d"
        for s in 16 32 128 256 512; do
            sips -z ${'$'}s ${'$'}s "${'$'}1" --out "${'$'}d/icon_${'$'}{s}x${'$'}s.png" >/dev/null
            sips -z ${'$'}((s*2)) ${'$'}((s*2)) "${'$'}1" --out "${'$'}d/icon_${'$'}{s}x${'$'}s@2x.png" >/dev/null
        done
        iconutil -c icns "${'$'}d" -o "${'$'}2"""",
        "sh", picture.asFile.path, icon.get().asFile.path,
    )
}

val macMpv by tasks.registering(Exec::class) {
    val script = layout.projectDirectory.file("src/main/mac/bundle-mpv.sh")
    val outDir = macFiles.map { it.dir("macos-arm64") }
    val marker = macFiles.map { it.file("macos-arm64/libmpv.2.dylib") }
    inputs.file(script)
    outputs.file(marker)
    onlyIf { System.getProperty("os.name").startsWith("Mac") && findProperty("bundleMpv") != "false" && File("/opt/homebrew/lib/libmpv.2.dylib").exists() }
    commandLine("sh", script.asFile.path, outDir.get().asFile.path, "/opt/homebrew/lib/libmpv.2.dylib")
}

tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(macChrome, macMpv) }
tasks.matching { it.name == "run" || it.name == "createDistributableImpl" || it.name == "createDistributable" }.configureEach { dependsOn(macIcon) }

compose.desktop.application {
    mainClass = "ani.dantotsu.desktop.MainKt"
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    nativeDistributions {
        // Somewhere else than the app that may be running: -PappFolder=folder
        findProperty("appFolder")?.let { outputBaseDir = file(it) }
        appResourcesRootDir = macFiles
        // The Android layer and extensions reach for more than can be listed safely.
        includeAllModules = true
        targetFormats(TargetFormat.Dmg)
        packageName = "Editotsu"
        packageVersion = "2.0.0"
        macOS {
            bundleID = "ani.editotsu.desktop"
            // Before that there is no Liquid Glass, and the window would be one for another system. macOS says so itself.
            minimumSystemVersion = "26.0"
            iconFile = macFiles.map { it.file("Editotsu.icns") }
            // AniList's sign-in page comes back through the first link; the others are on web pages that offer a repository.
            infoPlist {
                extraKeysRawXml = """
    <key>CFBundleURLTypes</key>
    <array><dict>
        <key>CFBundleURLName</key><string>ani.editotsu.desktop</string>
        <key>CFBundleURLSchemes</key><array><string>editotsu</string></array>
    </dict><dict>
        <key>CFBundleURLName</key><string>Extension repository</string>
        <key>CFBundleURLSchemes</key><array><string>dantotsu</string><string>aniyomi</string><string>tachiyomi</string><string>mihon</string></array>
    </dict></array>"""
            }
        }
    }
}

/**
 * Java starts cold each time unless it finds the classes of a start in a prepared file. The finished app starts once without a window,
 * notes what it needed and packs that. Java ignores the file if it doesn't fit, so a start can only get faster by it.
 */
abstract class PrepareStart : DefaultTask() {
    @get:Internal abstract val apps: DirectoryProperty
    @get:Input abstract val signAs: Property<String>
    @get:Inject abstract val programs: ExecOperations

    @TaskAction
    fun prepare() {
        val app = apps.get().asFile.walk().maxDepth(3).first { it.name == "Editotsu.app" }
        val inside = app.resolve("Contents/app")
        val ready = inside.resolve("start.aot")
        val noted = temporaryDir.resolve("start.aotconf")
        fun start(vararg options: String) = programs.exec {
            commandLine(app.resolve("Contents/MacOS/Editotsu"))
            environment("JAVA_TOOL_OPTIONS", (options.toList() + "-Deditotsu.rehearse=$temporaryDir/start" + "-Djava.awt.headless=true").joinToString(" "))
        }
        start("-XX:AOTMode=record", "-XX:AOTConfiguration=$noted")
        start("-XX:AOTMode=create", "-XX:AOTConfiguration=$noted", "-XX:AOTCache=$ready")
        inside.resolve("Editotsu.cfg").run { writeText(readText().replace("[JavaOptions]\n", "[JavaOptions]\njava-options=-XX:AOTCache=\$APPDIR/start.aot\n")) }
        // What is added later breaks the seal.
        // Without a name of a certificate every build is another app to the Keychain, which then asks again: -PsignAs=name
        programs.exec { commandLine("codesign", "--force", "--sign", signAs.get(), "--preserve-metadata=identifier,entitlements,flags,runtime", app) }
    }
}

val prepareStart by tasks.registering(PrepareStart::class) {
    apps = (findProperty("appFolder")?.let { layout.projectDirectory.dir(it.toString()) } ?: layout.buildDirectory.dir("compose/binaries").get())
    signAs = findProperty("signAs")?.toString() ?: "-"
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
}
tasks.matching { it.name == "createDistributable" }.configureEach { finalizedBy(prepareStart) }

/** The app in a disk image to hand out, with a picture that shows where to drag it. */
abstract class MacDmg : DefaultTask() {
    @get:Internal abstract val apps: DirectoryProperty
    @get:InputFile abstract val script: RegularFileProperty
    @get:InputFile abstract val icon: RegularFileProperty
    @get:InputFile abstract val picture: RegularFileProperty
    @get:OutputFile abstract val image: RegularFileProperty
    @get:Inject abstract val programs: ExecOperations

    @TaskAction
    fun pack() {
        val app = apps.get().asFile.walk().maxDepth(3).first { it.name == "Editotsu.app" }
        programs.exec { commandLine("xcrun", "swift", script.get().asFile, app, icon.get().asFile, picture.get().asFile, image.get().asFile) }
    }
}

tasks.register<MacDmg>("macDmg") {
    dependsOn("createDistributable", prepareStart)
    apps = prepareStart.flatMap { it.apps }
    script = layout.projectDirectory.file("src/main/mac/dmg.swift")
    icon = macFiles.map { it.file("Editotsu.icns") }
    picture = layout.projectDirectory.file("src/main/mac/dmg.png")
    image = layout.buildDirectory.file("Editotsu-2.0.0-macos-arm64.dmg")
    // The app is packed anew each time, and it isn't named as an input.
    outputs.upToDateWhen { false }
}

/** Prints what a test program is started with, for tests that stop it halfway. */
tasks.register("testClasspath") {
    val path = sourceSets.test.get().runtimeClasspath
    inputs.files(path)
    doLast { println(path.asPath) }
}

/** What the app needs on Windows, whatever system this is: everything of its own, with Windows' part of Skia. */
val windowsParts by configurations.creating {
    extendsFrom(configurations.implementation.get(), configurations.runtimeOnly.get())
    attributes {
        attributeProvider(Usage.USAGE_ATTRIBUTE, provider { objects.named<Usage>(Usage.JAVA_RUNTIME) })
        attribute(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute, org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm)
    }
    exclude("org.jetbrains.skiko", "skiko-awt-runtime-macos-arm64")
    // Compose asks for Skia for every system at once, 45 MB. This is the same version of it, for this one alone.
    resolutionStrategy.eachDependency {
        if (requested.name == "skiko-awt-runtime-all") useTarget("${requested.group}:skiko-awt-runtime-windows-x64:${requested.version}")
    }
}
dependencies {
    windowsParts(compose.desktop.windows_x64)
    windowsParts(torrents("windows"))
}

/**
 * A folder to unpack and start on Windows, for tests. Java goes into its java folder and libmpv-2.dll into resources: by whoever
 * tests it, or here with -PwindowsJava=unpacked JRE for Windows and -PwindowsMpv=folder with libmpv-2.dll
 */
tasks.register<Zip>("windowsZip") {
    archiveFileName = "Editotsu-windows-test.zip"
    destinationDirectory = layout.buildDirectory
    isZip64 = true
    into("Editotsu") {
        from("src/main/windows") { exclude(".gitattributes") }
        into("app") {
            from(tasks.jar, windowsParts)
            // Different libraries can have files of the same name. In Gradle's store the folder around each is its checksum.
            eachFile { name = "${name.removeSuffix(".jar")}-${file.parentFile.name.take(8)}.jar" }
        }
        findProperty("windowsJava")?.let { java -> into("java") { from(java) } }
        findProperty("windowsMpv")?.let { mpv -> into("resources") { from(mpv) } }
    }
}
