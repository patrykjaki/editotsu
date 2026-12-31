import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

// 25: Java-GI reaches GTK through java.lang.foreign.
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
java { targetCompatibility = JavaVersion.VERSION_25 }

// The icons of the Android app, from its own folder.
sourceSets.main { resources.srcDir("../../app/src/main/res") }
tasks.processResources { include("drawable/ic_round_edit_note_24.xml") }

dependencies {
    implementation(compose.desktop.common)
    runtimeOnly(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.13.0")
    implementation("org.java-gi:gtk:1.0.0-RC3")
    implementation("org.java-gi:adw:1.0.0-RC3")
}

/** Everything in one file for a Linux machine: `java -jar editotsu-linux-test.jar`. */
tasks.register<Jar>("oneFile") {
    archiveFileName = "editotsu-linux-test.jar"
    destinationDirectory = layout.buildDirectory
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    isZip64 = true
    manifest { attributes("Main-Class" to "ani.dantotsu.linux.MainKt", "Enable-Native-Access" to "ALL-UNNAMED") }
    from(sourceSets.main.get().output)
    from(configurations.runtimeClasspath.map { files -> files.map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "module-info.class", "META-INF/versions/*/module-info.class", "**/*.dylib*", "**/*.dll*", "**/icudtl.dat.windows")
}

/** Plays through the test page without GTK, on any system. */
tasks.register<JavaExec>("tryPage") {
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "ani.dantotsu.linux.TryPageKt"
    args(findProperty("to") ?: temporaryDir.path)
}
